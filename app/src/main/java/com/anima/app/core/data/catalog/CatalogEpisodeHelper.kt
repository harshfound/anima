package com.anima.app.core.data

import com.anima.app.core.engine.AddonRepository
import com.anima.app.core.model.AddonResource
import com.anima.app.core.model.CanonicalIds
import com.anima.app.core.model.DiagnosticEvent
import com.anima.app.core.model.EpisodeGuide
import com.anima.app.core.model.EpisodeGuideResult
import com.anima.app.core.model.EpisodeMeta
import com.anima.app.core.model.FillerStatus
import com.anima.app.core.model.ResourceEnvelope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

internal object CatalogEpisodeHelper {
    const val ANIMEFILLER_ADDON_ID = "animefiller"
    private const val ANIZIP_ADDON_ID = "anizip"
    private const val KITSU_ADDON_ID = "kitsu"

    /**
     * Tier 1 (AniZip) + Tier 2 (Kitsu) episode guide resolution with additive gap-filling.
     */
    suspend fun fetchBaseEpisodeGuide(
        addonRepository: AddonRepository,
        ids: CanonicalIds,
    ): ResourceEnvelope<EpisodeGuide>? {
        val enabled = addonRepository.getEnabledAddons(AddonResource.EPISODES)
            .filter { it.id != ANIMEFILLER_ADDON_ID }
        if (enabled.isEmpty()) return null

        val aniZipAddon = enabled.firstOrNull { it.id == ANIZIP_ADDON_ID }
        val kitsuAddon = enabled.firstOrNull { it.id == KITSU_ADDON_ID }
        val others = enabled.filter { it.id != ANIZIP_ADDON_ID && it.id != KITSU_ADDON_ID && it.matchesId(ids.primary) }

        val fetchOrder = listOfNotNull(aniZipAddon, kitsuAddon) + others
        val results = coroutineScope {
            fetchOrder.map { candidate ->
                async {
                    candidate.id to fetchSingleEpisodeAddon(addonRepository, candidate.id, ids)
                }
            }.awaitAll()
        }

        val diagnostics = mutableListOf<DiagnosticEvent>()
        val guidesByAddon = LinkedHashMap<String, EpisodeGuide>()
        for ((addonId, env) in results) {
            if (env != null) {
                diagnostics += env.diagnostics
                if (env.data.episodes.isNotEmpty() || env.data.specials.isNotEmpty()) {
                    guidesByAddon[addonId] = env.data
                }
            }
        }

        val aniZipGuide = guidesByAddon[ANIZIP_ADDON_ID]
        val kitsuGuide = guidesByAddon[KITSU_ADDON_ID]
        val fallbackGuide = guidesByAddon.values.firstOrNull()

        val merged = mergeTieredEpisodeGuides(
            primary = aniZipGuide ?: fallbackGuide,
            secondary = kitsuGuide,
            ids = ids,
        ) ?: return results.firstNotNullOfOrNull { it.second }?.copy(diagnostics = diagnostics)

        return ResourceEnvelope(data = merged, diagnostics = diagnostics)
    }

    /**
     * Merges Tier 1 ([primary] = AniZip) with Tier 2 ([secondary] = Kitsu).
     */
    fun mergeTieredEpisodeGuides(
        primary: EpisodeGuide?,
        secondary: EpisodeGuide?,
        ids: CanonicalIds,
    ): EpisodeGuide? {
        if (primary == null && secondary == null) return null
        if (primary == null) return secondary
        if (secondary == null || secondary === primary) return primary

        val secondaryByNum = secondary.episodes.associateBy { it.number }
        val mergedEpisodes = LinkedHashMap<Int, EpisodeMeta>(primary.episodes.size + secondary.episodes.size)

        for (ep in primary.episodes) {
            val patch = secondaryByNum[ep.number]
            mergedEpisodes[ep.number] = if (patch == null) {
                ep
            } else {
                val primaryTitle = ep.title?.trim()
                val isPlaceholderTitle = primaryTitle.isNullOrEmpty() ||
                    primaryTitle.equals("Episode ${ep.number}", ignoreCase = true) ||
                    primaryTitle.equals("Ep ${ep.number}", ignoreCase = true)
                val resolvedTitle = if (isPlaceholderTitle) {
                    patch.title?.takeIf { it.isNotBlank() } ?: ep.title
                } else {
                    ep.title
                }
                ep.copy(
                    title = resolvedTitle,
                    synopsis = ep.synopsis?.takeIf { it.isNotBlank() } ?: patch.synopsis,
                    thumbnail = ep.thumbnail?.takeIf { it.isNotBlank() } ?: patch.thumbnail,
                    durationSeconds = ep.durationSeconds?.takeIf { it > 0 } ?: patch.durationSeconds,
                    airDate = ep.airDate?.takeIf { it.isNotBlank() } ?: patch.airDate,
                    airDateUtc = ep.airDateUtc?.takeIf { it.isNotBlank() } ?: patch.airDateUtc,
                )
            }
        }

        for (ep in secondary.episodes) {
            if (!mergedEpisodes.containsKey(ep.number)) {
                mergedEpisodes[ep.number] = ep
            }
        }

        val sortedEpisodes = mergedEpisodes.values.sortedBy { it.number }
        val mergedSpecials = primary.specials.ifEmpty { secondary.specials }
        return EpisodeGuide(
            animeId = primary.animeId.ifBlank { ids.primary },
            ids = CanonicalIdHelper.merge(ids, CanonicalIdHelper.merge(primary.ids, secondary.ids)),
            totalRegular = sortedEpisodes.size,
            totalSpecials = mergedSpecials.size,
            episodes = sortedEpisodes,
            specials = mergedSpecials,
        )
    }

