package com.nearmeet.models

import com.nearmeet.util.DateUtils
import java.util.Date

data class Event(
    val _id: String,
    val title: String,
    val description: String,
    val location: LocationData,
    /** ISO-8601 UTC start time, e.g. 2026-12-01T18:30:00.000Z. */
    val date_time: String,
    // Nullable because the creator may have been deleted.
    val created_by: UserData?,
    val tags: List<String>? = null,
    /** Cover photo bytes live in `event_images/{id}`; [imageVersion] changes whenever the photo does. */
    val hasImage: Boolean = false,
    val imageVersion: Long = 0,
    val venue_name: String? = null,
    val address: String? = null,
    val attendees_count: Int = 0,
    /** Engagement score 0..100 (+3 per RSVP, +1 per comment). */
    val hype_index: Int = 0,
    /** Distance from the user in metres, filled in by the nearby query. */
    val distance_m: Double? = null,
) {
    val latitude: Double get() = location.coordinates.getOrElse(1) { 0.0 }
    val longitude: Double get() = location.coordinates.getOrElse(0) { 0.0 }

    val startDate: Date? get() = DateUtils.parseIso(date_time)

    /** Started, and not yet past the assumed [DURATION_MS] length. */
    fun isLive(now: Long = System.currentTimeMillis()): Boolean {
        val start = startDate?.time ?: return false
        return now in start..(start + DURATION_MS)
    }

    fun hasEnded(now: Long = System.currentTimeMillis()): Boolean {
        val start = startDate?.time ?: return true
        return now > start + DURATION_MS
    }

    companion object {
        /** Events have no end time yet, so treat each one as lasting 3 hours. */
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
)

data class Comment(
    val _id: String,
    val text: String,
    val user: UserData?,
    val createdAt: String? = null
)

/** An entry in a user's notification inbox (`users/{uid}/notifications`). */
data class AppNotification(
    val id: String,
    /** "rsvp" | "comment" | "updated" | "cancelled" */
    val type: String,
    val eventId: String,
    val eventTitle: String,
    val actorName: String,
    val text: String?,
    val createdAtMillis: Long,
    val read: Boolean,
) {
    val title: String
        get() = when (type) {
            "rsvp" -> "$actorName is going to your meetup"
            "comment" -> "$actorName commented on your meetup"
            "updated" -> "Meetup updated: $eventTitle"
            "cancelled" -> "Meetup cancelled: $eventTitle"
            else -> eventTitle
        }

    val body: String
        get() = when (type) {
            "rsvp" -> eventTitle
            "comment" -> "\"${text.orEmpty()}\" · $eventTitle"
            "updated" -> text ?: "The host changed the details."
            "cancelled" -> "The host cancelled this meetup."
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

    /** Maps stored tags back to the labels shown in the UI (unknown tags are dropped). */
    fun labelsFor(tags: List<String>?): List<String> = all.filter { tagFor(it) in tags.orEmpty() }
}
