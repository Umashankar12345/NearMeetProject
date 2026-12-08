package com.nearmeet.models

import com.nearmeet.util.DateUtils
import java.util.Date

data class Event(
    val _id: String,
    val title: String,
    val description: String,
    val location: LocationData,
    val date_time: String,
    val created_by: UserData?,
    val tags: List<String>? = null,
    val hasImage: Boolean = false,
    val imageVersion: Long = 0,
    val venue_name: String? = null,
    val address: String? = null,
    val attendees_count: Int = 0,
    val hype_index: Int = 0,
    val distance_m: Double? = null,
    val capacity: Int? = null,
    /** "Ask to join": people request, the host approves. The exact spot is shared only after approval. */
    val requiresApproval: Boolean = false,
    /**
     * Whether [location], [venue_name] and [address] are the exact spot. False on approval-only
     * meetups for people who aren't the host or an approved guest: they see a nearby point (~1 km).
     */
    val exactLocation: Boolean = true,
    /** The host removed the current user from this meetup: they can't RSVP or ask again. */
    val removedMe: Boolean = false,
) {
    val isFull: Boolean get() = capacity != null && attendees_count >= capacity
    val spotsLeft: Int? get() = capacity?.let { (it - attendees_count).coerceAtLeast(0) }

    /** "5 going", "8/10 going" or "Full · 10/10" for cards, lists and the map. */
    val goingText: String
        get() = when {
            capacity == null -> "$attendees_count going"
            isFull -> "Full · $attendees_count/$capacity"
            else -> "$attendees_count/$capacity going"
        }

    val latitude: Double get() = location.coordinates.getOrElse(1) { 0.0 }
    val longitude: Double get() = location.coordinates.getOrElse(0) { 0.0 }

    val startDate: Date? get() = DateUtils.parseIso(date_time)


    fun isLive(now: Long = System.currentTimeMillis()): Boolean {
        val start = startDate?.time ?: return false
        return now in start..(start + DURATION_MS)
    }

    fun hasEnded(now: Long = System.currentTimeMillis()): Boolean {
        val start = startDate?.time ?: return true
        return now > start + DURATION_MS
    }

    companion object {
        const val DURATION_MS = 3 * 60 * 60 * 1000L
    }
}

data class LocationData(
    val type: String,
    val coordinates: List<Double> // [longitude, latitude]
)

data class UserData(
    val _id: String,
    val name: String,
    val email: String
)

data class EventCreateRequest(
    val title: String,
    val description: String,
    val latitude: Double,
    val longitude: Double,
    val startMillis: Long,
    val tags: List<String> = emptyList(),
    val venue_name: String? = null,
    val address: String? = null,
    /** Max guests; null = no limit. */
    val capacity: Int? = null,
    val requiresApproval: Boolean = false,
)

/** Someone asking to join an approval-only meetup (`events/{id}/requests/{uid}`). */
data class JoinRequest(
    val userId: String,
    val name: String,
    val requestedAtMillis: Long,
)

/** Someone the current user blocked (`users/{me}/blocked/{userId}`). */
data class BlockedUser(val userId: String, val name: String)

/** Why something is reported. [code] is what's stored (and checked by firestore.rules). */
enum class ReportReason(val code: String, val label: String) {
    SPAM("spam", "Spam or scam"),
    HARASSMENT("harassment", "Harassment, bullying or hate"),
    SEXUAL("sexual", "Sexual or violent content"),
    DANGEROUS("dangerous", "Dangerous or illegal activity"),
    FAKE("fake", "Fake or misleading meetup"),
    OTHER("other", "Something else"),
}

data class Comment(
    val _id: String,
    val text: String,
    val user: UserData?,
    val createdAt: String? = null,
    val edited: Boolean = false,
    val pending: Boolean = false,
)

/** An entry in a user's notification inbox (`users/{uid}/notifications`). */
data class AppNotification(
    val id: String,
    /** "rsvp" | "comment" | "updated" | "cancelled" | "request" | "approved" | "declined" | "removed" */
    val type: String,
    val eventId: String,
    val eventTitle: String,
    val actorName: String,
    val text: String?,
    val createdAtMillis: Long,
    val read: Boolean,
    /** Who caused it (used to hide notices from people you've blocked). */
    val actorId: String = "",
) {
    val title: String
        get() = when (type) {
            "rsvp" -> "$actorName is going to your meetup"
            "comment" -> "$actorName commented on your meetup"
            "updated" -> "Meetup updated: $eventTitle"
            "cancelled" -> "Meetup cancelled: $eventTitle"
            "request" -> "$actorName asked to join your meetup"
            "approved" -> "You're in: $eventTitle"
            "declined" -> "Request not accepted: $eventTitle"
            "removed" -> "Removed from: $eventTitle"
            else -> eventTitle
        }

    val body: String
        get() = when (type) {
            "rsvp" -> eventTitle
            "comment" -> "\"${text.orEmpty()}\" · $eventTitle"
            "updated" -> text ?: "The host changed the details."
            "cancelled" -> "The host cancelled this meetup."
            "request" -> "$eventTitle · Tap to approve or decline."
            "approved" -> "$actorName approved your request. The exact spot is now visible."
            "declined" -> "The host couldn't fit you in this time."
            "removed" -> "The host removed you from the guest list."
            else -> text.orEmpty()
        }
}

/** Shared category list: Create offers them as choices and Discover filters by them. */
object Categories {
    val all = listOf(
        "Drinks & Social",
        "Coffee & Work",
        "Active & Sports",
        "Foodies",
        "Live Music",
        "Art & Design",
    )

    fun tagFor(label: String) = label.trim().lowercase()


    fun labelsFor(tags: List<String>?): List<String> = all.filter { tagFor(it) in tags.orEmpty() }
}
