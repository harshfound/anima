package com.anima.app.core.data

import com.anima.app.core.model.AnimeFormat
import com.anima.app.core.model.AnimeMeta
import com.anima.app.core.model.AnimeStatus
import com.anima.app.core.model.CanonicalIds
import com.anima.app.core.model.EpisodeGuide
import com.anima.app.core.model.EpisodeGuideResult
import com.anima.app.core.model.EpisodeKind
import com.anima.app.core.model.EpisodeMeta
import com.anima.app.core.model.EpisodePage
import com.anima.app.core.model.EpisodeRange
import com.anima.app.core.model.FillerStatus
import com.anima.app.core.model.MergedEpisode

/**
 * Pure episode-guide composer for Discovery:
 * - Uses AniZip/Kitsu [baseGuide] as the authoritative source for titles, localized titles,
 *   thumbnails, synopses, air dates, ratings, durations, and external episode IDs.
 * - Overlays [fillerGuide] (from `animefiller`) additively by `number` or `absoluteNumber`
 *   ONLY attaching [EpisodeMeta.isFiller], [EpisodeMeta.isRecap], and [EpisodeMeta.fillerStatus].
 * - Synthesizes Episode 1 fallback for standalone movies / single-episode titles when empty.
 * - Joins local [WatchHistoryEntity] progress and builds 1–50 [EpisodeRange] chips.
 */
class EpisodeGuideMerger {

    fun merge(
        ids: CanonicalIds,
        baseGuide: EpisodeGuide? = null,
        fillerGuide: EpisodeGuide? = null,
        meta: AnimeMeta? = null,
        watchHistory: WatchHistoryEntity? = null,
        rangeSize: Int = DEFAULT_RANGE_SIZE,
        isEpisodeDubbed: (Int) -> Boolean = { false },
        nowEpochMs: Long = System.currentTimeMillis(),
    ): EpisodeGuideResult {
        val canonical = CanonicalIdHelper.canonicalize(
            id = ids.primary.ifBlank { baseGuide?.animeId ?: meta?.id.orEmpty() },
            ids = CanonicalIdHelper.merge(ids, baseGuide?.ids),
        )

        val baseList = baseGuide?.episodes.orEmpty()
        val rawRegular = synthesizeMissingEpisodes(
            canonicalPrimary = canonical.primary,
            baseEpisodes = baseList,
            meta = meta,
        )

        val fillerByNumber = fillerGuide?.episodes.orEmpty().associateBy { it.number }
        val fillerByAbsolute = fillerGuide?.episodes
            .orEmpty()
            .mapNotNull { ep -> ep.absoluteNumber?.let { it to ep } }
            .toMap()

        val regularEpisodes = rawRegular
            .sortedWith(compareBy<EpisodeMeta> { it.number }.thenBy { it.id })
            .map { base ->
                val overlay = fillerByNumber[base.number]
                    ?: base.absoluteNumber?.let { fillerByAbsolute[it] }
                toMergedEpisode(base, overlay, watchHistory, isEpisodeDubbed(base.number), meta, nowEpochMs)
            }

        val specialEpisodes = baseGuide?.specials
            .orEmpty()
            .sortedWith(compareBy<EpisodeMeta> { it.number }.thenBy { it.id })
            .map { spec ->
                toMergedEpisode(
                    base = spec,
                    overlay = null,
                    watchHistory = null,
                    isDubAvailable = false,
                    meta = meta,
                    nowEpochMs = nowEpochMs,
                )
            }

        val pages = buildPages(regularEpisodes, rangeSize.coerceAtLeast(1))
        val resumeEpisode = watchHistory?.let { history ->
            when {
                !history.completed -> history.episodeNumber
                else -> regularEpisodes.firstOrNull { it.number == history.episodeNumber + 1 }?.number
                    ?: history.episodeNumber
            }
        }
        val resumePos = watchHistory
            ?.takeIf { !it.completed && it.episodeNumber == resumeEpisode }
            ?.positionMs
            ?: 0L

        return EpisodeGuideResult(
            primaryId = canonical.primary,
            ids = canonical,
            regularEpisodes = regularEpisodes,
            specialEpisodes = specialEpisodes,
            ranges = pages.map { it.range },
            pages = pages,
            resumeEpisodeNumber = resumeEpisode,
            resumePositionMs = resumePos,
            totalRegular = regularEpisodes.size,
            totalSpecials = specialEpisodes.size,
        )
    }

