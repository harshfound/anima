package com.anima.app.core.data

import com.anima.app.core.common.suspendRunCatching
import com.anima.app.core.engine.AddonRepository
import com.anima.app.core.model.AnimeMeta
import com.anima.app.core.model.CanonicalIds
import com.anima.app.core.model.ComposedAnimeDetail
import com.anima.app.core.model.DiagnosticEvent
import com.anima.app.core.model.EpisodeGuide
import com.anima.app.core.model.ResourceEnvelope
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Collections

/**
 * Pure composition and one-shot detail assembly helpers extracted from [AnimeDetailService].
 */
internal class AnimeDetailComposer(
    private val addonRepository: AddonRepository,
    private val watchHistoryDao: WatchHistoryDao,
    private val episodeGuideMerger: EpisodeGuideMerger,
    private val support: AnimeDetailSupport,
    private val ioDispatcher: CoroutineDispatcher,
) {
    fun buildDetailSnapshot(
        ids: CanonicalIds,
        meta: AnimeMeta,
        baseGuide: EpisodeGuide?,
        fillerGuide: EpisodeGuide?,
        watchHistory: WatchHistoryEntity?,
        diagnostics: List<DiagnosticEvent> = emptyList(),
    ): ComposedAnimeDetail {
        val mergedGuide = episodeGuideMerger.merge(
            ids = ids,
            baseGuide = baseGuide,
            fillerGuide = fillerGuide,
            meta = meta,
            watchHistory = watchHistory,
            isEpisodeDubbed = support.episodeDubPredicate(ids, meta.status),
        )
        return ComposedAnimeDetail(
            primaryId = ids.primary,
            ids = ids,
            meta = meta,
            episodeGuide = mergedGuide,
            identity = meta.toIdentity(),
            diagnostics = diagnostics,
        )
    }

    suspend fun findWatchHistory(ids: CanonicalIds): WatchHistoryEntity? =
        watchHistoryDao.findByCanonicalIds(
            primaryId = ids.primary,
            anilistId = ids.anilist,
            malId = ids.mal,
            kitsuId = ids.kitsu,
        )

    suspend fun fetchFillerOverlay(
        ids: CanonicalIds,
        animeTitle: String?,
    ): ResourceEnvelope<EpisodeGuide>? = withTimeoutOrNull(FILLER_OVERLAY_TIMEOUT_MS) {
        suspendRunCatching {
            addonRepository.getEpisodes(
                id = ids.primary,
                ids = ids,
                includeSpecials = false,
                includeFillerTags = true,
                animeTitle = animeTitle,
                addonId = ANIMEFILLER_ADDON_ID,
            )
        }.getOrNull()
    }

    suspend fun composeAnimeDetail(
        id: String,
        initialIds: CanonicalIds? = null,
        awaitFillerOverlay: Boolean = true,
    ): ComposedAnimeDetail? = withContext(ioDispatcher) {
        val initialCanonical = CanonicalIdHelper.canonicalize(id, initialIds)
        val diagnostics = Collections.synchronizedList(mutableListOf<DiagnosticEvent>())

        val mappingsEnv = suspendRunCatching {
            addonRepository.resolveMappings(id = initialCanonical.primary, ids = initialCanonical)
        }.getOrNull()
        mappingsEnv?.let { diagnostics.addAll(it.diagnostics) }
        val reconciledIds = CanonicalIdHelper.merge(initialCanonical, mappingsEnv?.data)

        val (metaEnv, baseGuideEnv) = coroutineScope {
            val metaDeferred = async {
                suspendRunCatching {
                    addonRepository.getMeta(id = reconciledIds.primary, ids = reconciledIds)
                }.getOrNull()
            }
            val guideDeferred = async {
                CatalogEpisodeHelper.fetchBaseEpisodeGuide(addonRepository, reconciledIds)
            }
            metaDeferred.await() to guideDeferred.await()
        }
        metaEnv?.let { diagnostics.addAll(it.diagnostics) }
        baseGuideEnv?.let { diagnostics.addAll(it.diagnostics) }

        val rawMeta = metaEnv?.data ?: return@withContext null
        val finalIds = CanonicalIdHelper.merge(reconciledIds, rawMeta.ids)
        val hydratedMeta = support.enrichMetaWithArtworkAndDub(rawMeta, finalIds, forceRefresh = false)
        val resolvedFinalIds = hydratedMeta.ids
        val baseGuide = baseGuideEnv?.data

        val fillerEnv = if (awaitFillerOverlay && CatalogEpisodeHelper.isAnimeFillerEnabled(addonRepository)) {
            fetchFillerOverlay(resolvedFinalIds, hydratedMeta.displayTitle)
        } else {
            null
        }
        fillerEnv?.let { diagnostics.addAll(it.diagnostics) }
        val fillerGuide = fillerEnv?.data?.takeIf { it.episodes.isNotEmpty() }

        val persistedGuide = when {
            baseGuide != null && fillerGuide != null ->
                CatalogEpisodeHelper.mergeAdditiveFillerIntoEpisodeGuide(baseGuide, fillerGuide)
            else -> baseGuide
        }
        support.persistMetaAndGuide(
            initialPrimaryId = initialCanonical.primary,
            resolvedPrimaryId = resolvedFinalIds.primary,
            meta = hydratedMeta,
            guide = persistedGuide,
        )

        buildDetailSnapshot(
            ids = resolvedFinalIds,
            meta = hydratedMeta,
            baseGuide = baseGuide,
            fillerGuide = fillerGuide,
            watchHistory = findWatchHistory(resolvedFinalIds),
            diagnostics = diagnostics.toList(),
        )
    }

    companion object {
        const val ANIMEFILLER_ADDON_ID = "animefiller"
        private const val FILLER_OVERLAY_TIMEOUT_MS = 3_500L
    }
}
