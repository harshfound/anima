package com.anima.app.feature.details

import com.anima.app.core.common.DateFormatters
import com.anima.app.core.data.MergedEpisode
import com.anima.app.core.data.WatchHistoryEntity
import com.anima.app.core.model.AnimeFormat
import com.anima.app.core.model.AnimeMeta
import com.anima.app.core.model.AnimeStatus

/**
 * Primary call-to-action state machine for the Details page.
 *
 * The CTA must never lie: an unreleased title does not offer Play, a finished
 * episode does not offer Resume, a caught-up viewer is told when the next
 * episode airs, and a movie is never labelled "Episode 1".
 */
internal sealed interface DetailsCtaState {
    /** Label shown on the hero button and the sticky bar. */
    val label: String

    /** True when tapping should start playback. */
    val isPlayable: Boolean

    /** Episode to play when [isPlayable]; null for informational states. */
    val episode: MergedEpisode?

    /** Resume position for [episode], null to start from the beginning. */
    val resumePositionMs: Long?

    /** Explanation shown when an informational CTA is tapped. */
    val infoMessage: String?

    data class Watch(
        override val label: String,
        override val episode: MergedEpisode?,
    ) : DetailsCtaState {
        override val isPlayable: Boolean = true
        override val resumePositionMs: Long? = null
        override val infoMessage: String? = null
    }

    data class Resume(
        override val label: String,
        override val episode: MergedEpisode?,
        override val resumePositionMs: Long?,
    ) : DetailsCtaState {
        override val isPlayable: Boolean = true
        override val infoMessage: String? = null
    }

    data class Next(
        override val label: String,
        override val episode: MergedEpisode,
    ) : DetailsCtaState {
        override val isPlayable: Boolean = true
        override val resumePositionMs: Long? = null
        override val infoMessage: String? = null
    }

    data class Rewatch(
        override val label: String,
        override val episode: MergedEpisode?,
    ) : DetailsCtaState {
        override val isPlayable: Boolean = true
        override val resumePositionMs: Long? = null
        override val infoMessage: String? = null
    }

    /** Title has not released yet; tapping explains the release date. */
    data class Unreleased(
        override val label: String,
        override val infoMessage: String,
    ) : DetailsCtaState {
        override val isPlayable: Boolean = false
        override val episode: MergedEpisode? = null
        override val resumePositionMs: Long? = null
    }

    /** Viewer is caught up; next episode exists but has not aired. */
    data class CaughtUp(
        override val label: String,
        override val infoMessage: String,
    ) : DetailsCtaState {
        override val isPlayable: Boolean = false
        override val episode: MergedEpisode? = null
        override val resumePositionMs: Long? = null
    }
}

/** "Fri, Dec 19 · 21:30" in the device timezone, or null when unknown. */
internal fun formatAiringDateTime(airingAtUnixSeconds: Long): String? {
    if (airingAtUnixSeconds <= 0L) return null
    val day = DateFormatters.formatScheduleDayLabel(airingAtUnixSeconds)
    val time = DateFormatters.formatScheduleTime(airingAtUnixSeconds)
    return if (day.isBlank()) null else "$day · $time"
}

/** Exact release label for an unreleased episode, best available source first. */
internal fun episodeReleaseLabel(episode: MergedEpisode, detail: AnimeMeta?): String? {
    DateFormatters.parseIsoUtcEpochMs(episode.airDateUtc)?.let { epochMs ->
        return formatAiringDateTime(epochMs / 1000L)
    }
    episode.airDate?.takeIf { it.isNotBlank() }?.let { raw ->
        DateFormatters.parseIsoUtcEpochMs(raw)?.let { epochMs ->
            return formatAiringDateTime(epochMs / 1000L)
        }
        return raw
    }
    detail?.nextAiring?.takeIf { it.episode == episode.number }?.let { next ->
        return formatAiringDateTime(next.airingAtUnix)
    }
    return episode.releaseNote?.takeIf { it.isNotBlank() }
}

