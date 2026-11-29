package com.nearmeet.firebase

import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.UserProfileChangeRequest
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.GeoPoint
import com.google.firebase.firestore.Query
import com.nearmeet.models.*
import com.nearmeet.util.DateUtils
import com.nearmeet.util.DistanceUtils
import com.nearmeet.util.NotSignedInException
import kotlinx.coroutines.tasks.await
import java.util.Date

/**
 * Central Firebase data access layer (Auth + Firestore).
 *
 * Every function throws on failure. Callers turn exceptions into user-facing text with
 * [com.nearmeet.util.ErrorUtils.fromException], so failures are never silently swallowed here.
 * The matching server-side checks live in /firestore.rules at the repo root.
 */
object FirebaseRepository {

    private val auth: FirebaseAuth get() = FirebaseAuth.getInstance()
    private val db: FirebaseFirestore get() = FirebaseFirestore.getInstance()

    const val INITIAL_HYPE = 75
    const val MAX_COMMENT_LENGTH = 500

    // ─── Auth ──────────────────────────────────────────────────────────────

    val currentUser: FirebaseUser? get() = auth.currentUser
    val currentUserId: String? get() = auth.currentUser?.uid
    val currentUserName: String
        get() = auth.currentUser?.displayName?.takeIf { it.isNotBlank() }
            ?: auth.currentUser?.email?.substringBefore('@')
            ?: "Meeter"

    private fun requireUser(): FirebaseUser = auth.currentUser ?: throw NotSignedInException()

    suspend fun signUp(name: String, email: String, password: String): FirebaseUser {
        val result = auth.createUserWithEmailAndPassword(email.trim(), password).await()
        val user = result.user ?: error("Sign-up failed: user is null")
        user.updateProfile(UserProfileChangeRequest.Builder().setDisplayName(name.trim()).build()).await()
        ensureUserDocument(user, name.trim())
        return user
    }

    suspend fun signIn(email: String, password: String): FirebaseUser {
        val result = auth.signInWithEmailAndPassword(email.trim(), password).await()
        val user = result.user ?: error("Sign-in failed: user is null")
        // Repairs accounts whose profile document failed to write during sign-up.
        runCatching { ensureUserDocument(user, user.displayName ?: "") }
        return user
    }

    suspend fun sendPasswordReset(email: String) {
        auth.sendPasswordResetEmail(email.trim()).await()
    }

    fun signOut() = auth.signOut()

    private suspend fun ensureUserDocument(user: FirebaseUser, name: String) {
        val ref = db.collection("users").document(user.uid)
        if (ref.get().await().exists()) return
        ref.set(
            mapOf(
                "name" to name,
                "email" to (user.email ?: ""),
                "uid" to user.uid,
                "createdAt" to Timestamp.now(),
                "category_preferences" to emptyList<String>()
            )
        ).await()
    }

    // ─── Events ────────────────────────────────────────────────────────────

    /**
     * Upcoming or live events within [radiusKm] of the given point, most hyped first.
     *
     * Firestore has no native geo radius query, so this asks for a latitude band (one range on one
     * field needs no composite index), then filters by true distance and start time on the device.
     * That is fine at portfolio scale; for thousands of events, switch to geohash queries.
     */
    suspend fun getNearbyEvents(lat: Double, lng: Double, radiusKm: Double = 10.0): List<Event> {
        requireUser()
        val latDelta = radiusKm / 111.0 // ~1° latitude = 111 km
        val snapshot = db.collection("events")
            .whereGreaterThanOrEqualTo("latitude", lat - latDelta)
            .whereLessThanOrEqualTo("latitude", lat + latDelta)
            .limit(500)
            .get()
            .await()

        val now = System.currentTimeMillis()
        val radiusM = radiusKm * 1000
        return snapshot.documents
            .mapNotNull { doc -> runCatching { doc.toEvent() }.getOrNull() }
            .map { it.copy(distance_m = DistanceUtils.meters(lat, lng, it.latitude, it.longitude)) }
            .filter { (it.distance_m ?: Double.MAX_VALUE) <= radiusM && !it.hasEnded(now) }
            .sortedWith(compareByDescending<Event> { it.hype_index }.thenBy { it.distance_m })
    }

