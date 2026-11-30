package com.nearmeet.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.nearmeet.MainActivity
import com.nearmeet.R
import com.nearmeet.models.AppNotification
import com.nearmeet.models.Event
import com.nearmeet.util.DateUtils

/** Shows NearMeet's Android notifications. Tapping one opens the meetup. */
object NotificationHelper {
    const val EXTRA_EVENT_ID = "com.nearmeet.EXTRA_EVENT_ID"

    private const val CHANNEL_ACTIVITY = "meetup_activity"
    private const val CHANNEL_REMINDERS = "meetup_reminders"
    private const val ACCENT = 0xFF4F46E5.toInt() // ElectricIndigo

    fun createChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannels(
            listOf(
                NotificationChannel(CHANNEL_ACTIVITY, "Activity on your meetups", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "RSVPs, comments, and changes or cancellations of meetups you're going to"
                },
                NotificationChannel(CHANNEL_REMINDERS, "Meetup reminders", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "A heads-up shortly before a meetup you're going to starts"
                },
            )
        )
    }

    fun canNotify(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return false
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    fun show(context: Context, n: AppNotification) {
        post(context, n.id.hashCode(), CHANNEL_ACTIVITY, n.title, n.body, n.eventId, n.createdAtMillis)
    }

    fun showReminder(context: Context, event: Event) {
        val start = event.startDate ?: return
        post(
            context,
            id = ("reminder:" + event._id).hashCode(),
            channel = CHANNEL_REMINDERS,
            title = "Starting soon: ${event.title}",
            body = listOfNotNull("${DateUtils.time(start)}", event.venue_name).joinToString(" · "),
            eventId = event._id,
            whenMillis = start.time,
        )
    }

    fun cancelAll(context: Context) = NotificationManagerCompat.from(context).cancelAll()

    private fun post(context: Context, id: Int, channel: String, title: String, body: String, eventId: String, whenMillis: Long) {
        if (!canNotify(context)) return
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_EVENT_ID, eventId)
        }
        val tap = PendingIntent.getActivity(
            context, id, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_stat_notification)
            .setColor(ACCENT)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setWhen(whenMillis)
            .setShowWhen(true)
            .setAutoCancel(true)
            .setContentIntent(tap)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(id, notification)
        } catch (_: SecurityException) {
            // Permission revoked between the check and the post: nothing to do.
        }
    }
}
