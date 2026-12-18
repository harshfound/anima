package com.anima.app.core.playback

import com.anima.app.core.data.AnimePlaybackPrefsEntity
import com.anima.app.core.model.AudioCategory
import com.anima.app.core.model.PlayCategory
import com.anima.app.core.model.StreamFormat
import com.anima.app.core.model.StreamPresentation
import com.anima.app.core.model.StreamSource
import com.anima.app.core.model.SubtitleTrack
import kotlin.math.abs

/**
 * Stream filtering, per-server deduplication, priority ranking, and failover selection.
 */
object StreamSelector {

    private const val DEFAULT_ADDON_PRIORITY = 100
    private const val MAX_HEALTH_SCORE = 1_000
    private const val UNKNOWN_LATENCY_MS = 2_000L
    private const val MAX_LATENCY_MS = 30_000L
    private const val UNKNOWN_QUALITY_ASSUMED_HEIGHT = 900
    private val resolutionRegex = Regex("""(\d{3,4})p?""", RegexOption.IGNORE_CASE)

    private data class StreamDedupKey(
        val addonId: String,
        val server: String,
        val presentation: StreamPresentation,
        val quality: String,
        val releaseTag: String,
        val category: AudioCategory,
    )

    fun filterByCategory(
        sources: List<StreamSource>,
        category: PlayCategory,
    ): List<StreamSource> = sources.filter { matchesCategory(it, category) }

    fun matchesCategory(source: StreamSource, category: PlayCategory): Boolean = when (category) {
        AudioCategory.SUB -> {
            val allowedPres = source.presentation == StreamPresentation.SOFTSUB ||
                source.presentation == StreamPresentation.HARDSUB ||
                source.presentation == StreamPresentation.DUAL_AUDIO ||
                source.presentation == StreamPresentation.MULTI_AUDIO
            allowedPres && hasJapaneseOrNonEnglishAudio(source)
        }
        AudioCategory.DUB -> {
            val isDubOrMulti = source.presentation == StreamPresentation.DUB ||
                source.presentation == StreamPresentation.DUAL_AUDIO ||
                source.presentation == StreamPresentation.MULTI_AUDIO
            when {
                !isDubOrMulti -> false
                source.presentation == StreamPresentation.DUB -> true
                else -> hasEnglishAudio(source) || source.category == AudioCategory.DUB
            }
        }
        AudioCategory.RAW -> {
            source.presentation == StreamPresentation.RAW || source.category == AudioCategory.RAW
        }
    }

    fun deduplicateStreams(sources: List<StreamSource>): List<StreamSource> {
        if (sources.isEmpty()) return emptyList()
        val byKey = LinkedHashMap<StreamDedupKey, StreamSource>(sources.size)
        for (source in sources) {
            val cleanUrl = source.url.trim()
            if (cleanUrl.isEmpty() && source.inlinePlaylist.isNullOrBlank()) continue
            val normalized = if (cleanUrl == source.url) source else source.copy(url = cleanUrl)
            val key = StreamDedupKey(
                addonId = normalized.addonId.trim().lowercase(),
                server = normalized.server.trim().lowercase(),
                presentation = normalized.presentation,
                quality = normalized.quality.trim().lowercase(),
                releaseTag = normalized.releaseTag?.trim()?.lowercase().orEmpty(),
                category = normalized.category,
            )
            val existing = byKey[key]
            if (existing == null || clampedHealthScore(normalized) > clampedHealthScore(existing)) {
                byKey[key] = normalized
            }
        }
        return byKey.values.toList()
    }

    fun rankSources(
        sources: List<StreamSource>,
        preferredQuality: String? = null,
        animePrefs: AnimePlaybackPrefsEntity? = null,
        addonPriorityById: Map<String, Int> = emptyMap(),
    ): List<StreamSource> {
        val deduped = deduplicateStreams(sources)
        if (deduped.isEmpty()) return emptyList()

        val targetHeight = parseQualityHeight(preferredQuality)
        val prefAddon = animePrefs?.addonId?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
        val prefServer = animePrefs?.server?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
        val prefPres = animePrefs?.presentation?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }

