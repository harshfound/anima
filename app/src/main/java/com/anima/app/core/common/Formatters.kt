package com.anima.app.core.common

import java.util.Locale
import kotlin.math.roundToInt

/**
 * Pure formatting utilities shared across download, catalog, details, and player layers.
 */
object Formatters {

    fun formatBytes(bytes: Long): String {
        val safe = bytes.coerceAtLeast(0L)
        return when {
            safe < 1024L -> "$safe B"
            safe < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", safe / 1024.0)
            safe < 1024L * 1024L * 1024L -> String.format(Locale.US, "%.1f MB", safe / (1024.0 * 1024.0))
            else -> String.format(Locale.US, "%.2f GB", safe / (1024.0 * 1024.0 * 1024.0))
        }
    }

    fun formatApproximateStreamSize(bytes: Long, approximate: Boolean = true): String {
        if (bytes <= 0L) return if (approximate) "~0 MB" else "0 MB"
        val prefix = if (approximate) "~" else ""
        val gb = 1024.0 * 1024.0 * 1024.0
        val mb = 1024.0 * 1024.0
        return if (bytes >= 1_073_741_824L) {
            "$prefix${String.format(Locale.US, "%.2f", bytes / gb)} GB"
        } else {
            val mbVal = (bytes / mb).roundToInt().coerceAtLeast(1)
            "$prefix$mbVal MB"
        }
    }

    fun formatMetaLine(
        year: Int?,
        formatLabel: String?,
        episodeCount: Int?,
    ): String? = listOfNotNull(
        year?.toString(),
        formatLabel?.trim()?.takeIf { it.isNotEmpty() && !it.equals("UNKNOWN", ignoreCase = true) }
            ?.replace('_', ' '),
        episodeCount?.takeIf { it > 0 }?.let { "$it Eps" },
    ).joinToString(" · ").ifBlank { null }

    fun formatPlaybackTime(ms: Long): String {
        val totalSeconds = ms.coerceAtLeast(0L) / 1000L
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
    }

    fun formatCompactCount(count: Int): String {
        val safe = count.coerceAtLeast(0)
        return when {
            safe >= 1_000_000 -> String.format(Locale.US, "%.1fM", safe / 1_000_000.0)
            safe >= 1_000 -> String.format(Locale.US, "%.1fK", safe / 1_000.0)
            else -> safe.toString()
        }
    }
}
