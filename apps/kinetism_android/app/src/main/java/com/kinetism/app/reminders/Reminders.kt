package com.kinetism.app.reminders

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
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.kinetism.app.MainActivity
import com.kinetism.app.R
import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.concurrent.TimeUnit

object Notifications {
    const val CHANNEL_REMINDERS = "kinetism_reminders"
    const val CHANNEL_UPDATES = "kinetism_updates"

    fun createChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_REMINDERS, "Exercise reminders", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Your daily reminder to do the exercises in your plan"
            },
        )
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_UPDATES, "Plan and physiotherapist updates", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Plan decisions and reminders sent by your physiotherapist"
            },
        )
    }

    fun canPost(context: Context): Boolean = Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun openAppIntent(
        context: Context,
        deepLink: String?,
    ): PendingIntent {
        val intent =
            Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .putExtra(MainActivity.EXTRA_DEEP_LINK, deepLink)
        return PendingIntent.getActivity(context, deepLink.hashCode(), intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    fun show(
        context: Context,
        id: Int,
        channel: String,
        title: String,
        body: String,
        deepLink: String?,
    ) {
        if (!canPost(context)) return
        val notification =
            NotificationCompat
                .Builder(context, channel)
                .setSmallIcon(R.drawable.ic_stat_kinetism)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setAutoCancel(true)
                .setContentIntent(openAppIntent(context, deepLink))
                .build()
        try {
            NotificationManagerCompat.from(context).notify(id, notification)
        } catch (revoked: SecurityException) {
            // The permission was withdrawn between the check and the post: skip this one.
        }
    }
}

/**
 * The daily exercise reminder, scheduled on the phone (works offline and without push).
 * Each run posts the reminder and schedules the next day's.
 */
object ReminderScheduler {
    private const val WORK = "kinetism-daily-reminder"

    /** Delay until the next [time] (today if still ahead, otherwise tomorrow). */
    fun delayUntilNext(
        time: LocalTime,
        now: LocalDateTime,
    ): Duration {
        var next = now.toLocalDate().atTime(time)
        if (!next.isAfter(now)) next = next.plusDays(1)
        return Duration.between(now, next)
    }

    fun schedule(
        context: Context,
        hour: Int,
        minute: Int,
    ) {
        val delay = delayUntilNext(LocalTime.of(hour, minute), LocalDateTime.now(ZoneId.systemDefault()))
        val request =
            OneTimeWorkRequestBuilder<ReminderWorker>()
                .setInitialDelay(delay.toMillis(), TimeUnit.MILLISECONDS)
                .addTag(WORK)
                .build()
        WorkManager.getInstance(context).enqueueUniqueWork(WORK, ExistingWorkPolicy.REPLACE, request)
    }

    fun cancel(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(WORK)
    }
}

class ReminderWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val settings = com.kinetism.app.settings.SettingsStore(applicationContext).current()
        if (!settings.reminderEnabled) return Result.success()
        Notifications.show(
            applicationContext,
            id = 1001,
            channel = Notifications.CHANNEL_REMINDERS,
            title = "Time for today's arm exercises",
            body = "Put on the sensors with your caregiver and play the exercises in your plan.",
            deepLink = "plans",
        )
        ReminderScheduler.schedule(applicationContext, settings.reminderHour, settings.reminderMinute)
        return Result.success()
    }
}
