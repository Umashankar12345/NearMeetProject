package com.nearmeet.network

import com.google.firebase.auth.FirebaseAuth
import com.nearmeet.BuildConfig
import com.nearmeet.models.Event
import com.nearmeet.util.DateUtils
import com.nearmeet.util.NotSignedInException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Talks to the NearMeet AI server (`backend/`), which calls Claude. Every request carries the
 * user's Firebase ID token; the server rejects anyone who isn't signed in.
 */
object AiClient {

    /** The server has no Claude API key yet. */
    class AiNotConfiguredException : Exception("AI is not configured on the server")
    /** The AI server couldn't be reached (not running, wrong address, no network). */
    class AiUnreachableException(cause: Throwable) : Exception("AI server unreachable", cause)
    /** Any other failure, with a message the server wrote for users. */
    class AiException(message: String) : Exception(message)

    data class Draft(val description: String, val categories: List<String>)
    data class Answer(val reply: String, val eventIds: List<String>)

    suspend fun describe(title: String, whenText: String?, place: String?, categories: List<String>, notes: String?): Draft {
        val body = JSONObject()
            .put("title", title)
            .put("categories", JSONArray(categories))
        whenText?.let { body.put("when", it) }
        place?.let { body.put("place", it) }
        notes?.takeIf { it.isNotBlank() }?.let { body.put("notes", it) }

        val json = post("ai/describe", body)
        val cats = json.optJSONArray("categories") ?: JSONArray()
        return Draft(
            description = json.getString("description"),
            categories = List(cats.length()) { cats.getString(it) },
        )
    }

    /** Asks the assistant to pick from [events] (the user's nearby feed). */
    suspend fun ask(message: String, events: List<Event>): Answer {
        val list = JSONArray()
        events.take(60).forEach { e ->
            list.put(
                JSONObject()
                    .put("id", e._id)
                    .put("title", e.title)
                    .put("description", e.description.take(300))
                    .put("when", e.startDate?.let { DateUtils.friendly(it) } ?: "")
                    .put("venue", e.venue_name ?: e.address ?: "")
                    .put("tags", JSONArray(e.tags.orEmpty()))
                    .put("going", e.attendees_count)
                    .apply { e.distance_m?.let { put("distance_m", it) } }
            )
        }
        val body = JSONObject()
            .put("message", message)
            .put("now", nowForPrompt())
            .put("events", list)

        val json = post("ai/assistant", body)
        val ids = json.optJSONArray("eventIds") ?: JSONArray()
        return Answer(json.getString("reply"), List(ids.length()) { ids.getString(it) })
    }

    /** e.g. "Sunday 30 November 2026, 7:15 PM (GMT+05:30)": lets the model read "tonight" correctly. */
    private fun nowForPrompt(): String =
        SimpleDateFormat("EEEE d MMMM yyyy, h:mm a '(GMT'XXX')'", Locale.US).format(Date())

    private suspend fun post(path: String, body: JSONObject): JSONObject = withContext(Dispatchers.IO) {
        val user = FirebaseAuth.getInstance().currentUser ?: throw NotSignedInException()
        val token = user.getIdToken(false).await().token ?: throw NotSignedInException()

        val connection = try {
            (URL(BuildConfig.API_BASE_URL + path).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 10_000
                readTimeout = 90_000 // model calls can take a while
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("Authorization", "Bearer $token")
                outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            }
        } catch (e: IOException) {
            throw AiUnreachableException(e)
        }

        try {
            val code = try { connection.responseCode } catch (e: IOException) { throw AiUnreachableException(e) }
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            val json = runCatching { JSONObject(text) }.getOrNull() ?: JSONObject()
            when {
                code in 200..299 -> json
                code == 401 -> throw NotSignedInException()
                json.optString("code") == "ai_not_configured" -> throw AiNotConfiguredException()
                else -> throw AiException(json.optString("message").ifBlank { "The AI request failed (HTTP $code)." })
            }
        } finally {
            connection.disconnect()
        }
    }
}
