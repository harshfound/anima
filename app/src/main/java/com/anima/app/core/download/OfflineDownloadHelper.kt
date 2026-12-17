package com.anima.app.core.download

import com.anima.app.core.data.DownloadEntity
import com.anima.app.core.model.DownloadStatus
import com.anima.app.core.model.LocalSubtitleAsset
import com.anima.app.core.model.SubtitleFormat
import com.anima.app.core.model.SubtitleTrack
import kotlinx.serialization.json.Json
import java.io.File
import java.util.Locale

data class OfflinePlaybackPlan(
    val download: DownloadEntity,
    val localSubtitles: List<SubtitleTrack>,
)

object OfflineDownloadHelper {
    private val safeIdRegex = Regex("[^A-Za-z0-9_.-]")

    fun buildDownloadId(
        animePrimaryId: String,
        episodeNumber: Int,
        category: String,
    ): String {
        val cleanAnime = animePrimaryId.trim().ifBlank { "anime" }
        val cleanCat = category.trim().uppercase(Locale.US).ifBlank { "SUB" }
        return "${cleanAnime}::ep_${episodeNumber}::$cleanCat"
    }

    fun sanitizePathSegment(downloadId: String): String =
        downloadId.replace(safeIdRegex, "_").take(96).ifBlank { "ep_download" }

    fun mapMedia3State(state: Int, stopReason: Int): DownloadStatus = when (state) {
        0 -> DownloadStatus.QUEUED // Download.STATE_QUEUED
        1 -> DownloadStatus.PAUSED // Download.STATE_STOPPED
        2 -> DownloadStatus.DOWNLOADING // Download.STATE_DOWNLOADING
        3 -> DownloadStatus.COMPLETED // Download.STATE_COMPLETED
        4 -> DownloadStatus.FAILED // Download.STATE_FAILED
        5 -> DownloadStatus.PAUSED // Download.STATE_REMOVING
        7 -> DownloadStatus.DOWNLOADING // Download.STATE_RESTARTING
        else -> if (stopReason != 0) DownloadStatus.PAUSED else DownloadStatus.QUEUED
    }

    fun resolveOfflinePlayback(
        entity: DownloadEntity?,
        isMediaCachedComplete: Boolean,
        json: Json,
        fileExists: (String) -> Boolean = { path -> File(path).let { it.isFile && it.length() > 0L } },
    ): OfflinePlaybackPlan? {
        if (entity == null || !isMediaCachedComplete) return null
        if (DownloadStatus.fromWire(entity.status) != DownloadStatus.COMPLETED) return null
        val localSubtitles = parseLocalSubtitles(entity.subtitlesJson, json)
            .filter { fileExists(it.localPath) }
            .map { asset ->
                SubtitleTrack(
                    url = File(asset.localPath).toURI().toString(),
                    label = "${asset.label} (Offline)",
                    language = asset.language ?: "en",
                    format = parseSubtitleFormat(asset.format),
                )
            }
        return OfflinePlaybackPlan(
            download = entity,
            localSubtitles = localSubtitles,
        )
    }

    fun parseHeadersJson(raw: String, json: Json): Map<String, String> {
        if (raw.isBlank() || raw.trim() == "{}") return emptyMap()
        return runCatching { json.decodeFromString<Map<String, String>>(raw) }
            .getOrDefault(emptyMap())
    }

    fun parseLocalSubtitles(raw: String, json: Json): List<LocalSubtitleAsset> {
        if (raw.isBlank() || raw.trim() == "[]") return emptyList()
        return runCatching { json.decodeFromString<List<LocalSubtitleAsset>>(raw) }
            .getOrDefault(emptyList())
    }

    private fun parseSubtitleFormat(raw: String): SubtitleFormat = when (raw.trim().uppercase(Locale.US)) {
        "ASS" -> SubtitleFormat.ASS
        "SSA" -> SubtitleFormat.SSA
        "SRT" -> SubtitleFormat.SRT
        else -> SubtitleFormat.VTT
    }

    fun formatBytes(bytes: Long): String {
        val safe = bytes.coerceAtLeast(0L)
        return when {
            safe < 1024L -> "$safe B"
            safe < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", safe / 1024.0)
            safe < 1024L * 1024L * 1024L -> String.format(Locale.US, "%.1f MB", safe / (1024.0 * 1024.0))
            else -> String.format(Locale.US, "%.2f GB", safe / (1024.0 * 1024.0 * 1024.0))
        }
    }
}
