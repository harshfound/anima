package com.anima.app.core.playback

import com.anima.app.core.model.SkipKind
import com.anima.app.core.model.SkipMarker
import kotlin.math.abs

/**
 * Pure skip-window merging, active-position matching, auto-skip policy, and smart completion checks.
 */
object SkipTimeMatcher {

    const val COMPLETION_FRACTION = 0.85

    fun mergeSkipMarkers(
        streamMarkers: List<SkipMarker>,
        dedicatedSkipMarkers: List<SkipMarker>,
    ): List<SkipMarker> {
        val valid = (dedicatedSkipMarkers + streamMarkers)
            .filter { it.startSeconds >= 0.0 && it.endSeconds > it.startSeconds }

        if (valid.isEmpty()) return emptyList()

        val deduped = mutableListOf<SkipMarker>()
        for (candidate in valid) {
            val existingIdx = deduped.indexOfFirst { existing ->
                sameSkipFamily(existing.kind, candidate.kind) &&
                    (overlaps(existing, candidate) || abs(existing.startSeconds - candidate.startSeconds) <= 5.0)
            }
            if (existingIdx < 0) {
                deduped.add(candidate)
            }
        }
        return deduped.sortedBy { it.startSeconds }
    }

    fun findActiveSkip(
        skipMarkers: List<SkipMarker>,
        positionMs: Long,
        dismissedKinds: Set<SkipKind> = emptySet(),
    ): SkipMarker? {
        if (positionMs < 0L || skipMarkers.isEmpty()) return null
        return skipMarkers.firstOrNull { marker ->
            marker.kind !in dismissedKinds &&
                positionMs >= marker.startMs &&
                positionMs < marker.endMs
        }
    }

    fun shouldAutoSkip(
        marker: SkipMarker,
        autoSkipIntro: Boolean,
        autoSkipOutro: Boolean,
    ): Boolean = when (marker.kind) {
        SkipKind.INTRO, SkipKind.MIXED_INTRO -> autoSkipIntro
        SkipKind.OUTRO, SkipKind.MIXED_OUTRO -> autoSkipOutro
        SkipKind.RECAP -> false
    }

    fun isOutroMarker(marker: SkipMarker?): Boolean =
        marker != null && (marker.kind == SkipKind.OUTRO || marker.kind == SkipKind.MIXED_OUTRO)

    fun isEpisodeCompleted(
        positionMs: Long,
        durationMs: Long,
        activeSkip: SkipMarker?,
        markCompleted: Boolean = false,
    ): Boolean {
        if (markCompleted) return true
        if (isOutroMarker(activeSkip)) return true
        if (durationMs > 30_000L && positionMs >= (durationMs * COMPLETION_FRACTION).toLong()) {
            return true
        }
        return false
    }

    private fun sameSkipFamily(a: SkipKind, b: SkipKind): Boolean =
        familyOf(a) == familyOf(b)

    private fun familyOf(kind: SkipKind): String = when (kind) {
        SkipKind.INTRO, SkipKind.MIXED_INTRO -> "intro"
        SkipKind.OUTRO, SkipKind.MIXED_OUTRO -> "outro"
        SkipKind.RECAP -> "recap"
    }

    private fun overlaps(a: SkipMarker, b: SkipMarker): Boolean =
        a.startSeconds < b.endSeconds && b.startSeconds < a.endSeconds
}
