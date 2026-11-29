package com.nearmeet.network

import com.nearmeet.models.*
import retrofit2.Response
import retrofit2.http.*

interface ApiService {
    @POST("auth/login")
    suspend fun login(@Body request: AuthRequest): Response<AuthResponse>

    @POST("auth/signup")
    suspend fun signup(@Body request: AuthRequest): Response<AuthResponse>

    @GET("events/nearby")
    suspend fun getNearbyEvents(
        @Query("latitude") lat: Double,
        @Query("longitude") lng: Double,
        @Query("distance") distance: Int = 5000
    ): Response<List<Event>>

    @GET("events/feed")
    suspend fun getPersonalizedFeed(
        @Header("Authorization") token: String,
        @Query("latitude") lat: Double,
        @Query("longitude") lng: Double,
        @Query("distance") distance: Int = 10000
    ): Response<List<Event>>

    @POST("events")
    suspend fun createEvent(
        @Header("Authorization") token: String,
        @Body request: EventCreateRequest
    ): Response<okhttp3.ResponseBody>

    @POST("ai/generate-description")
    suspend fun generateAiDescription(
        @Header("Authorization") token: String,
        @Body request: AiDescriptionRequest
    ): Response<AiDescriptionResponse>

    @GET("comments/{eventId}")
    suspend fun getComments(
        @Path("eventId") eventId: String
    ): Response<List<Comment>>

    @POST("comments/{eventId}")
    suspend fun addComment(
        @Header("Authorization") token: String,
        @Path("eventId") eventId: String,
        @Body request: CommentCreateRequest
    ): Response<Comment>
}