    internal fun computeReleaseStatus(
        base: EpisodeMeta,
        meta: AnimeMeta?,
        nowEpochMs: Long,
    ): Pair<Boolean, String?> =
        EpisodeReleaseEvaluator.computeReleaseStatus(base, meta, nowEpochMs)

    private fun buildPages(
        regularEpisodes: List<MergedEpisode>,
        effectiveRangeSize: Int,
    ): List<EpisodePage> {
        val distinctArcNames = regularEpisodes
            .mapNotNull { it.seasonName?.trim()?.takeIf { name -> name.isNotEmpty() } }
            .distinct()
        val allHaveNamedArcs = regularEpisodes.isNotEmpty() &&
            regularEpisodes.all { !it.seasonName.isNullOrBlank() || it.seasonNumber != null }
        if (distinctArcNames.size > 1 && allHaveNamedArcs) {
            return groupEpisodesByStoryArc(regularEpisodes)
        }
        return regularEpisodes
            .chunked(effectiveRangeSize)
            .mapIndexed { index, chunk ->
                val startEp = chunk.first().number
                val endEp = chunk.last().number
                EpisodePage(
                    range = EpisodeRange(
                        index = index,
                        startEpisode = startEp,
                        endEpisode = endEp,
                        label = if (startEp == endEp) "$startEp" else "$startEp–$endEp",
                        count = chunk.size,
                    ),
                    episodes = chunk,
                )
            }
    }

    private fun synthesizeMissingEpisodes(
        canonicalPrimary: String,
        baseEpisodes: List<EpisodeMeta>,
        meta: AnimeMeta?,
    ): List<EpisodeMeta> {
        if (meta == null) return baseEpisodes
        val maxBaseNum = baseEpisodes.maxOfOrNull { it.number } ?: 0
        val expectedFromMeta = when (meta.status) {
            AnimeStatus.NOT_YET_RELEASED -> 0
            AnimeStatus.RELEASING -> {
                val airedFromCountdown = (meta.nextAiring?.episode?.minus(1) ?: 0).coerceAtLeast(0)
                if (airedFromCountdown > 0) {
                    airedFromCountdown
                } else if (baseEpisodes.isEmpty()) {
                    meta.episodeCount ?: 1
                } else {
                    0
                }
            }
            AnimeStatus.FINISHED, AnimeStatus.HIATUS ->
                if (baseEpisodes.isEmpty()) meta.episodeCount ?: 0 else 0
            else ->
                if (baseEpisodes.isEmpty()) {
                    meta.episodeCount ?: if (meta.format == AnimeFormat.MOVIE) 1 else 0
                } else {
                    0
                }
        }
        val movieOrSingle = if (baseEpisodes.isEmpty() && (meta.format == AnimeFormat.MOVIE || meta.episodeCount == 1)) 1 else 0
        val targetMaxEp = maxOf(maxBaseNum, expectedFromMeta, movieOrSingle)
            .coerceAtMost(MAX_SYNTHETIC_EPISODES)

        val fallbackBackdrop = meta.banner?.takeIf { it.isNotBlank() } ?: meta.poster
        if (expectedFromMeta <= maxBaseNum && movieOrSingle <= maxBaseNum) {
            return if (fallbackBackdrop.isNullOrBlank()) {
                baseEpisodes
            } else {
                baseEpisodes.map { ep ->
                    if (ep.thumbnail.isNullOrBlank()) ep.copy(thumbnail = fallbackBackdrop) else ep
                }
            }
        }

        if (targetMaxEp <= 0) return baseEpisodes
        val byNumber = baseEpisodes.associateBy { it.number }
        val fallbackDuration = meta.durationMinutes?.let { it * 60 }

        val merged = ArrayList<EpisodeMeta>(targetMaxEp)
        for (epNum in 1..targetMaxEp) {
            val existing = byNumber[epNum]
            if (existing != null) {
                merged += if (existing.thumbnail.isNullOrBlank() && !fallbackBackdrop.isNullOrBlank()) {
                    existing.copy(thumbnail = fallbackBackdrop)
                } else {
                    existing
                }
            } else {
                merged += EpisodeMeta(
                    id = "$canonicalPrimary:ep:$epNum",
                    number = epNum,
                    absoluteNumber = epNum,
                    kind = if (meta.format == AnimeFormat.MOVIE) EpisodeKind.MOVIE else EpisodeKind.REGULAR,
                    title = if (meta.format == AnimeFormat.MOVIE && epNum == 1) meta.displayTitle else "Episode $epNum",
                    synopsis = if (epNum == 1 && meta.format == AnimeFormat.MOVIE) meta.synopsis else null,
                    thumbnail = fallbackBackdrop,
                    durationSeconds = fallbackDuration,
                )
            }
        }
        return merged
    }

