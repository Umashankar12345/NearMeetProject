package com.nearmeet.util

import com.google.gson.JsonParser
import retrofit2.Response
import java.io.IOException
import java.net.SocketTimeoutException
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

object DateUtils {
    private val isoPatterns = listOf(
        "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
        "yyyy-MM-dd'T'HH:mm:ssXXX",
        "yyyy-MM-dd'T'HH:mmXXX",
        "yyyy-MM-dd'T'HH:mm:ss",
    )

    fun parseIso(value: String): Date? {
        for (pattern in isoPatterns) {
            try {
                val format = SimpleDateFormat(pattern, Locale.US)
                format.timeZone = TimeZone.getTimeZone("UTC")
                format.isLenient = false
                return format.parse(value) ?: continue
            } catch (_: Exception) {
            }
        }
        return null
    }

    fun toIsoUtc(millis: Long): String {
        val format = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
        format.timeZone = TimeZone.getTimeZone("UTC")
        return format.format(Date(millis))
    }

    fun monthShort(date: Date): String =
        SimpleDateFormat("MMM", Locale.getDefault()).format(date).uppercase(Locale.getDefault())

    fun dayOfMonth(date: Date): String = SimpleDateFormat("d", Locale.getDefault()).format(date)

    fun time(date: Date): String = SimpleDateFormat("h:mm a", Locale.getDefault()).format(date)

    fun fullDate(date: Date): String = SimpleDateFormat("EEE, d MMM yyyy", Locale.getDefault()).format(date)

    /** "Today · 6:30 PM", "Tomorrow · 9:00 AM" or "Sat, 14 Dec · 7:00 PM". */
    fun friendly(date: Date): String {
        val now = Calendar.getInstance()
        val target = Calendar.getInstance().apply { time = date }
        val sameYear = now.get(Calendar.YEAR) == target.get(Calendar.YEAR)
        val dayDiff = if (sameYear) target.get(Calendar.DAY_OF_YEAR) - now.get(Calendar.DAY_OF_YEAR) else Int.MIN_VALUE
        val day = when (dayDiff) {
            0 -> "Today"
            1 -> "Tomorrow"
            -1 -> "Yesterday"
            else -> SimpleDateFormat(if (sameYear) "EEE, d MMM" else "EEE, d MMM yyyy", Locale.getDefault()).format(date)
        }
        return "$day · ${time(date)}"
    }
}

object DistanceUtils {
    fun meters(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
        val r = 6_371_000.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLng = Math.toRadians(lng2 - lng1)
        val a = Math.sin(dLat / 2) * Math.sin(dLat / 2) +
            Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2)) *
            Math.sin(dLng / 2) * Math.sin(dLng / 2)
        return r * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a))
    }

    fun format(meters: Double): String = when {
        meters < 1000 -> "${(meters / 10).toInt() * 10} m away"
        else -> String.format(Locale.getDefault(), "%.1f km away", meters / 1000)
    }
}

object ErrorUtils {
    /** Reads the backend's `{ "message": "..." }` body, falling back to a readable default. */
    fun fromResponse(response: Response<*>, fallback: String, overrides: Map<Int, String> = emptyMap()): String {
        overrides[response.code()]?.let { return it }
        val serverMessage: String? = try {
            response.errorBody()?.string()?.let { body ->
                @Suppress("DEPRECATION")
                JsonParser().parse(body).asJsonObject.get("message")?.asString
            }
        } catch (_: Exception) {
            null
        }
        return when {
            !serverMessage.isNullOrBlank() && response.code() < 500 -> serverMessage
            response.code() == 401 -> "Your session has expired. Please log in again."
            response.code() >= 500 -> "Something went wrong on our side. Please try again shortly."
            else -> fallback
        }
    }

    fun fromException(e: Throwable): String = when (e) {
        is SocketTimeoutException -> "The connection timed out. Check your internet and try again."
        is IOException -> "Can't reach NearMeet right now. Check your internet connection."
        else -> "Something unexpected happened. Please try again."
    }
}
