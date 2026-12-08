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
import com.nearmeet.util.UserMessageException
import com.google.android.gms.tasks.Task
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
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

    /** How long to wait for the server to confirm a write before treating it as queued offline. */
    private const val WRITE_CONFIRM_MS = 8_000L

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

    fun signOut() {
        blockedCache = null
        auth.signOut()
    }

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
        runCatching {
            val blocked = blockedRef(uid).limit(400).get().await().documents
            if (blocked.isNotEmpty()) db.runBatch { b -> blocked.forEach { b.delete(it.reference) } }.await()
        }
        blockedCache = null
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
        val blocked = blockedIds()
        return snapshot.documents
            .mapNotNull { doc -> runCatching { doc.toEventWithSpot() }.getOrNull() }
            .filter { it.created_by?._id !in blocked } // hosts you've blocked
            .map { it.copy(distance_m = DistanceUtils.meters(lat, lng, it.latitude, it.longitude)) }
            .filter { (it.distance_m ?: Double.MAX_VALUE) <= radiusM && !it.hasEnded(now) }
            .sortedWith(compareByDescending<Event> { it.hype_index }.thenBy { it.distance_m })
    }

    /**
     * Fields a host can set when creating or editing a meetup.
     *
     * "Ask to join" meetups publish only an approximate spot (rounded to ~1 km) and no venue or
     * address; the exact spot goes to events/{id}/private/spot, which only the host and approved
     * guests can read (firestore.rules). The nearby search and map still work on the rough point.
     */
    private fun contentFields(request: EventCreateRequest): Map<String, Any> {
        val lat = if (request.requiresApproval) roughen(request.latitude) else request.latitude
        val lng = if (request.requiresApproval) roughen(request.longitude) else request.longitude
        return mapOf(
            "title" to request.title.trim(),
            "description" to request.description.trim(),
            "latitude" to lat,
            "longitude" to lng,
            "geoPoint" to GeoPoint(lat, lng),
            "date_time" to DateUtils.toIsoUtc(request.startMillis),
            "starts_at" to Timestamp(Date(request.startMillis)),
            "venue_name" to (if (request.requiresApproval) "" else request.venue_name ?: ""),
            "address" to (if (request.requiresApproval) "" else request.address ?: ""),
            "tags" to request.tags,
            "capacity" to (request.capacity ?: 0), // 0 = no limit
            "requires_approval" to request.requiresApproval,
        )
    }

    /** Rounds a coordinate to 2 decimals (~1.1 km): stable, so it never hints at the real spot by moving. */
    private fun roughen(value: Double): Double = Math.round(value * 100) / 100.0

    private fun spotRef(eventId: String) =
        db.collection("events").document(eventId).collection("private").document("spot")

    private fun spotFields(request: EventCreateRequest): Map<String, Any> = mapOf(
        "latitude" to request.latitude,
        "longitude" to request.longitude,
        "venue_name" to (request.venue_name ?: "").take(80),
        "address" to (request.address ?: "").take(200),
    )

    /**
     * Builds the event; for an "Ask to join" meetup the host and approved guests also get the exact
     * spot (everyone else keeps the rough one, with [Event.exactLocation] = false).
     */
    private suspend fun DocumentSnapshot.toEventWithSpot(): Event {
        val event = toEvent()
        if (!event.requiresApproval) return event
        val me = auth.currentUser?.uid ?: return event
        if (me != event.created_by?._id && me !in attendeesOf(this)) return event
        val spot = runCatching { spotRef(event._id).get().await() }.getOrNull()
        if (spot == null || !spot.exists()) return event
        val lat = spot.getDouble("latitude") ?: return event
        val lng = spot.getDouble("longitude") ?: return event
        return event.copy(
            location = LocationData("Point", listOf(lng, lat)),
            venue_name = spot.getString("venue_name")?.takeIf { it.isNotBlank() },
            address = spot.getString("address")?.takeIf { it.isNotBlank() },
            exactLocation = true,
        )
    }

    suspend fun getEvent(eventId: String, from: LatLng? = null): Event {
        requireUser()
        val doc = db.collection("events").document(eventId).get().await()
        if (!doc.exists()) throw FirebaseFirestoreException("Event not found", FirebaseFirestoreException.Code.NOT_FOUND)
        return doc.toEventWithSpot().withDistanceFrom(from)
    }

    /** Meetups the current user hosts: upcoming first (soonest first), then past (latest first). */
    suspend fun getHostedEvents(from: LatLng?): List<Event> {
        val uid = requireUser().uid
        val snap = db.collection("events").whereEqualTo("created_by_id", uid).limit(200).get().await()
        return sortForProfile(snap.documents.mapNotNull { runCatching { it.toEventWithSpot().withDistanceFrom(from) }.getOrNull() })
    }

    /** Meetups the current user has RSVP'd to (or been approved for), sorted like [getHostedEvents]. */
    suspend fun getGoingEvents(from: LatLng?): List<Event> {
        val uid = requireUser().uid
        val snap = db.collection("events").whereArrayContains("attendees", uid).limit(200).get().await()
        return sortForProfile(snap.documents.mapNotNull { runCatching { it.toEventWithSpot().withDistanceFrom(from) }.getOrNull() })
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
     * Firestore keeps writes made while offline and sends them when the connection returns, but the
     * write's Task only completes once the server confirms it, which never happens offline. Waiting
     * on it directly would leave a spinner running forever. So: wait up to [WRITE_CONFIRM_MS], and
     * if there's no answer yet, report the write as queued (it is safely stored on the device).
     * Real failures (e.g. permission denied) still throw.
     */
    private suspend fun Task<*>.confirmOrQueue(): Boolean =
        withTimeoutOrNull(WRITE_CONFIRM_MS) { await(); true } ?: false

    /** [queued] = saved on this device and will go live when the connection returns. */
    data class CreateResult(val id: String, val photoSaved: Boolean, val queued: Boolean)

    /**
     * Creates the meetup, then uploads [imageBytes] if given. A failed photo upload doesn't undo a
     * published meetup. Works offline: the meetup is queued and published on reconnect.
     */
    suspend fun createEvent(request: EventCreateRequest, imageBytes: ByteArray? = null): CreateResult {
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
        val confirmed = db.runBatch { b ->
            b.set(doc, data)
            if (request.requiresApproval) b.set(spotRef(doc.id), spotFields(request))
        }.confirmOrQueue()
        // Offline: queue the photo too, without waiting again for a server that isn't there.
        val photoSaved = imageBytes == null || runCatching { setEventImage(doc.id, imageBytes, waitForServer = confirmed) }.isSuccess
        return CreateResult(doc.id, photoSaved, queued = !confirmed)
    }

    /**
     * Host-only edit (enforced by firestore.rules). Counters, attendees and ownership never change here.
     * Returns true if the change was queued offline rather than confirmed.
     */
    suspend fun updateEvent(eventId: String, request: EventCreateRequest): Boolean {
        requireUser()
        val ref = db.collection("events").document(eventId)
        val before = ref.get().await() // falls back to the device cache when offline
        val going = (before.getLong("attendees_count") ?: 0L).toInt()
        request.capacity?.let { cap ->
            if (cap < going) throw UserMessageException("$going people are already going, so the limit can't be lower than $going.")
        }
        // Compare against the exact old spot (the private one, if the meetup was "Ask to join").
        val oldSpot = before.toEventWithSpot()
        val confirmed = db.runBatch { b ->
            b.update(ref, contentFields(request))
            if (request.requiresApproval) b.set(spotRef(eventId), spotFields(request))
            else if (before.getBoolean("requires_approval") == true) b.delete(spotRef(eventId)) // now public
        }.confirmOrQueue()

        // Tell people who are going when the time or place changed (not for wording tweaks).
        val oldStart = before.getString("date_time")?.let { DateUtils.parseIso(it)?.time }
        val timeChanged = oldStart != null && kotlin.math.abs(oldStart - request.startMillis) >= 60_000
        val oldLat = oldSpot.latitude
        val oldLng = oldSpot.longitude
        val placeChanged = DistanceUtils.meters(oldLat, oldLng, request.latitude, request.longitude) > 50
        if (timeChanged || placeChanged) {
            val change = when {
                timeChanged && placeChanged -> "New time and place: ${DateUtils.friendly(Date(request.startMillis))}"
                timeChanged -> "New time: ${DateUtils.friendly(Date(request.startMillis))}"
                else -> "New place: ${request.venue_name ?: request.address ?: "see the map"}"
            }
            attendeesOf(before).forEach { notify(it, "updated", eventId, request.title.trim(), change) }
        }
        return !confirmed
    }

    private fun attendeesOf(doc: DocumentSnapshot): List<String> =
        (doc.get("attendees") as? List<*>)?.filterIsInstance<String>().orEmpty()

    /** People the host removed: they can't RSVP or ask to join this meetup again. */
    private fun bannedOf(doc: DocumentSnapshot): List<String> =
        (doc.get("banned") as? List<*>)?.filterIsInstance<String>().orEmpty()

    /**
     * Deletes the meetup with its comments, guest list and photo. Host only. People going are told
     * it's cancelled. Returns true if the deletion was queued offline rather than confirmed.
     */
    suspend fun deleteEvent(eventId: String): Boolean {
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
        // Comments and guest list first: the rules check the parent event's host, so it must still exist.
        // (Writes from one device reach the server in order, so this also holds when queued offline.)
        // Pending deletes show up in the local cache too, so these loops also end when offline.
        val writes = mutableListOf<Task<*>>()
        for (sub in listOf("comments", "attendees", "requests", "private")) {
            var rounds = 0
            while (rounds++ < 50) {
                val docs = eventRef.collection(sub).limit(400).get().await().documents
                if (docs.isEmpty()) break
                writes += db.runBatch { b -> docs.forEach { b.delete(it.reference) } }
            }
        }
        writes += db.collection("event_images").document(eventId).delete()
        writes += eventRef.delete()
        // One shared wait for all of them, so going offline doesn't stack up timeouts.
        val confirmed = withTimeoutOrNull(WRITE_CONFIRM_MS) { writes.forEach { it.await() }; true } ?: false
        return !confirmed
    }

    // ─── Cover photos (stored in Firestore: event_images/{eventId}) ────────

    suspend fun getEventImage(eventId: String): ByteArray? {
        requireUser()
        val doc = db.collection("event_images").document(eventId).get().await()
        return doc.getBlob("data")?.toBytes()
    }

    /** Saves the photo and bumps the event's image_version so every device reloads it. */
    suspend fun setEventImage(eventId: String, bytes: ByteArray, waitForServer: Boolean = true) {
        val uid = requireUser().uid
        require(bytes.size <= ImageUtils.MAX_BYTES) { "Image too large" }
        val image = db.collection("event_images").document(eventId).set(
            mapOf("data" to Blob.fromBytes(bytes), "created_by_id" to uid, "updatedAt" to Timestamp.now())
        )
        val flag = db.collection("events").document(eventId)
            .update(mapOf("has_image" to true, "image_version" to System.currentTimeMillis()))
        if (waitForServer && image.confirmOrQueue()) flag.confirmOrQueue()
    }

    suspend fun removeEventImage(eventId: String) {
        requireUser()
        val flag = db.collection("events").document(eventId)
            .update(mapOf("has_image" to false, "image_version" to System.currentTimeMillis()))
        val image = db.collection("event_images").document(eventId).delete()
        if (flag.confirmOrQueue()) image.confirmOrQueue()
    }

    data class RsvpResult(val isGoing: Boolean, val attendeesCount: Int)

    /**
     * Toggles the current user's RSVP and returns the new state. Tells the host about new RSVPs.
     * Also adds/removes the user's guest-list entry (events/{id}/attendees/{uid}: name only, no email)
     * in the same transaction, so the "Who's going" list always matches the attendee ids.
     * Needs a connection (Firestore transactions don't run offline): it fails fast with "can't reach".
     */
    suspend fun toggleRsvp(eventId: String): RsvpResult {
        val uid = requireUser().uid
        val ref = db.collection("events").document(eventId)
        val guestRef = ref.collection("attendees").document(uid)
        val myName = currentUserName.take(60)
        var hostId = ""
        var title = ""
        val result = deniedAs("You can't join this meetup.") { db.runTransaction { tx ->
            val snap = tx.get(ref)
            hostId = snap.getString("created_by_id") ?: ""
            title = snap.getString("title") ?: ""
            val attendees = (snap.get("attendees") as? List<*>)?.filterIsInstance<String>() ?: emptyList()
            val hype = (snap.getLong("hype_index") ?: 0L).toInt()
            val going = uid !in attendees
            // The host runs the meetup; they can't join their own guest list (only leave it, for old data).
            if (going && uid == hostId) throw UserMessageException("Hosts can't RSVP to their own meetup.")
            if (going && uid in bannedOf(snap)) throw UserMessageException("The host has removed you from this meetup.")
            if (going && snap.getBoolean("requires_approval") == true) {
                throw UserMessageException("This meetup needs the host's approval. Send a request to join instead.")
            }
            // Checked inside the transaction, so two people can't both take the last spot.
            val capacity = (snap.getLong("capacity") ?: 0L).toInt()
            if (going && capacity > 0 && attendees.size >= capacity) throw UserMessageException("Sorry, this meetup is full.")
            val updated = if (going) attendees + uid else attendees - uid
            val newHype = (if (going) hype + HYPE_PER_RSVP else hype - HYPE_PER_RSVP).coerceIn(0, MAX_HYPE)
            tx.update(ref, mapOf("attendees" to updated, "attendees_count" to updated.size, "hype_index" to newHype))
            if (going) tx.set(guestRef, mapOf("name" to myName, "joinedAt" to FieldValue.serverTimestamp()))
            else tx.delete(guestRef)
            RsvpResult(going, updated.size)
        }.await() }
        if (result.isGoing) notify(hostId, "rsvp", eventId, title)
        return result
    }

    suspend fun isRsvped(eventId: String): Boolean {
        val uid = requireUser().uid
        val doc = db.collection("events").document(eventId).get().await()
        val attendees = (doc.get("attendees") as? List<*>)?.filterIsInstance<String>() ?: emptyList()
        return uid in attendees
    }

    // ─── Ask to join (events/{id}/requests/{uid}) and removing guests ─────
    //
    // Flow: requested → approved (added to attendees + guest list, sees the exact spot)
    //                 → declined (request deleted)          or the requester withdraws it.
    // Any guest (on any meetup) can be removed by the host; removed people can't come back.

    private fun requestRef(eventId: String, uid: String) =
        db.collection("events").document(eventId).collection("requests").document(uid)

    /** Whether the current user has a pending request for this meetup. */
    suspend fun hasPendingRequest(eventId: String): Boolean {
        val uid = requireUser().uid
        return requestRef(eventId, uid).get().await().exists()
    }

    /** Asks the host to join an "Ask to join" meetup. */
    suspend fun requestToJoin(eventId: String) {
        val uid = requireUser().uid
        val snap = db.collection("events").document(eventId).get().await()
        if (!snap.exists()) throw FirebaseFirestoreException("Event not found", FirebaseFirestoreException.Code.NOT_FOUND)
        val event = snap.toEvent()
        when {
            uid == event.created_by?._id -> throw UserMessageException("This is your own meetup.")
            uid in bannedOf(snap) -> throw UserMessageException("The host has removed you from this meetup.")
            uid in attendeesOf(snap) -> throw UserMessageException("You're already going.")
            event.isFull -> throw UserMessageException("Sorry, this meetup is full.")
        }
        deniedAs("You can't ask to join this meetup.") {
            requestRef(eventId, uid).set(
                mapOf("name" to currentUserName.take(60), "requestedAt" to FieldValue.serverTimestamp())
            ).await()
        }
        notify(event.created_by?._id ?: "", "request", eventId, event.title)
    }

    /** Withdraws the current user's pending request. */
    suspend fun cancelRequest(eventId: String) {
        val uid = requireUser().uid
        requestRef(eventId, uid).delete().await()
    }

    /** Pending requests, oldest first. Host only (the rules refuse anyone else). */
    suspend fun getJoinRequests(eventId: String): List<JoinRequest> {
        requireUser()
        val blocked = blockedIds()
        val snap = db.collection("events").document(eventId).collection("requests")
            .orderBy("requestedAt", Query.Direction.ASCENDING).limit(200).get().await()
        return snap.documents.filter { it.id !in blocked }.map {
            JoinRequest(
                userId = it.id,
                name = it.getString("name")?.takeIf { n -> n.isNotBlank() } ?: "NearMeet member",
                requestedAtMillis = it.getTimestamp("requestedAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    ?.toDate()?.time ?: System.currentTimeMillis(),
            )
        }
    }

    /**
     * Host approves a request: in one transaction the person joins the attendee list and guest list
     * (respecting the guest limit) and the request is removed. They're then told they're in.
     * Returns the new number of people going.
     */
    suspend fun approveRequest(eventId: String, userId: String): Int {
        requireUser()
        val ref = db.collection("events").document(eventId)
        val reqRef = requestRef(eventId, userId)
        var title = ""
        val count = db.runTransaction { tx ->
            val snap = tx.get(ref)
            val req = tx.get(reqRef)
            title = snap.getString("title") ?: ""
            if (!req.exists()) throw UserMessageException("This request was withdrawn.")
            val attendees = attendeesOf(snap)
            if (userId in attendees) {
                tx.delete(reqRef)
                return@runTransaction attendees.size
            }
            val capacity = (snap.getLong("capacity") ?: 0L).toInt()
            if (capacity > 0 && attendees.size >= capacity) {
                throw UserMessageException("The meetup is full. Raise the guest limit to approve more people.")
            }
            val updated = attendees + userId // appended last: the rules check the newest entry
            val hype = (snap.getLong("hype_index") ?: 0L).toInt()
            tx.update(ref, mapOf(
                "attendees" to updated,
                "attendees_count" to updated.size,
                "hype_index" to (hype + HYPE_PER_RSVP).coerceIn(0, MAX_HYPE),
            ))
            tx.set(ref.collection("attendees").document(userId), mapOf(
                "name" to (req.getString("name") ?: "NearMeet member").take(60),
                "joinedAt" to FieldValue.serverTimestamp(),
            ))
            tx.delete(reqRef)
            updated.size
        }.await()
        notify(userId, "approved", eventId, title)
        return count
    }

    /** Host declines a request. The person is told (while the request still exists, as the rules require). */
    suspend fun declineRequest(eventId: String, userId: String) {
        requireUser()
        val title = runCatching { db.collection("events").document(eventId).get().await().getString("title") }.getOrNull() ?: ""
        notify(userId, "declined", eventId, title)
        requestRef(eventId, userId).delete().await()
    }

    /**
     * Host removes a guest: off the attendee list and guest list, and onto the meetup's `banned`
     * list so they can't RSVP or ask again. Works on any meetup. Returns the new number going.
     */
    suspend fun removeGuest(eventId: String, userId: String): Int {
        requireUser()
        val ref = db.collection("events").document(eventId)
        var title = ""
        val count = db.runTransaction { tx ->
            val snap = tx.get(ref)
            title = snap.getString("title") ?: ""
            val attendees = attendeesOf(snap)
            if (userId !in attendees) throw UserMessageException("They're no longer on the guest list.")
            val updated = attendees - userId
            val hype = (snap.getLong("hype_index") ?: 0L).toInt()
            tx.update(ref, mapOf(
                "attendees" to updated,
                "attendees_count" to updated.size,
                "hype_index" to (hype - HYPE_PER_RSVP).coerceIn(0, MAX_HYPE),
                "banned" to (bannedOf(snap) + userId).distinct(),
            ))
            tx.delete(ref.collection("attendees").document(userId))
            updated.size
        }.await()
        notify(userId, "removed", eventId, title)
        return count
    }

    // ─── Comments ──────────────────────────────────────────────────────────

    private fun comments(eventId: String) = db.collection("events").document(eventId).collection("comments")

    private fun DocumentSnapshot.toComment(): Comment? = runCatching {
        Comment(
            _id = id,
            text = getString("text") ?: "",
            user = UserData(
                _id = getString("userId") ?: "",
                name = getString("userName") ?: "NearMeet member",
                email = ""
            ),
            createdAt = formatTimestamp(getTimestamp("createdAt")),
            edited = getTimestamp("editedAt") != null,
            pending = metadata.hasPendingWrites(),
        )
    }.getOrNull()

    /**
     * Live comments, newest first: new, edited and deleted comments appear without reopening the
     * meetup. Your own comment shows instantly (even offline) with [Comment.pending] = true until
     * the server has it. Comments by people you've blocked are left out. Remove the returned
     * registration when the screen closes.
     */
    fun listenToComments(
        eventId: String,
        onChange: (List<Comment>) -> Unit,
        onError: (Exception) -> Unit,
    ): ListenerRegistration? {
        if (auth.currentUser == null) return null
        return comments(eventId).orderBy("createdAt", Query.Direction.DESCENDING).limit(50)
            .addSnapshotListener(com.google.firebase.firestore.MetadataChanges.INCLUDE) { snap, e ->
                if (e != null) onError(e)
                else snap?.let { s ->
                    val blocked = cachedBlocked()
                    onChange(s.documents.mapNotNull { it.toComment() }.filter { it.user?._id !in blocked })
                }
            }
    }

    /**
     * Posts a comment. Returns once it's on the server, or after [WRITE_CONFIRM_MS] when offline
     * (it's then queued and the live list shows it as "Sending…").
     */
    suspend fun addComment(eventId: String, text: String) {
        val user = requireUser()
        val clean = text.trim().take(MAX_COMMENT_LENGTH)
        require(clean.isNotEmpty()) { "Comment is empty" }
        val eventRef = db.collection("events").document(eventId)
        val confirmed = deniedAs("You can't comment on this meetup.") {
            comments(eventId).document().set(
                mapOf(
                    "text" to clean,
                    "userId" to user.uid,
                    "userName" to currentUserName,
                    "createdAt" to Timestamp.now()
                )
            ).confirmOrQueue()
        }
        if (!confirmed) return // offline: skip the hype bump and notice (transactions need a connection)

        // Engagement bump, capped. Not critical: the comment is already saved if this fails.
        var hostId = ""
        var title = ""
        runCatching {
            withTimeoutOrNull(WRITE_CONFIRM_MS) {
                db.runTransaction { tx ->
                    val snap = tx.get(eventRef)
                    hostId = snap.getString("created_by_id") ?: ""
                    title = snap.getString("title") ?: ""
                    val hype = (snap.getLong("hype_index") ?: 0L).toInt()
                    if (hype < MAX_HYPE) tx.update(eventRef, "hype_index", minOf(MAX_HYPE, hype + HYPE_PER_COMMENT))
                }.await()
            }
        }
        notify(hostId, "comment", eventId, title, clean)
    }

    /** Edits your own comment (the rules only allow the author to change the text). */
    suspend fun editComment(eventId: String, commentId: String, text: String) {
        requireUser()
        val clean = text.trim().take(MAX_COMMENT_LENGTH)
        require(clean.isNotEmpty()) { "Comment is empty" }
        comments(eventId).document(commentId)
            .update(mapOf("text" to clean, "editedAt" to Timestamp.now()))
            .confirmOrQueue()
    }

    /** Deletes a comment: its author, or the meetup's host (moderation), per the rules. */
    suspend fun deleteComment(eventId: String, commentId: String) {
        requireUser()
        comments(eventId).document(commentId).delete().confirmOrQueue()
    }

    // ─── Guest list (events/{id}/attendees/{uid}) ──────────────────────────

    /**
     * Who's going, oldest RSVP first. Names only: emails stay private. Written by each attendee
     * in [toggleRsvp]. People who RSVP'd before the guest list existed show as "NearMeet member".
     */
    suspend fun getGuestList(eventId: String, attendeeCount: Int): List<UserData> {
        requireUser()
        val snap = db.collection("events").document(eventId).collection("attendees")
            .orderBy("joinedAt", Query.Direction.ASCENDING).limit(200).get().await()
        val named = snap.documents.map {
            UserData(_id = it.id, name = it.getString("name")?.takeIf { n -> n.isNotBlank() } ?: "NearMeet member", email = "")
        }
        // Older RSVPs (from before guest-list entries existed) have no entry: show them as a count.
        val missing = (attendeeCount - named.size).coerceAtLeast(0)
        return named + List(missing) { UserData(_id = "legacy-$it", name = "NearMeet member", email = "") }
    }

    // ─── Safety: blocking and reports ──────────────────────────────────────
    //
    // Blocking is stored in your private profile (users/{me}/blocked/{theirId}). Here it hides their
    // meetups, comments, join requests and notices from you. The rules also stop them RSVPing to,
    // asking to join, commenting on or sending notices about your meetups (firestore.rules: blockedBy).
    // Reports go to the write-only `reports` collection, reviewed in the Firebase console.

    /** Blocked ids for the signed-in user (uid → ids), loaded once per session. */
    @Volatile private var blockedCache: Pair<String, Set<String>>? = null

    private fun blockedRef(owner: String) = db.collection("users").document(owner).collection("blocked")

    /** What's known right now, for live listeners that can't suspend. Filled by [blockedIds]. */
    private fun cachedBlocked(): Set<String> {
        val uid = auth.currentUser?.uid ?: return emptySet()
        return blockedCache?.takeIf { it.first == uid }?.second.orEmpty()
    }

    /** People the current user has blocked. Never fails: worst case nobody is hidden. */
    suspend fun blockedIds(): Set<String> {
        val uid = auth.currentUser?.uid ?: return emptySet()
        blockedCache?.takeIf { it.first == uid }?.let { return it.second }
        val ids = runCatching { blockedRef(uid).get().await().documents.map { it.id }.toSet() }
            .getOrElse { return emptySet() }
        blockedCache = uid to ids
        return ids
    }

    /** For Profile → Blocked people, most recent first. */
    suspend fun getBlockedUsers(): List<BlockedUser> {
        val uid = requireUser().uid
        val docs = blockedRef(uid).orderBy("blockedAt", Query.Direction.DESCENDING).limit(500).get().await().documents
        blockedCache = uid to docs.map { it.id }.toSet()
        return docs.map { BlockedUser(it.id, it.getString("name")?.takeIf { n -> n.isNotBlank() } ?: "NearMeet member") }
    }

    suspend fun blockUser(userId: String, name: String) {
        val uid = requireUser().uid
        if (userId.isBlank() || userId.startsWith("legacy-")) throw UserMessageException("This person can't be blocked.")
        if (userId == uid) throw UserMessageException("You can't block yourself.")
        val current = blockedIds()
        blockedRef(uid).document(userId)
            .set(mapOf("name" to name.take(60), "blockedAt" to FieldValue.serverTimestamp()))
            .confirmOrQueue()
        blockedCache = uid to (current + userId)
    }

    suspend fun unblockUser(userId: String) {
        val uid = requireUser().uid
        val current = blockedIds()
        blockedRef(uid).document(userId).delete().confirmOrQueue()
        blockedCache = uid to (current - userId)
    }

    /**
     * Reports a meetup ([kind] "event"), a comment ("comment") or a person ("user"). [content] is a
     * copy of what's reported, so it can still be reviewed if it's edited or deleted later.
     */
    suspend fun report(
        kind: String,
        eventId: String,
        targetUserId: String,
        targetName: String,
        content: String,
        reason: ReportReason,
        details: String,
        commentId: String? = null,
    ) {
        val uid = requireUser().uid
        val data = hashMapOf<String, Any>(
            "kind" to kind,
            "eventId" to eventId,
            "targetUserId" to targetUserId,
            "targetName" to targetName.take(60),
            "content" to content.take(2000),
            "reason" to reason.code,
            "details" to details.trim().take(500),
            "reporterId" to uid,
            "createdAt" to FieldValue.serverTimestamp(),
        )
        commentId?.let { data["commentId"] = it }
        db.collection("reports").document().set(data).confirmOrQueue()
    }

    /** Turns a rules refusal (e.g. the host blocked you) into a plain message. */
    private inline fun <T> deniedAs(message: String, block: () -> T): T = try {
        block()
    } catch (e: FirebaseFirestoreException) {
        if (e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) throw UserMessageException(message) else throw e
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
            inbox(recipientId).add(data).confirmOrQueue() // never blocks the caller when offline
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
            actorId = getString("actorId") ?: "",
        )
    }.getOrNull()

    /** Newest first, without notices from people you've blocked. */
    suspend fun getNotifications(limit: Long = 50): List<AppNotification> {
        val uid = requireUser().uid
        val blocked = blockedIds()
        return inbox(uid).orderBy("createdAt", Query.Direction.DESCENDING).limit(limit).get().await()
            .documents.mapNotNull { it.toNotification() }.filter { it.actorId !in blocked }
    }

    /** Live inbox updates while the app is open. Remove the returned registration when done. */
    fun listenToNotifications(onChange: (List<AppNotification>) -> Unit): ListenerRegistration? {
        val uid = auth.currentUser?.uid ?: return null
        return inbox(uid).orderBy("createdAt", Query.Direction.DESCENDING).limit(50)
            .addSnapshotListener { snap, _ ->
                snap?.let { s ->
                    val blocked = cachedBlocked()
                    onChange(s.documents.mapNotNull { it.toNotification() }.filter { it.actorId !in blocked })
                }
            }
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
            capacity = getLong("capacity")?.toInt()?.takeIf { it > 0 },
            requiresApproval = getBoolean("requires_approval") ?: false,
            exactLocation = getBoolean("requires_approval") != true,
            removedMe = auth.currentUser?.uid?.let { it in bannedOf(this) } ?: false,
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