    private fun toMergedEpisode(
        base: EpisodeMeta,
        overlay: EpisodeMeta?,
        watchHistory: WatchHistoryEntity?,
        isDubAvailable: Boolean = false,
        meta: AnimeMeta? = null,
        nowEpochMs: Long = System.currentTimeMillis(),
    ): MergedEpisode {
        val (isReleased, releaseNote) = EpisodeReleaseEvaluator.computeReleaseStatus(base, meta, nowEpochMs)
        val resolvedFillerStatus = EpisodeReleaseEvaluator.resolveFillerStatus(base, overlay)
        val resolvedIsFiller = base.isFiller ||
            (overlay?.isFiller == true) ||
            resolvedFillerStatus == FillerStatus.FILLER
        val resolvedIsRecap = base.isRecap ||
            (overlay?.isRecap == true) ||
            resolvedFillerStatus == FillerStatus.RECAP ||
            base.kind == EpisodeKind.RECAP

        val isWatched = watchHistory != null && (
            base.number < watchHistory.episodeNumber ||
                (base.number == watchHistory.episodeNumber && watchHistory.completed)
            )
        val isCurrentInProgress = watchHistory != null &&
            !watchHistory.completed &&
            base.number == watchHistory.episodeNumber &&
            watchHistory.positionMs > 0L

        return MergedEpisode(
            id = base.id,
            number = base.number,
            absoluteNumber = base.absoluteNumber,
            seasonNumber = base.seasonNumber,
            seasonName = base.seasonName,
            seasonEpisodeNumber = base.seasonEpisodeNumber,
            kind = base.kind,
            title = base.title,
            localizedTitles = base.localizedTitles,
            synopsis = base.synopsis,
            thumbnail = base.thumbnail,
            airDate = base.airDate,
            airDateUtc = base.airDateUtc,
            durationSeconds = base.durationSeconds,
            rating = base.rating,
            isFiller = resolvedIsFiller,
            isRecap = resolvedIsRecap,
            fillerStatus = resolvedFillerStatus,
            skipMarkers = base.skipMarkers,
            externalIds = base.externalIds,
            watchPositionMs = if (isCurrentInProgress) watchHistory.positionMs else 0L,
            watchDurationMs = if (isCurrentInProgress) watchHistory.durationMs else 0L,
            isWatched = isWatched,
            isInProgress = isCurrentInProgress,
            isDubAvailable = isDubAvailable,
            isReleased = isReleased,
            releaseNote = releaseNote,
        )
    }

    private fun groupEpisodesByStoryArc(episodes: List<MergedEpisode>): List<EpisodePage> {
        if (episodes.isEmpty()) return emptyList()
        val groups = mutableListOf<Pair<String, MutableList<MergedEpisode>>>()
        var currentKey: String? = null
        var currentList: MutableList<MergedEpisode>? = null

        for (ep in episodes) {
            val arcLabel = ep.seasonName?.trim()?.takeIf { it.isNotEmpty() }
                ?: ep.seasonNumber?.let { "Season $it" }
                ?: "Other Episodes"
            if (currentKey == arcLabel && currentList != null) {
                currentList.add(ep)
            } else {
                currentKey = arcLabel
                val fresh = mutableListOf(ep)
                currentList = fresh
                groups.add(arcLabel to fresh)
            }
        }

        return groups.mapIndexed { index, (arcName, chunk) ->
            val startEp = chunk.first().number
            val endEp = chunk.last().number
            val rangeSuffix = if (startEp == endEp) " ($startEp)" else " ($startEp–$endEp)"
            EpisodePage(
                range = EpisodeRange(
                    index = index,
                    startEpisode = startEp,
                    endEpisode = endEp,
                    label = if (arcName.endsWith(")")) arcName else "$arcName$rangeSuffix",
                    count = chunk.size,
                ),
                episodes = chunk,
            )
        }
    }

    companion object {
        const val DEFAULT_RANGE_SIZE = 50
        private const val MAX_SYNTHETIC_EPISODES = 2_500
    }
}
