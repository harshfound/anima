package com.anima.app.core.download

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
import com.anima.app.MainActivity
import com.anima.app.R

internal data class ActiveTransferSnapshot(
    val episodeNumber: Int,
    val progressFraction: Float,
)

/**
 * Manages the download notification channel and renders progress/completion notifications
 * from an in-memory active transfer map without polling SQLite on every progress tick.
 */
internal class DownloadNotificationHelper(
    private val appContext: Context,
) {
    fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            if (nm.getNotificationChannel(AnimaDownloadService.CHANNEL_ID) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(
                        AnimaDownloadService.CHANNEL_ID,
                        appContext.getString(R.string.download_channel_name),
                        NotificationManager.IMPORTANCE_LOW,
                    ).apply {
                        description = appContext.getString(R.string.download_channel_description)
                    },
                )
            }
        }
    }

    fun updateNotification(
        activeTransfers: Collection<ActiveTransferSnapshot>,
        activeOverrideText: String? = null,
        completedTitle: String? = null,
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        val nm = NotificationManagerCompat.from(appContext)
        if (activeTransfers.isEmpty()) {
            if (completedTitle != null) {
                val doneNotif = NotificationCompat.Builder(appContext, AnimaDownloadService.CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_check)
                    .setContentTitle("Download complete")
                    .setContentText(completedTitle)
                    .setContentIntent(buildMainPendingIntent())
                    .setAutoCancel(true)
                    .build()
                runCatching { nm.notify(PARALLEL_NOTIFICATION_ID, doneNotif) }
            } else {
                runCatching { nm.cancel(PARALLEL_NOTIFICATION_ID) }
            }
            return
        }

        val avgPct = activeTransfers.map { (it.progressFraction * 100f).toInt().coerceIn(0, 100) }.average().toInt()
        val title = if (activeTransfers.size == 1) {
            "Downloading Episode ${activeTransfers.first().episodeNumber}"
        } else {
            "Downloading ${activeTransfers.size} episodes"
        }
        val notif = NotificationCompat.Builder(appContext, AnimaDownloadService.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_download)
            .setContentTitle(title)
            .setContentText(activeOverrideText ?: "$avgPct% complete")
            .setContentIntent(buildMainPendingIntent())
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setProgress(100, avgPct, avgPct == 0)
            .build()
        runCatching { nm.notify(PARALLEL_NOTIFICATION_ID, notif) }
    }

    fun cancelAllNotifications() {
        runCatching { NotificationManagerCompat.from(appContext).cancel(PARALLEL_NOTIFICATION_ID) }
    }

    private fun buildMainPendingIntent(): PendingIntent = PendingIntent.getActivity(
        appContext,
        0,
        Intent(appContext, MainActivity::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    companion object {
        private const val PARALLEL_NOTIFICATION_ID = 4103
    }
}
