package com.anima.app.core.data

import com.anima.app.core.common.suspendRunCatching
import com.anima.app.core.engine.AddonRepository
import com.anima.app.core.model.AnimeMeta
import com.anima.app.core.model.CanonicalIds
import com.anima.app.core.model.ComposedAnimeDetail
import com.anima.app.core.model.DiagnosticEvent
import com.anima.app.core.model.DubCatalogSnapshot
import com.anima.app.core.model.EpisodeGuideResult
import com.anima.app.core.model.SwrResource
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.serialization.json.Json
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap

/**
 * Coordinates anime detail SWR composition, parallel meta/guide loading, non-blocking
 * animefiller overlay, episode guide observation, and deduplicated hover/scroll prefetching.
 */
class AnimeDetailService(
    private val addonRepository: AddonRepository,
    private val watchHistoryDao: WatchHistoryDao,
    private val catalogCacheDao: CatalogCacheDao,
    private val episodeGuideMerger: EpisodeGuideMerger,
    private val dubInfoRepository: DubInfoRepository?,
    private val seedCardCache: SeedCardCache,
    private val support: AnimeDetailSupport,
    private val json: Json,
    private val ioDispatcher: CoroutineDispatcher,
    private val clockMs: () -> Long,
) {
    private val inFlightPrefetches = ConcurrentHashMap<String, Deferred<ComposedAnimeDetail?>>()
    private val composer = AnimeDetailComposer(
        addonRepository = addonRepository,
        watchHistoryDao = watchHistoryDao,
        episodeGuideMerger = episodeGuideMerger,
        support = support,
        ioDispatcher = ioDispatcher,
    )

    fun observeAnimeDetail(
        id: String,
        initialIds: CanonicalIds? = null,
        forceRefresh: Boolean = false,
    ): Flow<SwrResource<ComposedAnimeDetail>> {
        val initialCanonical = CanonicalIdHelper.canonicalize(id, initialIds)
        val networkFlow = flow<SwrResource<ComposedAnimeDetail>> {
            val cachedMeta = CatalogCacheHelper.readMeta(catalogCacheDao, json, initialCanonical.primary)
            val cachedGuide = CatalogCacheHelper.readEpisodeGuide(catalogCacheDao, json, initialCanonical.primary)
            val cachedHistory = composer.findWatchHistory(initialCanonical)
            val seedMeta = cachedMeta
                ?: seedCardCache.findSeedMeta(id, initialCanonical)
                ?: support.findWatchlistSeedMeta(initialCanonical)

            if (seedMeta != null) {
                val hydratedCached = support.applyDubFlagToMeta(
                    CanonicalIdHelper.enrichWithMetahubLogo(seedMeta, initialCanonical),
                )
                emit(
                    SwrResource(
                        data = composer.buildDetailSnapshot(
                            ids = hydratedCached.ids,
                            meta = hydratedCached,
                            baseGuide = cachedGuide,
                            fillerGuide = null,
                            watchHistory = cachedHistory,
                        ),
                        isFromCache = cachedMeta != null,
                        isRefreshing = true,
                    ),
                )
            } else {
                emit(SwrResource(data = null, isFromCache = false, isRefreshing = true))
            }

            val diagnostics = Collections.synchronizedList(mutableListOf<DiagnosticEvent>())
            val (mappingsEnv, metaEnv, baseGuideEnv) = coroutineScope {
                val metaDeferred = async {
                    suspendRunCatching {
                        addonRepository.getMeta(id = initialCanonical.primary, ids = initialCanonical)
                    }.getOrNull()
                }
                val mappingsAndGuideDeferred = async {
                    val mapEnv = suspendRunCatching {
                        addonRepository.resolveMappings(id = initialCanonical.primary, ids = initialCanonical)
                    }.getOrNull()
                    val recIds = CanonicalIdHelper.merge(initialCanonical, mapEnv?.data)
                    val guideEnv = suspendRunCatching {
                        CatalogEpisodeHelper.fetchBaseEpisodeGuide(addonRepository, recIds)
                    }.getOrNull()
                    mapEnv to guideEnv
                }

                val resolvedMeta = metaDeferred.await()
                if (resolvedMeta?.data != null) {
                    val quickIds = CanonicalIdHelper.merge(initialCanonical, resolvedMeta.data.ids)
                    val preservedBanner = seedMeta?.banner?.takeIf {
                        it.isNotBlank() && !it.contains("/anime/banner/", ignoreCase = true)
                    }
                    val stabilizedRaw = resolvedMeta.data.copy(
                        poster = seedMeta?.poster?.takeIf { it.isNotBlank() } ?: resolvedMeta.data.poster,
                        banner = preservedBanner ?: resolvedMeta.data.banner,
                        logoUrl = seedMeta?.logoUrl?.takeIf { it.isNotBlank() } ?: resolvedMeta.data.logoUrl,
                    )
                    val quickMeta = support.applyDubFlagToMeta(
                        CanonicalIdHelper.enrichWithMetahubLogo(stabilizedRaw, quickIds),
                    )
                    if (quickMeta.recommendations.isNotEmpty()) {
                        seedCardCache.putAll(quickMeta.recommendations)
                    }
                    emit(
                        SwrResource(
                            data = composer.buildDetailSnapshot(
                                ids = quickIds,
                                meta = quickMeta,
                                baseGuide = cachedGuide,
                                fillerGuide = null,
                                watchHistory = cachedHistory,
                            ),
                            isFromCache = false,
                            isRefreshing = true,
                        ),
                    )
                }

                val (mapEnv, guideEnv) = mappingsAndGuideDeferred.await()
                Triple(mapEnv, resolvedMeta, guideEnv)
            }
            mappingsEnv?.let { diagnostics.addAll(it.diagnostics) }
            metaEnv?.let { diagnostics.addAll(it.diagnostics) }
            baseGuideEnv?.let { diagnostics.addAll(it.diagnostics) }
            val reconciledIds = CanonicalIdHelper.merge(initialCanonical, mappingsEnv?.data)

            val rawMeta = metaEnv?.data ?: cachedMeta ?: seedMeta
            if (rawMeta == null) {
                emit(SwrResource(data = null, isFromCache = false, isRefreshing = false, diagnostics = diagnostics.toList()))
                return@flow
            }

            val finalIds = CanonicalIdHelper.merge(reconciledIds, rawMeta.ids)
            val hydratedMeta = support.enrichMetaWithArtworkAndDub(rawMeta, finalIds, forceRefresh)
            val resolvedFinalIds = hydratedMeta.ids
            val baseGuide = baseGuideEnv?.data ?: cachedGuide
            val latestHistory = composer.findWatchHistory(resolvedFinalIds)

            support.persistMetaAndGuide(
                initialPrimaryId = initialCanonical.primary,
                resolvedPrimaryId = resolvedFinalIds.primary,
                meta = hydratedMeta,
                guide = baseGuide,
            )

            val baseDetail = composer.buildDetailSnapshot(
                ids = resolvedFinalIds,
                meta = hydratedMeta,
                baseGuide = baseGuide,
                fillerGuide = null,
                watchHistory = latestHistory,
                diagnostics = diagnostics.toList(),
            )

            val shouldFetchFiller = CatalogEpisodeHelper.isAnimeFillerEnabled(addonRepository) &&
                (baseDetail.episodeGuide.regularEpisodes.isNotEmpty() || (hydratedMeta.episodeCount ?: 0) > 1)
            if (!shouldFetchFiller) {
                emit(SwrResource(data = baseDetail, isFromCache = false, isRefreshing = false, diagnostics = diagnostics.toList()))
                return@flow
            }

            emit(SwrResource(data = baseDetail, isFromCache = false, isRefreshing = true, diagnostics = diagnostics.toList()))

            val fillerEnv = composer.fetchFillerOverlay(resolvedFinalIds, hydratedMeta.displayTitle)
            fillerEnv?.let { diagnostics.addAll(it.diagnostics) }
            val fillerGuide = fillerEnv?.data?.takeIf { it.episodes.isNotEmpty() }
            val withFillerDetail = composer.buildDetailSnapshot(
                ids = resolvedFinalIds,
                meta = hydratedMeta,
                baseGuide = baseGuide,
                fillerGuide = fillerGuide,
                watchHistory = latestHistory,
                diagnostics = diagnostics.toList(),
            )
            if (fillerGuide != null && baseGuide != null) {
                val cachedOverlay = CatalogEpisodeHelper.mergeAdditiveFillerIntoEpisodeGuide(baseGuide, fillerGuide)
                support.persistMetaAndGuide(
                    initialPrimaryId = initialCanonical.primary,
                    resolvedPrimaryId = resolvedFinalIds.primary,
                    meta = null,
                    guide = cachedOverlay,
                )
            }

            emit(
                SwrResource(
                    data = withFillerDetail,
                    isFromCache = false,
                    isRefreshing = false,
                    diagnostics = diagnostics.toList(),
                ),
            )
        }

        val historyFlow = watchHistoryDao.observeForAnime(
            primaryId = initialCanonical.primary,
            anilistId = initialCanonical.anilist,
            malId = initialCanonical.mal,
            kitsuId = initialCanonical.kitsu,
        ).distinctUntilChanged()
        val dubFlow = dubInfoRepository?.snapshotFlow ?: flowOf(DubCatalogSnapshot())

        return combine(networkFlow, historyFlow, dubFlow) { resource, history, _ ->
            val currentDetail = resource.data ?: return@combine resource
            resource.copy(data = support.decorateDetailWithHistoryAndDub(currentDetail, history))
        }.flowOn(ioDispatcher)
    }

    suspend fun composeAnimeDetail(
        id: String,
        initialIds: CanonicalIds? = null,
        awaitFillerOverlay: Boolean = true,
    ): ComposedAnimeDetail? = composer.composeAnimeDetail(id, initialIds, awaitFillerOverlay)

    fun observeEpisodeGuide(
        id: String,
        ids: CanonicalIds? = null,
    ): Flow<EpisodeGuideResult> {
        val canonical = CanonicalIdHelper.canonicalize(id, ids)
        val guideFlow = flow {
            val cachedMeta = CatalogCacheHelper.readMeta(catalogCacheDao, json, canonical.primary)
            val cachedGuide = CatalogCacheHelper.readEpisodeGuide(catalogCacheDao, json, canonical.primary)
            if (cachedGuide != null || cachedMeta != null) {
                emit(Triple(canonical, cachedGuide, cachedMeta))
            }

            val mappingsEnv = suspendRunCatching {
                addonRepository.resolveMappings(id = canonical.primary, ids = canonical)
            }.getOrNull()
            val reconciled = CanonicalIdHelper.merge(canonical, mappingsEnv?.data)

            val baseEnv = CatalogEpisodeHelper.fetchBaseEpisodeGuide(addonRepository, reconciled)
            val baseGuide = baseEnv?.data ?: cachedGuide
            emit(Triple(reconciled, baseGuide, cachedMeta))

            if (CatalogEpisodeHelper.isAnimeFillerEnabled(addonRepository) &&
                baseGuide != null &&
                baseGuide.episodes.isNotEmpty()
            ) {
                val fillerGuide = composer.fetchFillerOverlay(reconciled, cachedMeta?.displayTitle)
                    ?.data
                    ?.takeIf { it.episodes.isNotEmpty() }
                if (fillerGuide != null) {
                    val combined = CatalogEpisodeHelper.mergeAdditiveFillerIntoEpisodeGuide(baseGuide, fillerGuide)
                    CatalogCacheHelper.writeEpisodeGuide(catalogCacheDao, json, reconciled.primary, combined, clockMs())
                    emit(Triple(reconciled, combined, cachedMeta))
                }
            }
        }

        val historyFlow = watchHistoryDao.observeForAnime(
            primaryId = canonical.primary,
            anilistId = canonical.anilist,
            malId = canonical.mal,
            kitsuId = canonical.kitsu,
        ).distinctUntilChanged()
        val dubFlow = dubInfoRepository?.snapshotFlow ?: flowOf(DubCatalogSnapshot())

        return combine(guideFlow, historyFlow, dubFlow) { (resolvedIds, guide, meta), history, _ ->
            episodeGuideMerger.merge(
                ids = resolvedIds,
                baseGuide = guide,
                fillerGuide = null,
                meta = meta,
                watchHistory = history,
                isEpisodeDubbed = support.episodeDubPredicate(resolvedIds, meta?.status),
            )
        }.flowOn(ioDispatcher)
    }

    suspend fun prefetchAnime(
        id: String,
        ids: CanonicalIds? = null,
    ): ComposedAnimeDetail? = coroutineScope {
        val canonical = CanonicalIdHelper.canonicalize(id, ids)
        val key = canonical.primary
        val existing = inFlightPrefetches[key]
        if (existing != null && existing.isActive) {
            return@coroutineScope existing.await()
        }
        val deferred = async(ioDispatcher) {
            try {
                composeAnimeDetail(
                    id = canonical.primary,
                    initialIds = canonical,
                    awaitFillerOverlay = false,
                )
            } finally {
                inFlightPrefetches.remove(key)
            }
        }
        inFlightPrefetches[key] = deferred
        deferred.await()
    }

    suspend fun resolveSeasonChain(meta: AnimeMeta): List<SeasonGraphNode> =
        support.resolveSeasonChain(meta)

    companion object {
        const val ANIMEFILLER_ADDON_ID = AnimeDetailComposer.ANIMEFILLER_ADDON_ID
    }
}
