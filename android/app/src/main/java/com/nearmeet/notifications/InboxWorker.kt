package com.nearmeet.notifications

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestoreException
import com.nearmeet.firebase.FirebaseRepository
import kotlinx.coroutines.CancellationException
import java.util.concurrent.TimeUnit

/**
 * The free alternative to push notifications: roughly every 15 minutes (Android decides the
 * exact timing to save battery) this checks the user's Firestore inbox for new notices and shows
 * them, and reminds about meetups they're going to that start within the hour.
 */
class InboxWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return Result.success()
        val prefs = applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()

        return try {
            // 1. New inbox notices since the last one shown. On the very first run, skip the backlog
            //    except the last 15 minutes so a fresh install doesn't fire a burst of old alerts.
            val lastKey = "last_shown_$uid"
            val lastShown = prefs.getLong(lastKey, now - TimeUnit.MINUTES.toMillis(15))
            val fresh = FirebaseRepository.getNotifications(limit = 30)
                .filter { !it.read && it.createdAtMillis > lastShown }
                .sortedBy { it.createdAtMillis }
            fresh.forEach { NotificationHelper.show(applicationContext, it) }
            if (fresh.isNotEmpty()) prefs.edit().putLong(lastKey, fresh.maxOf { it.createdAtMillis }).apply()

            // 2. "Starting soon" reminders for meetups you're going to or hosting (once each).
            val soon = (FirebaseRepository.getGoingEvents(null) + FirebaseRepository.getHostedEvents(null))
                .distinctBy { it._id }
                .filter { e ->
                    val start = e.startDate?.time ?: return@filter false
                    start - now in 0..TimeUnit.MINUTES.toMillis(REMIND_BEFORE_MIN)
                }
            soon.forEach { e ->
                // Keyed on the start time too, so a rescheduled meetup gets a fresh reminder.
                val key = "reminded_${e._id}_${e.date_time}"
                if (!prefs.getBoolean(key, false)) {
                    NotificationHelper.showReminder(applicationContext, e)
                    prefs.edit().putBoolean(key, true).apply()
                }
            }
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: FirebaseFirestoreException) {
            // Permission errors won't fix themselves on retry; network trouble might.
            if (e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) Result.success() else Result.retry()
        } catch (e: Exception) {
            Result.retry()
        }
    }

    companion object {
        private const val WORK_NAME = "nearmeet-inbox-check"
        private const val PREFS = "nearmeet_notifications"
        private const val REMIND_BEFORE_MIN = 60L

        /** Safe to call on every app start: keeps the existing schedule if there is one. */
        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<InboxWorker>(15, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }

        /** On sign-out: stop checking and forget what was shown. */
        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
            NotificationHelper.cancelAll(context)
        }
    }
}
