package com.nearmeet.firebase

import com.google.firebase.Timestamp
import com.google.firebase.auth.AuthCredential
import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.UserProfileChangeRequest
import com.google.firebase.firestore.Blob
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.nearmeet.util.ImageUtils
import com.nearmeet.util.LatLng
import com.google.firebase.firestore.GeoPoint
import com.google.firebase.firestore.ListenerRegistration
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

    /**
     * Hype score: earned only from real engagement (+[HYPE_PER_RSVP] per RSVP, +[HYPE_PER_COMMENT]
     * per comment), capped at [MAX_HYPE]. New meetups start at 0. Mirrored in firestore.rules.
     */
    const val HYPE_PER_RSVP = 3
    const val HYPE_PER_COMMENT = 1
    const val MAX_HYPE = 100
    const val MAX_COMMENT_LENGTH = 500

    // ─── Auth ──────────────────────────────────────────────────────────────

    val currentUser: FirebaseUser? get() = auth.currentUser
    val currentUserId: String? get() = auth.currentUser?.uid
    val currentUserName: String
        get() = auth.currentUser?.displayName?.takeIf { it.isNotBlank() }
            ?: auth.currentUser?.email?.substringBefore('@')
            ?: "NearMeet member"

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

    /**
     * Signs in (or signs up, on first use) with a Google ID token from [com.nearmeet.util.GoogleSignInHelper].
     * If an email/password account already exists with the same Gmail address, Firebase links them
     * into one account (Google is a trusted provider for its own addresses).
     */
    suspend fun signInWithGoogle(idToken: String): FirebaseUser {
        val result = auth.signInWithCredential(GoogleAuthProvider.getCredential(idToken, null)).await()
        val user = result.user ?: error("Google sign-in failed: user is null")
        runCatching { ensureUserDocument(user, user.displayName ?: "") }
        return user
    }

    /** True when the account can re-confirm with a password; Google-only accounts re-confirm with Google. */
    val hasPassword: Boolean
        get() = auth.currentUser?.providerData?.any { it.providerId == EmailAuthProvider.PROVIDER_ID } == true

    fun passwordCredential(password: String): AuthCredential =
        EmailAuthProvider.getCredential(requireUser().email ?: error("Account has no email"), password)

    fun googleCredential(idToken: String): AuthCredential = GoogleAuthProvider.getCredential(idToken, null)

    suspend fun sendPasswordReset(email: String) {
        auth.sendPasswordResetEmail(email.trim()).await()
    }

    fun signOut() = auth.signOut()

    /** Renames the user everywhere new content shows it, plus on their upcoming hosted meetups. */
    suspend fun updateDisplayName(name: String) {
        val user = requireUser()
        val clean = name.trim()
        require(clean.isNotEmpty())
        user.updateProfile(UserProfileChangeRequest.Builder().setDisplayName(clean).build()).await()
        ensureUserDocument(user, clean)
        db.collection("users").document(user.uid).update("name", clean).await()
        runCatching {
            getHostedEvents(null).filterNot { it.hasEnded() }.forEach { e ->
                db.collection("events").document(e._id).update("created_by_name", clean).await()
            }
        }
    }

    /**
     * Permanently deletes the account: hosted meetups (with their comments and photos), the user's
     * RSVPs and comments elsewhere, the profile document, and finally the Auth account.
     * Firebase requires a recent login for this, so the user re-confirms first: [credential] is
     * [passwordCredential] or [googleCredential].
     */
    suspend fun deleteAccount(credential: AuthCredential) {
        val user = requireUser()
        user.reauthenticate(credential).await()
        val uid = user.uid

        getHostedEvents(null).forEach { deleteEvent(it._id) }
        getGoingEvents(null).forEach { runCatching { toggleRsvp(it._id) } }
        // Best effort: needs the comments.userId collection-group index from firestore.indexes.json.
        runCatching {
            val mine = db.collectionGroup("comments").whereEqualTo("userId", uid).limit(400).get().await().documents
            if (mine.isNotEmpty()) db.runBatch { b -> mine.forEach { b.delete(it.reference) } }.await()
        }
        runCatching { clearNotifications() }
        db.collection("users").document(uid).delete().await()
        user.delete().await()
    }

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

    /** Fields a host can set when creating or editing a meetup. */
    private fun contentFields(request: EventCreateRequest): Map<String, Any> = mapOf(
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
    )

    suspend fun getEvent(eventId: String, from: LatLng? = null): Event {
        requireUser()
        val doc = db.collection("events").document(eventId).get().await()
        if (!doc.exists()) throw FirebaseFirestoreException("Event not found", FirebaseFirestoreException.Code.NOT_FOUND)
        return doc.toEvent().withDistanceFrom(from)
    }

    /** Meetups the current user hosts: upcoming first (soonest first), then past (latest first). */
    suspend fun getHostedEvents(from: LatLng?): List<Event> {
        val uid = requireUser().uid
        val snap = db.collection("events").whereEqualTo("created_by_id", uid).limit(200).get().await()
        return sortForProfile(snap.documents.mapNotNull { runCatching { it.toEvent().withDistanceFrom(from) }.getOrNull() })
    }

    /** Meetups the current user has RSVP'd to, sorted like [getHostedEvents]. */
    suspend fun getGoingEvents(from: LatLng?): List<Event> {
        val uid = requireUser().uid
        val snap = db.collection("events").whereArrayContains("attendees", uid).limit(200).get().await()
        return sortForProfile(snap.documents.mapNotNull { runCatching { it.toEvent().withDistanceFrom(from) }.getOrNull() })
    }

    private fun sortForProfile(events: List<Event>): List<Event> {
        val now = System.currentTimeMillis()
        val (past, upcoming) = events.partition { it.hasEnded(now) }
        return upcoming.sortedBy { it.startDate?.time ?: Long.MAX_VALUE } +
            past.sortedByDescending { it.startDate?.time ?: 0L }
    }

    private fun Event.withDistanceFrom(from: LatLng?) =
        if (from == null) this else copy(distance_m = DistanceUtils.meters(from.latitude, from.longitude, latitude, longitude))

    /**
     * Creates the meetup, then uploads [imageBytes] if given. Returns the new id and whether the
     * photo (if any) was saved. A failed photo upload doesn't undo a published meetup.
     */
    suspend fun createEvent(request: EventCreateRequest, imageBytes: ByteArray? = null): Pair<String, Boolean> {
        val user = requireUser()
        val doc = db.collection("events").document()
        val data = hashMapOf<String, Any>(
            "id" to doc.id,
            "created_by_id" to user.uid,
            "created_by_name" to currentUserName,
            "attendees_count" to 0,
            "attendees" to emptyList<String>(),
            "hype_index" to 0,
            "has_image" to false,
            "image_version" to 0L,
            "createdAt" to FieldValue.serverTimestamp()
        )
        data.putAll(contentFields(request))
        doc.set(data).await()
        val imageSaved = imageBytes == null || runCatching { setEventImage(doc.id, imageBytes) }.isSuccess
        return doc.id to imageSaved
    }

    /** Host-only edit (enforced by firestore.rules). Counters, attendees and ownership never change here. */
    suspend fun updateEvent(eventId: String, request: EventCreateRequest) {
        requireUser()
        val ref = db.collection("events").document(eventId)
        val before = ref.get().await()
        ref.update(contentFields(request)).await()

        // Tell people who are going when the time or place changed (not for wording tweaks).
        val oldStart = before.getString("date_time")?.let { DateUtils.parseIso(it)?.time }
        val timeChanged = oldStart != null && kotlin.math.abs(oldStart - request.startMillis) >= 60_000
        val oldLat = before.getDouble("latitude") ?: request.latitude
        val oldLng = before.getDouble("longitude") ?: request.longitude
        val placeChanged = DistanceUtils.meters(oldLat, oldLng, request.latitude, request.longitude) > 50
        if (timeChanged || placeChanged) {
            val change = when {
                timeChanged && placeChanged -> "New time and place: ${DateUtils.friendly(Date(request.startMillis))}"
                timeChanged -> "New time: ${DateUtils.friendly(Date(request.startMillis))}"
                else -> "New place: ${request.venue_name ?: request.address ?: "see the map"}"
            }
            attendeesOf(before).forEach { notify(it, "updated", eventId, request.title.trim(), change) }
        }
    }

    private fun attendeesOf(doc: DocumentSnapshot): List<String> =
        (doc.get("attendees") as? List<*>)?.filterIsInstance<String>().orEmpty()

    /** Deletes the meetup with its comments and photo. Host only. People going are told it's cancelled. */
    suspend fun deleteEvent(eventId: String) {
        requireUser()
        val eventRef = db.collection("events").document(eventId)
        // Notify first: the rules check the attendee list, which disappears with the event.
        runCatching {
            val snap = eventRef.get().await()
            val ended = runCatching { snap.toEvent().hasEnded() }.getOrDefault(true)
            if (!ended) {
                attendeesOf(snap).forEach { notify(it, "cancelled", eventId, snap.getString("title") ?: "") }
            }
        }
        // Comments first: the rules check the parent event's host, so the event must still exist.
        while (true) {
            val batchDocs = eventRef.collection("comments").limit(400).get().await().documents
            if (batchDocs.isEmpty()) break
            db.runBatch { b -> batchDocs.forEach { b.delete(it.reference) } }.await()
        }
        db.collection("event_images").document(eventId).delete().await()
        eventRef.delete().await()
    }

    // ─── Cover photos (stored in Firestore: event_images/{eventId}) ────────

    suspend fun getEventImage(eventId: String): ByteArray? {
        requireUser()
        val doc = db.collection("event_images").document(eventId).get().await()
        return doc.getBlob("data")?.toBytes()
    }

    /** Saves the photo and bumps the event's image_version so every device reloads it. */
    suspend fun setEventImage(eventId: String, bytes: ByteArray) {
        val uid = requireUser().uid
        require(bytes.size <= ImageUtils.MAX_BYTES) { "Image too large" }
        db.collection("event_images").document(eventId).set(
            mapOf("data" to Blob.fromBytes(bytes), "created_by_id" to uid, "updatedAt" to Timestamp.now())
        ).await()
        db.collection("events").document(eventId)
            .update(mapOf("has_image" to true, "image_version" to System.currentTimeMillis()))
            .await()
    }

    suspend fun removeEventImage(eventId: String) {
        requireUser()
        db.collection("events").document(eventId)
            .update(mapOf("has_image" to false, "image_version" to System.currentTimeMillis()))
            .await()
        db.collection("event_images").document(eventId).delete().await()
    }

    data class RsvpResult(val isGoing: Boolean, val attendeesCount: Int)

    /** Toggles the current user's RSVP and returns the new state. Tells the host about new RSVPs. */
    suspend fun toggleRsvp(eventId: String): RsvpResult {
        val uid = requireUser().uid
        val ref = db.collection("events").document(eventId)
        var hostId = ""
        var title = ""
        val result = db.runTransaction { tx ->
            val snap = tx.get(ref)
            hostId = snap.getString("created_by_id") ?: ""
            title = snap.getString("title") ?: ""
            val attendees = (snap.get("attendees") as? List<*>)?.filterIsInstance<String>() ?: emptyList()
            val hype = (snap.getLong("hype_index") ?: 0L).toInt()
            val going = uid !in attendees
            // The host runs the meetup; they can't join their own guest list (only leave it, for old data).
            if (going && uid == hostId) throw IllegalStateException("Hosts can't RSVP to their own meetup")
            val updated = if (going) attendees + uid else attendees - uid
            val newHype = (if (going) hype + HYPE_PER_RSVP else hype - HYPE_PER_RSVP).coerceIn(0, MAX_HYPE)
            tx.update(ref, mapOf("attendees" to updated, "attendees_count" to updated.size, "hype_index" to newHype))
            RsvpResult(going, updated.size)
        }.await()
        if (result.isGoing) notify(hostId, "rsvp", eventId, title)
        return result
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
                        name = doc.getString("userName") ?: "NearMeet member",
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

        // Engagement bump, capped. Not critical: the comment is already saved if this fails.
        var hostId = ""
        var title = ""
        runCatching {
            db.runTransaction { tx ->
                val snap = tx.get(eventRef)
                hostId = snap.getString("created_by_id") ?: ""
                title = snap.getString("title") ?: ""
                val hype = (snap.getLong("hype_index") ?: 0L).toInt()
                if (hype < MAX_HYPE) tx.update(eventRef, "hype_index", minOf(MAX_HYPE, hype + HYPE_PER_COMMENT))
            }.await()
        }
        notify(hostId, "comment", eventId, title, clean)

        return Comment(
            _id = ref.id,
            text = clean,
            user = UserData(_id = user.uid, name = currentUserName, email = ""),
            createdAt = "Just now"
        )
    }

    // ─── Notification inbox (users/{uid}/notifications) ────────────────────
    //
    // No server: whoever causes something writes a notice into the recipient's inbox (the rules only
    // allow notifying a meetup's host, or a host notifying people going), and the recipient's phone
    // picks it up in the background (notifications/InboxWorker) or live while the app is open.

    private fun inbox(uid: String) = db.collection("users").document(uid).collection("notifications")

    /** Best effort: a missed notice must never fail the RSVP / comment / edit that caused it. */
    private suspend fun notify(recipientId: String, type: String, eventId: String, eventTitle: String, text: String? = null) {
        val me = auth.currentUser ?: return
        if (recipientId.isBlank() || recipientId == me.uid) return
        runCatching {
            val data = hashMapOf<String, Any>(
                "type" to type,
                "eventId" to eventId,
                "eventTitle" to eventTitle.take(80),
                "actorId" to me.uid,
                "actorName" to currentUserName.take(60),
                "createdAt" to FieldValue.serverTimestamp(),
                "read" to false,
            )
            text?.let { data["text"] = it.take(140) }
            inbox(recipientId).add(data).await()
        }
    }

    private fun DocumentSnapshot.toNotification(): AppNotification? = runCatching {
        AppNotification(
            id = id,
            type = getString("type") ?: return null,
            eventId = getString("eventId") ?: "",
            eventTitle = getString("eventTitle") ?: "",
            actorName = getString("actorName") ?: "Someone",
            text = getString("text"),
            // Pending server timestamp (just written on this device): treat as now.
            createdAtMillis = getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.toDate()?.time
                ?: System.currentTimeMillis(),
            read = getBoolean("read") ?: false,
        )
    }.getOrNull()

    /** Newest first. */
    suspend fun getNotifications(limit: Long = 50): List<AppNotification> {
        val uid = requireUser().uid
        return inbox(uid).orderBy("createdAt", Query.Direction.DESCENDING).limit(limit).get().await()
            .documents.mapNotNull { it.toNotification() }
    }

    /** Live inbox updates while the app is open. Remove the returned registration when done. */
    fun listenToNotifications(onChange: (List<AppNotification>) -> Unit): ListenerRegistration? {
        val uid = auth.currentUser?.uid ?: return null
        return inbox(uid).orderBy("createdAt", Query.Direction.DESCENDING).limit(50)
            .addSnapshotListener { snap, _ -> snap?.let { s -> onChange(s.documents.mapNotNull { it.toNotification() }) } }
    }

    suspend fun markNotificationsRead(ids: List<String>) {
        val uid = requireUser().uid
        if (ids.isEmpty()) return
        ids.chunked(400).forEach { chunk ->
            db.runBatch { b -> chunk.forEach { b.update(inbox(uid).document(it), "read", true) } }.await()
        }
    }

    suspend fun clearNotifications() {
        val uid = requireUser().uid
        while (true) {
            val docs = inbox(uid).limit(400).get().await().documents
            if (docs.isEmpty()) break
            db.runBatch { b -> docs.forEach { b.delete(it.reference) } }.await()
        }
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
                name = getString("created_by_name") ?: "NearMeet member",
                email = ""
            ),
            tags = (get("tags") as? List<*>)?.filterIsInstance<String>(),
            hasImage = getBoolean("has_image") ?: false,
            imageVersion = getLong("image_version") ?: 0L,
            venue_name = getString("venue_name")?.takeIf { it.isNotBlank() },
            address = getString("address")?.takeIf { it.isNotBlank() },
            attendees_count = getLong("attendees_count")?.toInt() ?: 0,
            hype_index = getLong("hype_index")?.toInt() ?: 0,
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