    private suspend fun fetchSingleEpisodeAddon(
        addonRepository: AddonRepository,
        addonId: String,
        ids: CanonicalIds,
    ): ResourceEnvelope<EpisodeGuide>? = try {
        addonRepository.getEpisodes(
            id = ids.primary,
            ids = ids,
            includeSpecials = true,
            includeFillerTags = false,
            addonId = addonId,
        )
    } catch (ce: CancellationException) {
        if (ce is TimeoutCancellationException) null else throw ce
    } catch (_: Throwable) {
        null
    }

    suspend fun isAnimeFillerEnabled(addonRepository: AddonRepository): Boolean =
        addonRepository.getEnabledAddons(AddonResource.EPISODES)
            .any { it.id == ANIMEFILLER_ADDON_ID }

    fun mergeAdditiveFillerIntoEpisodeGuide(
        baseGuide: EpisodeGuide,
        fillerGuide: EpisodeGuide,
    ): EpisodeGuide {
        val byNum = fillerGuide.episodes.associateBy { it.number }
        val byAbs = fillerGuide.episodes.mapNotNull { ep -> ep.absoluteNumber?.let { it to ep } }.toMap()
        val updatedEpisodes = baseGuide.episodes.map { ep ->
            val filler = byNum[ep.number] ?: ep.absoluteNumber?.let { byAbs[it] }
            if (filler == null) {
                ep
            } else {
                val status = filler.fillerStatus?.takeIf { it != FillerStatus.UNKNOWN }
                    ?: ep.fillerStatus
                    ?: when {
                        filler.isFiller -> FillerStatus.FILLER
                        filler.isRecap -> FillerStatus.RECAP
                        else -> FillerStatus.UNKNOWN
                    }
                ep.copy(
                    isFiller = ep.isFiller || filler.isFiller || status == FillerStatus.FILLER,
                    isRecap = ep.isRecap || filler.isRecap || status == FillerStatus.RECAP,
                    fillerStatus = status,
                )
            }
        }
        return baseGuide.copy(episodes = updatedEpisodes)
    }

    fun attachWatchHistory(
        guide: EpisodeGuideResult,
        watchHistory: WatchHistoryEntity?,
    ): EpisodeGuideResult {
        if (guide.regularEpisodes.isEmpty()) return guide
        val updatedRegular = guide.regularEpisodes.map { ep ->
            val isWatched = watchHistory != null && (
                ep.number < watchHistory.episodeNumber ||
                    (ep.number == watchHistory.episodeNumber && watchHistory.completed)
                )
            val isCurrentInProgress = watchHistory != null &&
                !watchHistory.completed &&
                ep.number == watchHistory.episodeNumber &&
                watchHistory.positionMs > 0L
            ep.copy(
                isWatched = isWatched,
                isInProgress = isCurrentInProgress,
                watchPositionMs = if (isCurrentInProgress) watchHistory.positionMs else 0L,
                watchDurationMs = if (isCurrentInProgress) watchHistory.durationMs else 0L,
            )
        }
        val updatedPages = guide.pages.map { page ->
            page.copy(
                episodes = page.episodes.map { old ->
                    updatedRegular.firstOrNull { it.number == old.number && it.id == old.id } ?: old
                },
            )
        }
        val resumeEpisode = watchHistory?.let { history ->
            when {
                !history.completed -> history.episodeNumber
                else -> updatedRegular.firstOrNull { it.number == history.episodeNumber + 1 }?.number
                    ?: history.episodeNumber
            }
        }
        val resumePositionMs = watchHistory
            ?.takeIf { !it.completed && it.episodeNumber == resumeEpisode }
            ?.positionMs
            ?: 0L

        return guide.copy(
            regularEpisodes = updatedRegular,
            pages = updatedPages,
            resumeEpisodeNumber = resumeEpisode,
            resumePositionMs = resumePositionMs,
        )
    }
}
