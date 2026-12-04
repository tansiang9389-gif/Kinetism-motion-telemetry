package com.kinetism.sensor

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

/**
 * Foreground service while a real sensor is connected, so a quick switch to another app
 * (a message from the physiotherapist) does not drop the Bluetooth or Wi-Fi link.
 * It holds no data; the [SensorHub] does the work.
 */
class SensorService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int {
        val notification = buildNotification()
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (_: Exception) {
            // Not allowed now (e.g. started from the background): the link still works in the foreground.
            stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun buildNotification(): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            manager.createNotificationChannel(NotificationChannel(CHANNEL_ID, "Sensor connection", NotificationManager.IMPORTANCE_LOW))
        }
        val launch = packageManager.getLaunchIntentForPackage(packageName)?.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val content = launch?.let { PendingIntent.getActivity(this, 0, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT) }
        return NotificationCompat
            .Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_sensor)
            .setContentTitle("Kinetism sensor connected")
            .setContentText("Tap to return to your session.")
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(content)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "kinetism_sensor"
        private const val NOTIFICATION_ID = 4210

        fun start(context: Context) {
            quietly { ContextCompat.startForegroundService(context, Intent(context, SensorService::class.java)) }
        }

        fun stop(context: Context) {
            quietly { context.stopService(Intent(context, SensorService::class.java)) }
        }
    }
}
