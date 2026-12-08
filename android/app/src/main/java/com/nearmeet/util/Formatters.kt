package com.nearmeet.util

import android.util.Patterns
import androidx.credentials.exceptions.GetCredentialException
import com.nearmeet.BuildConfig
import com.nearmeet.network.AiClient
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.google.firebase.firestore.FirebaseFirestoreException
import java.io.IOException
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

    /** "just now", "5m ago", "3h ago", "2d ago". */
    fun relative(millis: Long, now: Long = System.currentTimeMillis()): String {
        val mins = (now - millis).coerceAtLeast(0) / 60_000
        return when {
            mins < 1 -> "just now"
            mins < 60 -> "${mins}m ago"
            mins < 1440 -> "${mins / 60}h ago"
            else -> "${mins / 1440}d ago"
        }
    }

    /** True when [date] falls on the coming (or current) Saturday/Sunday. */
    fun isThisWeekend(date: Date, now: Date = Date()): Boolean {
        val start = Calendar.getInstance().apply {
            time = now
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            val dow = get(Calendar.DAY_OF_WEEK)
            // Move back to Saturday if today is Sunday, otherwise forward to the next Saturday.
            val delta = if (dow == Calendar.SUNDAY) -1 else Calendar.SATURDAY - dow
            add(Calendar.DAY_OF_YEAR, delta)
        }
        val end = (start.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, 2) }
        return date.time >= start.timeInMillis && date.time < end.timeInMillis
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
        meters < 1000 -> "${maxOf(10, (meters / 10).toInt() * 10)} m away"
        else -> String.format(Locale.getDefault(), "%.1f km away", meters / 1000)
    }

    /** Rough walking time at ~80 m per minute. */
    fun walkingMinutes(meters: Double): Int = maxOf(1, Math.round(meters / 80.0).toInt())
}

/** Turns Firebase / network exceptions into messages a user can act on. */
object ErrorUtils {
    fun fromException(e: Throwable): String {
        // A message meant for the user may arrive wrapped (e.g. thrown inside a Firestore transaction).
        generateSequence(e) { it.cause }.firstOrNull { it is UserMessageException }?.let { return it.message.orEmpty() }
        return map(e)
    }

    private fun map(e: Throwable): String = when (e) {
        is FirebaseNetworkException, is IOException ->
            "Can't reach NearMeet right now. Check your internet connection."
        is FirebaseAuthInvalidUserException -> when (e.errorCode) {
            "ERROR_USER_DISABLED" -> "This account has been disabled."
            else -> "No account found with that email."
        }
        is FirebaseAuthWeakPasswordException -> "Password is too weak. Use at least 6 characters."
        is FirebaseAuthInvalidCredentialsException -> when (e.errorCode) {
            "ERROR_INVALID_EMAIL" -> "That email address doesn't look right."
            else -> "Incorrect email or password."
        }
        is FirebaseAuthUserCollisionException -> "An account with this email already exists. Try logging in."
        is FirebaseTooManyRequestsException -> "Too many attempts. Please wait a minute and try again."
        is FirebaseFirestoreException -> when (e.code) {
            FirebaseFirestoreException.Code.PERMISSION_DENIED ->
                "You don't have permission to do that. If this keeps happening, log out and back in."
            FirebaseFirestoreException.Code.UNAVAILABLE ->
                "Can't reach NearMeet right now. Check your internet connection."
            FirebaseFirestoreException.Code.UNAUTHENTICATED -> "Your session has expired. Please log in again."
            FirebaseFirestoreException.Code.NOT_FOUND -> "This event no longer exists."
            else -> "Something went wrong (${e.code.name.lowercase()}). Please try again."
        }
        is NotSignedInException -> "Your session has expired. Please log in again."
        is GoogleSignInHelper.NotConfiguredException ->
            "Google sign-in isn't set up for this build yet. Use email and password for now."
        is GoogleSignInHelper.NoGoogleAccountException ->
            "No Google account on this device. Add one in Settings → Accounts, or use email."
        is GetCredentialException -> when {
            // Google's "developer console is not set up correctly" (code 28444/10): the app's SHA-1
            // isn't registered in Firebase, or google-services.json predates registering it.
            e.message.orEmpty().let { it.contains("28444") || it.contains("not set up correctly", true) || it.contains("DEVELOPER_ERROR") } ->
                if (BuildConfig.DEBUG) "Google sign-in isn't configured for this build: add its SHA-1 in Firebase and re-download google-services.json."
                else "Google sign-in isn't available right now. Use email instead."
            BuildConfig.DEBUG -> "Google sign-in failed: ${e.type} ${e.message}"
            else -> "Google sign-in didn't work. Please try again."
        }
        is AiClient.AiNotConfiguredException -> "AI isn't set up for this app yet (Firebase AI Logic / App Check)."
        is AiClient.AiBusyException -> "The free AI limit is used up for now. Please try again in a few minutes."
        is AiClient.AiUnreachableException -> "Can't reach the AI right now. Check your internet connection."
        is AiClient.AiException -> e.message ?: "The AI request failed. Please try again."
        else -> "Something unexpected happened. Please try again."
    }
}

class NotSignedInException : IllegalStateException("Not signed in")

/** A failure whose message is written for users and is shown as-is (e.g. "This meetup is full."). */
class UserMessageException(message: String) : IllegalStateException(message)

object ValidationUtils {
    fun isValidEmail(email: String) = Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches()
}
