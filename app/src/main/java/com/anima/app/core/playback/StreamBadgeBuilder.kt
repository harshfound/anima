package com.anima.app.core.playback

import com.anima.app.core.model.StreamPresentation
import com.anima.app.core.model.StreamSource
import com.anima.app.core.model.SubtitleFormat
import com.anima.app.core.model.SubtitleTrack

/**
 * Generates consumer-facing quality, audio presentation, and bound subtitle badges for streams.
 */
internal object StreamBadgeBuilder {

    fun buildConsumerBadges(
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
            null -> trimmed.replaceFirstChar { it.uppercase() }
            else -> "${h}p"
        }
    }
}
