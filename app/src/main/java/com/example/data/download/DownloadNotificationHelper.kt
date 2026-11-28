package com.example.data.download

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import java.util.UUID

object DownloadNotificationHelper {

    const val CHANNEL_ID = "archive_download_channel"
    private const val CHANNEL_NAME = "Archive Downloads Progress"
    private const val CHANNEL_DESCRIPTION = "Shows ongoing progress of active Archive.org background downloads"

    const val STATUS_CHANNEL_ID = "archive_download_status_channel"
    private const val STATUS_CHANNEL_NAME = "Archive Download Status"
    private const val STATUS_CHANNEL_DESCRIPTION = "Notifies when background downloads finish or encounter an error"

    const val NOTIFICATION_ID = 1001

    fun statusNotificationId(workId: UUID): Int {
        return 3000 + (workId.hashCode() and 0x0FFF)
    }

    fun createNotificationChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val notificationManager = context.getSystemService(NotificationManager::class.java) ?: return

            val progressChannel = NotificationChannel(
                CHANNEL_ID,
                CHANNEL_NAME,
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = CHANNEL_DESCRIPTION
                setShowBadge(false)
            }
            notificationManager.createNotificationChannel(progressChannel)

            val statusChannel = NotificationChannel(
                STATUS_CHANNEL_ID,
                STATUS_CHANNEL_NAME,
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = STATUS_CHANNEL_DESCRIPTION
                setShowBadge(true)
            }
            notificationManager.createNotificationChannel(statusChannel)
        }
    }

    fun buildProgressNotification(
        context: Context,
        title: String,
        content: String,
        progress: Int,
        maxProgress: Int = 100,
        indeterminate: Boolean = false,
        cancelIntent: PendingIntent? = null
    ): NotificationCompat.Builder {
        val contentPendingIntent = createOpenAppPendingIntent(context)

        return NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setContentText(content)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(contentPendingIntent)
            .setProgress(maxProgress, progress, indeterminate)
            .apply {
                if (cancelIntent != null) {
                    addAction(android.R.drawable.ic_menu_close_clear_cancel, "Cancel", cancelIntent)
                }
            }
    }

    fun buildCompletedNotification(
        context: Context,
        title: String,
        message: String
    ): NotificationCompat.Builder {
        val contentPendingIntent = createOpenAppPendingIntent(context)

        return NotificationCompat.Builder(context, STATUS_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setOngoing(false)
            .setAutoCancel(true)
            .setContentIntent(contentPendingIntent)
    }

    fun buildErrorNotification(
        context: Context,
        title: String,
        errorMessage: String
    ): NotificationCompat.Builder {
        val contentPendingIntent = createOpenAppPendingIntent(context)

        return NotificationCompat.Builder(context, STATUS_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_notify_error)
            .setContentTitle(title)
            .setContentText(errorMessage)
            .setStyle(NotificationCompat.BigTextStyle().bigText(errorMessage))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setOngoing(false)
            .setAutoCancel(true)
            .setContentIntent(contentPendingIntent)
    }

    fun showCompletedNotification(
        context: Context,
        workId: UUID,
        title: String,
        message: String
    ) {
        createNotificationChannel(context)
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        manager.notify(
            statusNotificationId(workId),
            buildCompletedNotification(context, title, message).build()
        )
    }

    fun showErrorNotification(
        context: Context,
        workId: UUID,
        title: String,
        errorMessage: String
    ) {
        createNotificationChannel(context)
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        manager.notify(
            statusNotificationId(workId),
            buildErrorNotification(context, title, errorMessage).build()
        )
    }

    private fun createOpenAppPendingIntent(context: Context): PendingIntent {
        val launchIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            context,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
