package com.anima.app.core.data

import com.anima.app.core.common.DateFormatters
import com.anima.app.core.model.AnimeMeta
import com.anima.app.core.model.AnimeStatus
import com.anima.app.core.model.EpisodeMeta
import com.anima.app.core.model.FillerStatus

/**
 * Pure release-status and filler-status evaluator extracted from [EpisodeGuideMerger].
 * Uses thread-safe pooled [DateFormatters] to avoid per-episode `SimpleDateFormat` allocations.
 */
internal object EpisodeReleaseEvaluator {
    private const val AIR_DATE_GRACE_MS = 1_800_000L

    fun computeReleaseStatus(
        base: EpisodeMeta,
        meta: AnimeMeta?,
        nowEpochMs: Long,
    ): Pair<Boolean, String?> {
        if (meta?.status == AnimeStatus.NOT_YET_RELEASED) {
            return false to (formatAirDateLabel(base) ?: "Not Released")
        }
        val nextAiring = meta?.nextAiring
        if (meta?.status == AnimeStatus.RELEASING && nextAiring != null && base.number >= nextAiring.episode) {
            val note = if (base.number == nextAiring.episode) {
                DateFormatters.formatAiringCountdown(nextAiring.airingAtUnix - (nowEpochMs / 1000L))
                    ?: formatAirDateLabel(base)
                    ?: "Upcoming"
            } else {
                formatAirDateLabel(base) ?: "Upcoming"
            }
            return false to note
        }
        val parsedAirMs = DateFormatters.parseIsoUtcEpochMs(base.airDateUtc)
            ?: DateFormatters.parseIsoUtcEpochMs(base.airDate)
        if (parsedAirMs != null && parsedAirMs > nowEpochMs + AIR_DATE_GRACE_MS) {
            return false to (formatAirDateLabel(base) ?: "Upcoming")
        }
        return true to null
    }

    fun resolveFillerStatus(
        base: EpisodeMeta,
        overlay: EpisodeMeta?,
    ): FillerStatus {
        val overlayStatus = overlay?.fillerStatus?.takeIf { it != FillerStatus.UNKNOWN }
        val baseStatus = base.fillerStatus?.takeIf { it != FillerStatus.UNKNOWN }
        return when {
            overlayStatus != null -> overlayStatus
            overlay?.isFiller == true -> FillerStatus.FILLER
            overlay?.isRecap == true -> FillerStatus.RECAP
            baseStatus != null -> baseStatus
            base.isFiller -> FillerStatus.FILLER
            base.isRecap -> FillerStatus.RECAP
            else -> FillerStatus.UNKNOWN
        }
    }

    private fun formatAirDateLabel(ep: EpisodeMeta): String? {
        val ms = DateFormatters.parseIsoUtcEpochMs(ep.airDateUtc)
            ?: DateFormatters.parseIsoUtcEpochMs(ep.airDate)
            ?: return null
        val formatted = DateFormatters.formatUtcMonthDay(ms)
        return formatted.takeIf { it.isNotBlank() }?.let { "Airs $it" }
    }
}