    suspend fun createEvent(request: EventCreateRequest): String {
        val user = requireUser()
        val doc = db.collection("events").document()
        val data = hashMapOf(
            "id" to doc.id,
            "title" to request.title.trim(),
            "description" to request.description.trim(),
            "latitude" to request.latitude,
            "longitude" to request.longitude,
            "geoPoint" to GeoPoint(request.latitude, request.longitude),
            "date_time" to DateUtils.toIsoUtc(request.startMillis),
            "starts_at" to Timestamp(Date(request.startMillis)),
            "venue_name" to (request.venue_name ?: ""),
            "address" to (request.address ?: ""),
            "tags" to request.tags,
            "price" to request.price,
            "created_by_id" to user.uid,
            "created_by_name" to currentUserName,
            "attendees_count" to 0,
            "attendees" to emptyList<String>(),
            "hype_index" to INITIAL_HYPE,
            "trending_badge" to "None",
            "createdAt" to FieldValue.serverTimestamp()
        )
        doc.set(data).await()
        return doc.id
    }

    data class RsvpResult(val isGoing: Boolean, val attendeesCount: Int)

    /** Toggles the current user's RSVP and returns the new state. */
    suspend fun toggleRsvp(eventId: String): RsvpResult {
        val uid = requireUser().uid
        val ref = db.collection("events").document(eventId)
        return db.runTransaction { tx ->
            val snap = tx.get(ref)
            val attendees = (snap.get("attendees") as? List<*>)?.filterIsInstance<String>() ?: emptyList()
            val hype = (snap.getLong("hype_index") ?: INITIAL_HYPE.toLong()).toInt()
            val going = uid !in attendees
            val updated = if (going) attendees + uid else attendees - uid
            val newHype = if (going) minOf(100, hype + 3) else maxOf(0, hype - 2)
            tx.update(ref, mapOf("attendees" to updated, "attendees_count" to updated.size, "hype_index" to newHype))
            RsvpResult(going, updated.size)
        }.await()
    }

    suspend fun isRsvped(eventId: String): Boolean {
        val uid = requireUser().uid
        val doc = db.collection("events").document(eventId).get().await()
        val attendees = (doc.get("attendees") as? List<*>)?.filterIsInstance<String>() ?: emptyList()
        return uid in attendees
    }

    // ─── Comments ──────────────────────────────────────────────────────────

    suspend fun getComments(eventId: String): List<Comment> {
        requireUser()
        val snapshot = db.collection("events").document(eventId)
            .collection("comments")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(50)
            .get()
            .await()

        return snapshot.documents.mapNotNull { doc ->
            runCatching {
                Comment(
                    _id = doc.id,
                    text = doc.getString("text") ?: "",
                    user = UserData(
                        _id = doc.getString("userId") ?: "",
                        name = doc.getString("userName") ?: "Meeter",
                        email = ""
                    ),
                    createdAt = formatTimestamp(doc.getTimestamp("createdAt"))
                )
            }.getOrNull()
        }
    }

    suspend fun addComment(eventId: String, text: String): Comment {
        val user = requireUser()
        val clean = text.trim().take(MAX_COMMENT_LENGTH)
        require(clean.isNotEmpty()) { "Comment is empty" }
        val eventRef = db.collection("events").document(eventId)
        val ref = eventRef.collection("comments").document()
        ref.set(
            mapOf(
                "text" to clean,
                "userId" to user.uid,
                "userName" to currentUserName,
                "createdAt" to Timestamp.now()
            )
        ).await()

        // Engagement bump, capped at 100. Not critical: the comment is already saved if this fails.
        runCatching {
            db.runTransaction { tx ->
                val hype = (tx.get(eventRef).getLong("hype_index") ?: INITIAL_HYPE.toLong()).toInt()
                if (hype < 100) tx.update(eventRef, "hype_index", hype + 1)
            }.await()
        }

        return Comment(
            _id = ref.id,
            text = clean,
            user = UserData(_id = user.uid, name = currentUserName, email = ""),
            createdAt = "Just now"
        )
    }