        return deduped.sortedWith(
            compareByDescending<StreamSource> { animePrefMatchScore(it, prefAddon, prefServer, prefPres) }
                .thenByDescending { qualityMatchScore(it.quality, targetHeight) }
                .thenByDescending { clampedHealthScore(it) }
                .thenBy { addonPriorityById[it.addonId] ?: DEFAULT_ADDON_PRIORITY }
                .thenBy { clampedLatencyMs(it) },
        )
    }

    fun rankDownloadSources(
        sources: List<StreamSource>,
        preferredQuality: String? = null,
        addonPriorityById: Map<String, Int> = emptyMap(),
    ): List<StreamSource> {
        val deduped = deduplicateStreams(sources)
        if (deduped.isEmpty()) return emptyList()
        val targetHeight = parseQualityHeight(preferredQuality)

        return deduped.sortedWith(
            compareByDescending<StreamSource> { downloadSuitabilityScore(it) }
                .thenByDescending { qualityMatchScore(it.quality, targetHeight) }
                .thenByDescending { clampedHealthScore(it) }
                .thenBy { addonPriorityById[it.addonId] ?: DEFAULT_ADDON_PRIORITY }
                .thenBy { clampedLatencyMs(it) },
        )
    }

    private fun downloadSuitabilityScore(source: StreamSource): Int = when (source.format) {
        StreamFormat.MP4 -> 3_000
        StreamFormat.HLS -> 1_500
        StreamFormat.DASH -> 600
    }

    fun selectNextFailoverSource(
        rankedSources: List<StreamSource>,
        failedKeys: Set<String>,
        nowMs: Long = System.currentTimeMillis(),
    ): StreamSource? = rankedSources.firstOrNull { src ->
        streamIdentityKey(src) !in failedKeys && !isExpired(src, nowMs)
    }

    fun isExpired(source: StreamSource, nowMs: Long = System.currentTimeMillis()): Boolean {
        val exp = source.expiresAtMs ?: return false
        return exp > 0L && nowMs >= exp
    }

    fun streamIdentityKey(source: StreamSource): String = buildString {
        append(source.addonId.lowercase())
        append('|')
        append(source.server.lowercase())
        append('|')
        append(source.streamId.ifBlank { source.url })
    }

    fun buildConsumerBadges(
        source: StreamSource,
        matchingSubtitles: List<SubtitleTrack>,
    ): List<StreamBadge> = StreamBadgeBuilder.buildConsumerBadges(source, matchingSubtitles)

    fun parseQualityHeight(quality: String?): Int? {
        if (quality.isNullOrBlank()) return null
        val trimmed = quality.trim().lowercase()
        if (trimmed == "auto" || trimmed == "default" || trimmed == "adaptive") return null
        if (trimmed == "4k" || trimmed == "uhd") return 2160
        if (trimmed == "fhd") return 1080
        if (trimmed == "hd") return 720
        if (trimmed == "sd") return 480
        val match = resolutionRegex.find(trimmed) ?: return null
        return match.groupValues[1].toIntOrNull()?.takeIf { it in 144..4320 }
    }

    private fun hasJapaneseOrNonEnglishAudio(source: StreamSource): Boolean {
        val langs = buildList {
            source.audioLangs.forEach { add(it.trim().lowercase()) }
            source.audioTracks.forEach { add(it.language.trim().lowercase()) }
        }.filter { it.isNotEmpty() }

        if (langs.isEmpty()) return source.category != AudioCategory.DUB
        return langs.any { lang ->
            lang == "ja" || lang == "jpn" || lang == "jp" ||
                (!lang.startsWith("en") && lang != "eng" && lang != "english")
        }
    }

    private fun hasEnglishAudio(source: StreamSource): Boolean {
        val langs = buildList {
            source.audioLangs.forEach { add(it.trim().lowercase()) }
            source.audioTracks.forEach { add(it.language.trim().lowercase()) }
        }.filter { it.isNotEmpty() }

        if (langs.isEmpty()) return true
        return langs.any { lang -> lang == "en" || lang == "eng" || lang == "english" || lang.startsWith("en-") }
    }

    private fun animePrefMatchScore(
        source: StreamSource,
        prefAddon: String?,
        prefServer: String?,
        prefPres: String?,
    ): Int {
        var score = 0
        if (prefAddon != null && source.addonId.equals(prefAddon, ignoreCase = true)) score += 4
        if (prefServer != null &&
            (source.server.equals(prefServer, ignoreCase = true) ||
                source.providerAlias?.equals(prefServer, ignoreCase = true) == true)
        ) {
            score += 3
        }
        if (prefPres != null && source.presentation.name.equals(prefPres, ignoreCase = true)) score += 1
        return score
    }

    /** Addon-asserted health is untrusted input; clamp to the documented 0..1000 scale. */
    private fun clampedHealthScore(source: StreamSource): Int =
        source.healthScore.coerceIn(0, MAX_HEALTH_SCORE)

    /** Addon-asserted latency is untrusted; clamp to a plausible range. */
    private fun clampedLatencyMs(source: StreamSource): Long =
        (source.latencyMs ?: UNKNOWN_LATENCY_MS).coerceIn(0L, MAX_LATENCY_MS)

    private fun qualityMatchScore(sourceQuality: String, targetHeight: Int?): Int {
        val height = parseQualityHeight(sourceQuality)
        if (targetHeight == null) return if (height == null) UNKNOWN_QUALITY_ASSUMED_HEIGHT else height
        // Unknown/adaptive quality is neutral, not worst: an HLS master that
        // can ABR to the target must not lose to a fixed 360p file.
        if (height == null) {
            return (9_000 - abs(UNKNOWN_QUALITY_ASSUMED_HEIGHT - targetHeight) * 2).coerceAtLeast(0)
        }
        if (height == targetHeight) return 10_000
        val distancePenalty = abs(height - targetHeight) * 2
        val lowerPenalty = if (height < targetHeight) 1 else 0
        return (9_000 - distancePenalty - lowerPenalty).coerceAtLeast(0)
    }
}
