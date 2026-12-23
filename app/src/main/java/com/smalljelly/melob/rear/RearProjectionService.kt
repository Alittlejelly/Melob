package com.smalljelly.melob.rear

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.smalljelly.melob.MainActivity
import com.smalljelly.melob.R

/**
 * 背屏投送期间的前台服务。
 *
 * 正面熄屏后系统会冻结或回收后台进程；前台服务保证本应用进程与背屏 Activity
 * 存活，RearScreenProjection 的熄屏唤醒守护才能持续生效。通知里提供「收回背屏」。
 */
class RearProjectionService : Service() {

    override fun onCreate() {
        super.onCreate()
        createChannel()
        startForeground(NOTIFICATION_ID, buildNotification())
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            RearScreenProjection.exitRear()
            stopSelf()
            return START_NOT_STICKY
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    private fun createChannel() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.rear_screen_notification_channel),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = getString(R.string.rear_screen_notification_text)
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, RearProjectionService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_melox)
            .setContentTitle(getString(R.string.settings_rear_screen_title))
            .setContentText(getString(R.string.rear_screen_notification_text))
            .setContentIntent(openIntent)
            .addAction(
                0,
                getString(R.string.rear_screen_stop_title),
                stopIntent,
            )
            .setOngoing(true)
            .setShowWhen(false)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "rear_projection"
        private const val NOTIFICATION_ID = 10002
        private const val ACTION_STOP = "com.smalljelly.melob.rear.ACTION_STOP"
    }
}
