package com.anima.app.core.download

import android.app.Notification
import android.app.PendingIntent
import android.content.Intent
import androidx.annotation.OptIn
import androidx.core.app.NotificationCompat
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadManager
import androidx.media3.exoplayer.offline.DownloadService
import androidx.media3.exoplayer.scheduler.Scheduler
import com.anima.app.MainActivity
import com.anima.app.R
import org.koin.android.ext.android.inject

@OptIn(UnstableApi::class)
class AnimaDownloadService : DownloadService(
    FOREGROUND_NOTIFICATION_ID,
    DEFAULT_FOREGROUND_NOTIFICATION_UPDATE_INTERVAL,
    CHANNEL_ID,
    R.string.download_channel_name,
    R.string.download_channel_description,
) {
    private val downloadStore: AnimaDownloadStore by inject()

    override fun getDownloadManager(): DownloadManager = downloadStore.downloadManager

    override fun getScheduler(): Scheduler? = null

    override fun getForegroundNotification(
        downloads: MutableList<Download>,
        notMetRequirements: Int,
    ): Notification {
        val activeCount = downloads.count {
            it.state == Download.STATE_DOWNLOADING || it.state == Download.STATE_QUEUED
        }
        val anyDownloading = downloads.any { it.state == Download.STATE_DOWNLOADING }
        val avgPercent = downloads
            .filter { it.state == Download.STATE_DOWNLOADING || it.state == Download.STATE_QUEUED }
            .mapNotNull { d -> d.percentDownloaded.takeIf { it in 0f..100f } }
            .takeIf { it.isNotEmpty() }
            ?.average()
            ?.toInt()
            ?.coerceIn(0, 100)

        val title = when {
            notMetRequirements != 0 -> "Downloads waiting for Wi-Fi"
            activeCount > 1 -> "Downloading $activeCount episodes"
            activeCount == 1 -> "Downloading episode"
            else -> "Anima Downloads"
        }
        val subtitle = when {
            notMetRequirements != 0 -> "Connect to Wi-Fi or adjust Settings -> Downloads"
            avgPercent != null -> "$avgPercent% complete"
            else -> "Preparing download..."
        }

        val launchIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_download)
            .setContentTitle(title)
            .setContentText(subtitle)
            .setContentIntent(launchIntent)
            .setOnlyAlertOnce(true)
            .setOngoing(anyDownloading)
            .setProgress(100, avgPercent ?: 0, avgPercent == null && anyDownloading)

        if (anyDownloading) {
            val pausePending = PendingIntent.getService(
                this,
                1,
                buildPauseDownloadsIntent(this, AnimaDownloadService::class.java, false),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            builder.addAction(0, "Pause", pausePending)
        } else if (downloads.any { it.state == Download.STATE_STOPPED }) {
            val resumePending = PendingIntent.getService(
                this,
                2,
                buildResumeDownloadsIntent(this, AnimaDownloadService::class.java, false),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            builder.addAction(0, "Resume", resumePending)
        }

        val cancelPending = PendingIntent.getService(
            this,
            3,
            buildRemoveAllDownloadsIntent(this, AnimaDownloadService::class.java, false),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        builder.addAction(0, "Cancel", cancelPending)

        return builder.build()
    }

    companion object {
        const val CHANNEL_ID = "anima_downloads"
        const val FOREGROUND_NOTIFICATION_ID = 4102
    }
}
