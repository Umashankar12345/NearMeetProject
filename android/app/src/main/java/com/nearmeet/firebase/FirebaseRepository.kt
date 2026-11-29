package com.nearmeet.firebase

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.GeoPoint
import com.google.firebase.firestore.Query
import com.nearmeet.models.*
import kotlinx.coroutines.tasks.await

/** Central Firebase data access layer. Replaces Retrofit/Express/MongoDB. */
object FirebaseRepository {

    private val auth: FirebaseAuth get() = FirebaseAuth.getInstance()
    private val db: FirebaseFirestore get() = FirebaseFirestore.getInstance()

    // ─── Auth ───────────────────────────────────────────────────────────────

    val currentUser: FirebaseUser? get() = auth.currentUser
    val currentUserId: String? get() = auth.currentUser?.uid
    val currentUserName: String? get() = auth.currentUser?.displayName

    suspend fun signUp(name: String, email: String, password: String): FirebaseUser {
        val result = auth.createUserWithEmailAndPassword(email, password).await()
        val user = result.user ?: error("Sign-up failed: user is null")

        // Update display name
        val profileUpdate = com.google.firebase.auth.UserProfileChangeRequest.Builder()
            .setDisplayName(name)
            .build()
        user.updateProfile(profileUpdate).await()

        // Create user document in Firestore
        db.collection("users").document(user.uid).set(
            mapOf(
                "name" to name,
                "email" to email,
                "uid" to user.uid,
                "createdAt" to com.google.firebase.Timestamp.now(),
                "saved_events" to emptyList<String>(),
                "category_preferences" to emptyList<String>()
            )
        ).await()

        return user
    }

    suspend fun signIn(email: String, password: String): FirebaseUser {
        val result = auth.signInWithEmailAndPassword(email, password).await()
        return result.user ?: error("Sign-in failed: user is null")
    }

    fun signOut() = auth.signOut()

    // ─── Events ─────────────────────────────────────────────────────────────

    /**
     * Fetch events within [radiusKm] kilometres of the given coordinates.
     * Firestore doesn't support native geo-queries, so we approximate with
     * a lat/lng bounding box and sort by hype_index client-side.
     */
    suspend fun getNearbyEvents(
        lat: Double,
        lng: Double,
        radiusKm: Double = 5.0
    ): List<Event> {
        val latDelta = radiusKm / 111.0        // ~1° lat = 111 km
        val lngDelta = radiusKm / (111.0 * Math.cos(Math.toRadians(lat)))

        val snapshot = db.collection("events")
            .whereGreaterThan("latitude", lat - latDelta)
            .whereLessThan("latitude", lat + latDelta)
            .orderBy("latitude")
            .orderBy("hype_index", Query.Direction.DESCENDING)
            .limit(50)
            .get()
            .await()

        return snapshot.documents.mapNotNull { doc ->
            try {
                val docLng = doc.getDouble("longitude") ?: return@mapNotNull null
                if (docLng < lng - lngDelta || docLng > lng + lngDelta) return@mapNotNull null
                doc.toEvent()
            } catch (e: Exception) {
                null
            }
        }
    }

    suspend fun createEvent(request: EventCreateRequest, userId: String, userName: String): String {
        val doc = db.collection("events").document()
        val data = hashMapOf(
            "id" to doc.id,
            "title" to request.title,
            "description" to request.description,
            "latitude" to request.latitude,
            "longitude" to request.longitude,
            "geoPoint" to GeoPoint(request.latitude, request.longitude),
            "date_time" to request.date_time,
            "venue_name" to (request.venue_name ?: ""),
            "address" to (request.address ?: ""),
            "tags" to (request.tags ?: emptyList<String>()),
            "price" to (request.price ?: "Free RSVP"),
            "created_by_id" to userId,
            "created_by_name" to userName,
            "attendees_count" to 0,
            "attendees" to emptyList<String>(),
            "hype_index" to 75,
            "trending_badge" to "None",
            "createdAt" to com.google.firebase.Timestamp.now()
        )
        doc.set(data).await()
        return doc.id
    }

