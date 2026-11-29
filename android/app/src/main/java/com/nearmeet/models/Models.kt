package com.nearmeet.models

data class AuthRequest(
    val email: String,
    val password: String,
    val name: String? = null
)

data class AuthResponse(
    val _id: String,
    val name: String,
    val email: String,
    val token: String
)

data class Event(
    val _id: String,
    val title: String,
    val description: String,
    val location: LocationData,
    val date_time: String,
    // Nullable because the creator may have been deleted (populate returns null).
    val created_by: UserData?,
    val tags: List<String>? = null,
    val trending_badge: String? = "None",
    val imageUrl: String? = null,
    val venue_name: String? = null,
    val address: String? = null,
    val attendees_count: Int? = 0,
    val hype_index: Int? = 85,
    val price: String? = "Free"
)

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
    val date_time: String,
    val tags: List<String>? = null,
    val venue_name: String? = null,
    val address: String? = null,
    val price: String? = "Free RSVP"
)

data class Comment(
    val _id: String,
    val text: String,
    val user: UserData?,
    val createdAt: String? = null
)

data class CommentCreateRequest(
    val text: String
)

data class AiDescriptionRequest(
    val title: String,
    val context: String? = null
)

data class AiDescriptionResponse(
    val description: String
)