internal fun resolveDetailsCta(
    detail: AnimeMeta,
    activeSeasonDetail: AnimeMeta?,
    episodes: List<MergedEpisode>,
    watchHistory: WatchHistoryEntity?,
    seasonShortLabel: String?,
): DetailsCtaState {
    val meta = activeSeasonDetail ?: detail
    val isMovie = meta.format == AnimeFormat.MOVIE || detail.format == AnimeFormat.MOVIE
    val sorted = episodes.sortedBy { it.number }
    val released = sorted.filter { it.isReleased }
    val firstUnreleased = sorted.firstOrNull { !it.isReleased }
    val seasonPrefix = seasonShortLabel
        ?.takeIf { it.isNotBlank() }
        ?.replace("Season ", "S", ignoreCase = true)

    fun episodeLabel(verb: String, number: Int): String = when {
        isMovie -> verb
        seasonPrefix != null -> "$verb $seasonPrefix · E$number"
        verb == "Next" -> "Next · Episode $number"
        verb == "Rewatch" -> "Rewatch Episode $number"
        else -> "$verb Episode $number"
    }

    // Nothing playable exists yet: never offer Play.
    val nothingReleased = released.isEmpty()
    val notYetReleased = meta.status == AnimeStatus.NOT_YET_RELEASED ||
        detail.status == AnimeStatus.NOT_YET_RELEASED
    if (notYetReleased || (nothingReleased && firstUnreleased != null)) {
        val dateLabel = firstUnreleased?.let { episodeReleaseLabel(it, meta) }
            ?: meta.nextAiring?.let { formatAiringDateTime(it.airingAtUnix) }
            ?: meta.startDate?.takeIf { it.isNotBlank() }
            ?: detail.startDate?.takeIf { it.isNotBlank() }
        return DetailsCtaState.Unreleased(
            label = if (dateLabel != null) "Releases $dateLabel" else "Not Yet Released",
            infoMessage = if (dateLabel != null) {
                "${detail.displayTitle} releases on $dateLabel. We'll keep it in your Library if you save it."
            } else {
                "${detail.displayTitle} has not been released yet."
            },
        )
    }

    val historyEpisode = watchHistory?.let { history ->
        sorted.firstOrNull { it.number == history.episodeNumber }
    }
    val historyFinished = watchHistory != null &&
        (watchHistory.completed || historyEpisode?.isWatched == true && historyEpisode.isInProgress.not())
    val historyInProgress = watchHistory != null && !historyFinished &&
        (historyEpisode?.isInProgress == true || watchHistory.positionMs > 0L)

    if (isMovie) {
        val movieEpisode = released.firstOrNull()
        return when {
            historyInProgress -> DetailsCtaState.Resume(
                label = "Resume Movie",
                episode = movieEpisode,
                resumePositionMs = resumePositionOf(movieEpisode, watchHistory),
            )
            historyFinished || movieEpisode?.isWatched == true -> DetailsCtaState.Rewatch(
                label = "Rewatch Movie",
                episode = movieEpisode,
            )
            else -> DetailsCtaState.Watch(label = "Watch Movie", episode = movieEpisode)
        }
    }

    if (historyInProgress && watchHistory != null) {
        val episode = historyEpisode ?: released.firstOrNull { it.number == watchHistory.episodeNumber }
        if (episode != null && episode.isReleased) {
            return DetailsCtaState.Resume(
                label = episodeLabel("Resume", episode.number),
                episode = episode,
                resumePositionMs = resumePositionOf(episode, watchHistory),
            )
        }
    }

    // Finished the history episode (or marked episodes watched): move forward.
    val watchedThrough = maxOf(
        released.filter { it.isWatched && !it.isInProgress }.maxOfOrNull { it.number } ?: 0,
        if (historyFinished && watchHistory != null) watchHistory.episodeNumber else 0,
    )
    if (watchedThrough > 0) {
        val nextReleased = released.firstOrNull { it.number > watchedThrough && !it.isWatched }
        if (nextReleased != null) {
            return DetailsCtaState.Next(
                label = episodeLabel("Next", nextReleased.number),
                episode = nextReleased,
            )
        }
        val nextUnreleased = sorted.firstOrNull { it.number > watchedThrough && !it.isReleased }
        if (nextUnreleased != null && meta.status == AnimeStatus.RELEASING) {
            val dateLabel = episodeReleaseLabel(nextUnreleased, meta)
            return DetailsCtaState.CaughtUp(
                label = if (dateLabel != null) {
                    "Caught Up · Ep ${nextUnreleased.number} $dateLabel"
                } else {
                    "Caught Up · Ep ${nextUnreleased.number} Soon"
                },
                infoMessage = if (dateLabel != null) {
                    "You're caught up. Episode ${nextUnreleased.number} airs $dateLabel."
                } else {
                    "You're caught up. Episode ${nextUnreleased.number} has not aired yet."
                },
            )
        }
        val first = released.firstOrNull()
        if (first != null) {
            return DetailsCtaState.Rewatch(
                label = episodeLabel("Rewatch", first.number),
                episode = first,
            )
        }
    }

    val firstUnwatched = released.firstOrNull { !it.isWatched } ?: released.firstOrNull()
    return DetailsCtaState.Watch(
        label = episodeLabel("Watch", firstUnwatched?.number ?: 1),
        episode = firstUnwatched,
    )
}

private fun resumePositionOf(
    episode: MergedEpisode?,
    watchHistory: WatchHistoryEntity?,
): Long? = when {
    episode != null && episode.watchPositionMs > 0L -> episode.watchPositionMs
    watchHistory != null && watchHistory.positionMs > 0L -> watchHistory.positionMs
    else -> null
}

/**
 * Highest episode number whose title/thumbnail may be shown without a
 * spoiler reveal: everything watched or in progress, plus the next two
 * episodes so the viewer can see what immediately follows.
 */
internal fun spoilerClearThroughEpisode(
    episodes: List<MergedEpisode>,
    watchHistory: WatchHistoryEntity?,
): Int {
    val frontier = maxOf(
        episodes.filter { it.isWatched || it.isInProgress }.maxOfOrNull { it.number } ?: 0,
        watchHistory?.episodeNumber ?: 0,
    )
    return frontier + 2
}

internal fun isSpoilerHidden(
    episode: MergedEpisode,
    clearThroughEpisode: Int,
    revealedEpisodeNumbers: Set<Int>,
): Boolean = episode.isReleased &&
    !episode.isWatched &&
    !episode.isInProgress &&
    episode.number > clearThroughEpisode &&
    episode.number !in revealedEpisodeNumbers