    suspend fun rsvpEvent(eventId: String, userId: String): Boolean {
        val ref = db.collection("events").document(eventId)
        return db.runTransaction { tx ->
            val snap = tx.get(ref)
            val attendees = (snap.get("attendees") as? List<*>)?.filterIsInstance<String>() ?: emptyList()
            if (userId in attendees) {
                // Cancel RSVP
                val updated = attendees - userId
                val newHype = maxOf(0, (snap.getLong("hype_index") ?: 75).toInt() - 2)
                tx.update(ref, mapOf("attendees" to updated, "attendees_count" to updated.size, "hype_index" to newHype))
                false
            } else {
                // Add RSVP
                val updated = attendees + userId
                val newHype = minOf(100, (snap.getLong("hype_index") ?: 75).toInt() + 3)
                tx.update(ref, mapOf("attendees" to updated, "attendees_count" to updated.size, "hype_index" to newHype))
                true
            }
        }.await()
    }

    suspend fun isRsvped(eventId: String, userId: String): Boolean {
        val doc = db.collection("events").document(eventId).get().await()
        val attendees = (doc.get("attendees") as? List<*>)?.filterIsInstance<String>() ?: emptyList()
        return userId in attendees
    }

    // ─── Comments ───────────────────────────────────────────────────────────

    suspend fun getComments(eventId: String): List<Comment> {
        val snapshot = db.collection("events").document(eventId)
            .collection("comments")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(50)
            .get()
            .await()

        return snapshot.documents.mapNotNull { doc ->
            try {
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
            } catch (e: Exception) { null }
        }
    }

    suspend fun addComment(eventId: String, text: String, userId: String, userName: String): Comment {
        val ref = db.collection("events").document(eventId).collection("comments").document()
        val ts = com.google.firebase.Timestamp.now()
        ref.set(
            mapOf(
                "text" to text,
                "userId" to userId,
                "userName" to userName,
                "createdAt" to ts
            )
        ).await()

        // Bump hype slightly for engagement
        db.collection("events").document(eventId)
            .update("hype_index", com.google.firebase.firestore.FieldValue.increment(1))

        return Comment(
            _id = ref.id,
            text = text,
            user = UserData(_id = userId, name = userName, email = ""),
            createdAt = "Just now"
        )
    }

    // ─── User profile ────────────────────────────────────────────────────────

    suspend fun getUserProfile(userId: String): Map<String, Any?>? {
        val doc = db.collection("users").document(userId).get().await()
        return if (doc.exists()) doc.data else null
    }

    // ─── Helpers ─────────────────────────────────────────────────────────────

    private fun com.google.firebase.firestore.DocumentSnapshot.toEvent(): Event {
        val lat = getDouble("latitude") ?: 0.0
        val lng = getDouble("longitude") ?: 0.0
        return Event(
            _id = id,
            title = getString("title") ?: "",
            description = getString("description") ?: "",
            location = LocationData("Point", listOf(lng, lat)),
            date_time = getString("date_time") ?: "",
            created_by = UserData(
                _id = getString("created_by_id") ?: "",
                name = getString("created_by_name") ?: "Host",
                email = ""
            ),
            tags = (get("tags") as? List<*>)?.filterIsInstance<String>(),
            trending_badge = getString("trending_badge") ?: "None",
            imageUrl = getString("imageUrl"),
            venue_name = getString("venue_name"),
            address = getString("address"),
            attendees_count = getLong("attendees_count")?.toInt() ?: 0,
            hype_index = getLong("hype_index")?.toInt() ?: 75,
            price = getString("price") ?: "Free RSVP"
        )
    }

    private fun formatTimestamp(ts: com.google.firebase.Timestamp?): String {
        if (ts == null) return "Recently"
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