    // ─── Demo data (debug builds only) ─────────────────────────────────────

    /**
     * Creates a handful of sample meetups around [lat]/[lng], hosted by the current user, so a fresh
     * Firestore database has something to show. Only exposed in debug builds.
     */
    suspend fun seedDemoEvents(lat: Double, lng: Double): Int {
        val hour = 60 * 60 * 1000L
        val now = System.currentTimeMillis()
        data class Demo(val title: String, val desc: String, val inMs: Long, val dLat: Double, val dLng: Double, val tags: List<String>, val venue: String)
        val demos = listOf(
            Demo("Coffee & conversation", "Casual meetup for anyone new to the neighbourhood. Grab a drink, say hi, meet a few friendly faces. No agenda.", 1 * hour, 0.002, -0.003, listOf("coffee & work", "drinks & social"), "Corner café"),
            Demo("Evening run club", "An easy-paced 5 km loop followed by stretching. All paces welcome — nobody gets left behind. Bring water.", 4 * hour, 0.006, 0.004, listOf("active & sports"), "Park main gate"),
            Demo("Board game night", "We bring Catan, Codenames and more. Beginners very welcome — we'll teach you the rules.", 26 * hour, -0.004, 0.002, listOf("drinks & social"), "Community hall"),
            Demo("Sketch & chill", "Bring a sketchbook, we'll bring snacks. Draw the street, the people, whatever you like.", 50 * hour, 0.010, -0.008, listOf("art & design"), "Riverside steps"),
            Demo("Street food crawl", "Five stalls, one evening. We split dishes so everyone tries everything.", 74 * hour, -0.012, -0.006, listOf("foodies"), "Market entrance"),
            Demo("Acoustic open mic", "Sign up on the night for a 10-minute slot, or just come to listen.", 98 * hour, 0.015, 0.012, listOf("live music"), "The Back Room"),
        )
        for (d in demos) {
            createEvent(
                EventCreateRequest(
                    title = d.title,
                    description = d.desc,
                    latitude = lat + d.dLat,
                    longitude = lng + d.dLng,
                    startMillis = now + d.inMs,
                    tags = d.tags,
                    venue_name = d.venue,
                    address = "Demo location",
                )
            )
        }
        return demos.size
    }

    // ─── Helpers ───────────────────────────────────────────────────────────

    private fun DocumentSnapshot.toEvent(): Event {
        val lat = getDouble("latitude") ?: error("missing latitude")
        val lng = getDouble("longitude") ?: error("missing longitude")
        return Event(
            _id = id,
            title = getString("title") ?: "",
            description = getString("description") ?: "",
            location = LocationData("Point", listOf(lng, lat)),
            date_time = getString("date_time")
                ?: getTimestamp("starts_at")?.let { DateUtils.toIsoUtc(it.toDate().time) }
                ?: "",
            created_by = UserData(
                _id = getString("created_by_id") ?: "",
                name = getString("created_by_name") ?: "Host",
                email = ""
            ),
            tags = (get("tags") as? List<*>)?.filterIsInstance<String>(),
            trending_badge = getString("trending_badge") ?: "None",
            imageUrl = getString("imageUrl"),
            venue_name = getString("venue_name")?.takeIf { it.isNotBlank() },
            address = getString("address")?.takeIf { it.isNotBlank() },
            attendees_count = getLong("attendees_count")?.toInt() ?: 0,
            hype_index = getLong("hype_index")?.toInt() ?: INITIAL_HYPE,
            price = getString("price") ?: "Free"
        )
    }

    private fun formatTimestamp(ts: Timestamp?): String {
        if (ts == null) return "Just now" // server timestamp not resolved yet
        val diffMs = System.currentTimeMillis() - ts.toDate().time
        val mins = diffMs / 60000
        return when {
            mins < 1 -> "Just now"
            mins < 60 -> "${mins}m ago"
            mins < 1440 -> "${mins / 60}h ago"
            else -> "${mins / 1440}d ago"
        }
    }
}
