package com.anima.app.core.playback

import com.anima.app.core.model.StreamPresentation
import com.anima.app.core.model.StreamSource
import com.anima.app.core.model.SubtitleFormat
import com.anima.app.core.model.SubtitleTrack
import java.util.Locale

/**
 * Formats [StreamSource] UI labels, cleans missing fallback server identifiers,
 * and generates consumer-facing quality, audio presentation, and bound subtitle badges.
 */
object StreamFormatting {

    private val URL_PREFIX_REGEX = Regex("""^https?://""", RegexOption.IGNORE_CASE)
    private val VERSION_TOKEN_REGEX = Regex("""\bv?\d+(?:\.\d+){1,3}(?:-[a-z0-9]+)?\b|\bv\d+\b""", RegexOption.IGNORE_CASE)
    private val HEX_HASH_REGEX = Regex("""\b[0-9a-f]{7,}\b""", RegexOption.IGNORE_CASE)
    private val UUID_REGEX = Regex("""\b[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\b""", RegexOption.IGNORE_CASE)
    private val DASH_UNDERSCORE_REGEX = Regex("""[-_]+""")
    private val WHITESPACE_REGEX = Regex("""\s+""")

    fun addonDisplayName(rawName: String?, addonId: String? = null): String =
        rawName?.trim()?.takeIf { it.isNotEmpty() }
            ?: addonId?.substringAfterLast('.')?.trim()?.takeIf { it.isNotEmpty() }
            ?: "Source"

    fun formatServerName(source: StreamSource): String {
        val explicit = source.displayName?.trim()?.takeIf { it.isNotEmpty() }
        if (explicit != null) return explicit
        return sanitizeFallbackServer(source.server)
    }

    fun formatStreamTitle(source: StreamSource): String {
        val label = formatServerName(source)
        val group = source.serverGroup?.trim()?.takeIf { it.isNotEmpty() }
        return if (group != null && !label.equals(group, ignoreCase = true)) {
            "$group · $label"
        } else {
            label
        }
    }

    internal fun sanitizeFallbackServer(rawServer: String?): String {
        var working = rawServer?.trim().orEmpty()
        if (working.isEmpty()) return "Server"
        if (URL_PREFIX_REGEX.containsMatchIn(working)) {
            working = working.replace(URL_PREFIX_REGEX, "").substringBefore('/')
        }
        if (working.contains(':')) {
            working = working.substringAfter(':').trim()
        }
        working = UUID_REGEX.replace(working, " ")
        working = VERSION_TOKEN_REGEX.replace(working, " ")
        working = HEX_HASH_REGEX.replace(working, " ")
        working = DASH_UNDERSCORE_REGEX.replace(working, " ")
        working = WHITESPACE_REGEX.replace(working, " ").trim()
        return working.ifBlank { "Server" }
    }

    internal fun buildConsumerBadges(
        source: StreamSource,
        matchingSubtitles: List<SubtitleTrack>,
    ): List<StreamBadge> = buildList {
        val qLabel = formatQualityBadge(source.quality)
        if (qLabel != null) add(StreamBadge(qLabel, emphasized = true))

        val audioBadge = when (source.presentation) {
            StreamPresentation.DUAL_AUDIO, StreamPresentation.MULTI_AUDIO -> "DUAL AUDIO"
            StreamPresentation.DUB -> "DUB"
            StreamPresentation.RAW -> "RAW"
            StreamPresentation.SOFTSUB, StreamPresentation.HARDSUB -> "SUB"
        }
        val isDual = source.presentation == StreamPresentation.DUAL_AUDIO ||
            source.presentation == StreamPresentation.MULTI_AUDIO
        add(StreamBadge(audioBadge, emphasized = isDual))

        when (source.presentation) {
            StreamPresentation.SOFTSUB -> add(StreamBadge("Softsub"))
            StreamPresentation.HARDSUB -> add(StreamBadge("Hardsub"))
            StreamPresentation.DUB,
            StreamPresentation.DUAL_AUDIO,
            StreamPresentation.MULTI_AUDIO,
            StreamPresentation.RAW -> Unit
        }

        val boundOrSoftSub = matchingSubtitles.firstOrNull {
            !it.boundStreamId.isNullOrBlank() && it.boundStreamId == source.streamId
        } ?: if (source.presentation == StreamPresentation.SOFTSUB) {
            matchingSubtitles.firstOrNull {
                it.boundStreamId.isNullOrBlank() && (it.sourceAddonId ?: it.addonId) == source.addonId
            }
        } else {
            null
        }
        if (boundOrSoftSub != null && source.presentation != StreamPresentation.HARDSUB) {
            val fmt = when (boundOrSoftSub.format) {
                SubtitleFormat.ASS -> "ASS"
                SubtitleFormat.SSA -> "SSA"
                SubtitleFormat.VTT -> "VTT"
                SubtitleFormat.SRT -> "SRT"
            }
            add(StreamBadge("Subs • $fmt"))
        }
    }

    private fun formatQualityBadge(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        return when (val h = StreamSelector.parseQualityHeight(trimmed)) {
            2160 -> "4K"
            null -> trimmed.replaceFirstChar { it.uppercase(Locale.ROOT) }
            else -> "${h}p"
        }
    }
}
