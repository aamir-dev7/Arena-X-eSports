package com.example.notification

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.MainActivity
import com.example.R

/**
 * System Push Notification Manager for Arena X.
 * Handles notification channels, heads-up sound & vibration banners,
 * and high-priority instant notifications to the user's status bar.
 */
object ArenaNotificationManager {

    const val CHANNEL_MATCH_ALERTS = "arena_match_alerts"
    const val CHANNEL_FINANCE_ALERTS = "arena_finance_alerts"
    const val CHANNEL_BROADCASTS = "arena_broadcasts"
    const val CHANNEL_BG_SYNC = "arena_bg_sync"

    fun initNotificationChannels(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

            val matchChannel = NotificationChannel(
                CHANNEL_MATCH_ALERTS,
                "Match & Room Alerts",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Urgent alerts for room credentials, match start countdowns, and room cancellations."
                enableLights(true)
                lightColor = Color.RED
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 300, 150, 300)
            }

            val financeChannel = NotificationChannel(
                CHANNEL_FINANCE_ALERTS,
                "Wallet & Payout Alerts",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Confirmations for deposits, withdrawals, and prize payouts."
                enableLights(true)
                lightColor = Color.GREEN
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 200, 100, 200)
            }

            val broadcastChannel = NotificationChannel(
                CHANNEL_BROADCASTS,
                "Arena Announcements & Events",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "General tournaments announcements, updates, and community events."
            }

            val bgSyncChannel = NotificationChannel(
                CHANNEL_BG_SYNC,
                "Arena X Background Service",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Keeps real-time alert listeners active when the app is in the background."
            }

            notificationManager.createNotificationChannels(
                listOf(matchChannel, financeChannel, broadcastChannel, bgSyncChannel)
            )
        }
    }

    fun sendSystemNotification(
        context: Context,
        title: String,
        body: String,
        channelId: String = CHANNEL_MATCH_ALERTS,
        notificationId: Int = (System.currentTimeMillis() % 100000).toInt()
    ) {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val appIconBitmap = try {
            android.graphics.BitmapFactory.decodeResource(context.resources, R.mipmap.ic_launcher)
        } catch (_: Exception) {
            null
        }

        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.mipmap.ic_launcher)
            .apply {
                if (appIconBitmap != null) {
                    setLargeIcon(appIconBitmap)
                }
            }
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setAutoCancel(true)
            .setColor(0xFFFF253A.toInt())
            .setContentIntent(pendingIntent)
            .setVibrate(longArrayOf(0, 250, 150, 250))
            .build()

        try {
            NotificationManagerCompat.from(context).notify(notificationId, notification)
        } catch (_: SecurityException) {
            // Handled if POST_NOTIFICATIONS is not yet granted
        }
    }
}
