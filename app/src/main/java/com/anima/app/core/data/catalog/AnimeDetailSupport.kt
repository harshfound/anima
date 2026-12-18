package com.anima.app.core.data

import com.anima.app.core.common.suspendRunCatching
import com.anima.app.core.engine.AddonRepository
import com.anima.app.core.model.AnimeMeta
import com.anima.app.core.model.AnimeStatus
import com.anima.app.core.model.CanonicalIds
import com.anima.app.core.model.ComposedAnimeDetail
import com.anima.app.core.model.RelationType
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json

/**
 * Shared artwork, dub decoration, episode-guide dub attachment, and season-chain helpers
 * extracted from [AnimeDetailService] to keep each file focused and concise.
 */
class AnimeDetailSupport(
    private val addonRepository: AddonRepository,
    private val catalogCacheDao: CatalogCacheDao,
    private val watchlistDao: WatchlistDao,
    private val hdArtworkResolver: HdArtworkResolver?,
    private val dubInfoRepository: DubInfoRepository?,
    private val json: Json,
    private val ioDispatcher: CoroutineDispatcher,
    private val clockMs: () -> Long,
) {
    suspend fun findWatchlistSeedMeta(canonical: CanonicalIds): AnimeMeta? =
        watchlistDao.findByCanonicalIds(
            primaryId = canonical.primary,
            anilistId = canonical.anilist,
            malId = canonical.mal,
            kitsuId = canonical.kitsu,
        )?.let { wl ->
            AnimeMeta(
                id = wl.primaryId,
                ids = canonical,
                title = wl.title,
                poster = wl.posterUrl,
                episodeCount = wl.totalEpisodes,
            )
        }

    suspend fun enrichMetaWithArtworkAndDub(
        meta: AnimeMeta,
        finalIds: CanonicalIds,
        forceRefresh: Boolean,
    ): AnimeMeta {
        val baseMeta = meta.copy(ids = finalIds)
        val enriched = hdArtworkResolver?.enrichMeta(baseMeta, forceRefresh = forceRefresh)
            ?: CanonicalIdHelper.enrichWithMetahubLogo(baseMeta, finalIds)
        return applyDubFlagToMeta(enriched)
    }

    fun applyDubFlagToMeta(meta: AnimeMeta): AnimeMeta {
        val repo = dubInfoRepository ?: return meta
        val dubbed = repo.isCatalogDubbed(meta.ids, meta.id)
        return if (meta.hasDub == dubbed) meta else meta.copy(hasDub = dubbed)
    }

    fun episodeDubPredicate(ids: CanonicalIds, status: AnimeStatus?): (Int) -> Boolean =
        { ep -> dubInfoRepository?.isEpisodeDubbed(ids, status, ep, ids.primary) == true }

    fun decorateDetailWithHistoryAndDub(
        detail: ComposedAnimeDetail,
        history: WatchHistoryEntity?,
    ): ComposedAnimeDetail {
        val updatedMeta = applyDubFlagToMeta(detail.meta)
        val withHistory = CatalogEpisodeHelper.attachWatchHistory(detail.episodeGuide, history)
        val dubPredicate = episodeDubPredicate(detail.ids, updatedMeta.status)
        val withDub = withHistory.copy(
            regularEpisodes = withHistory.regularEpisodes.map { ep ->
                val dubbed = dubPredicate(ep.number)
                if (ep.isDubAvailable == dubbed) ep else ep.copy(isDubAvailable = dubbed)
            },
            specialEpisodes = withHistory.specialEpisodes.map { ep ->
                val dubbed = dubPredicate(ep.number)
                if (ep.isDubAvailable == dubbed) ep else ep.copy(isDubAvailable = dubbed)
            },
        )
        return detail.copy(meta = updatedMeta, episodeGuide = withDub)
    }

    suspend fun persistMetaAndGuide(
        initialPrimaryId: String,
        resolvedPrimaryId: String,
        meta: AnimeMeta?,
        guide: com.anima.app.core.model.EpisodeGuide?,
    ) {
        val now = clockMs()
        if (meta != null) {
            CatalogCacheHelper.writeMeta(catalogCacheDao, json, resolvedPrimaryId, meta, now)
            if (initialPrimaryId != resolvedPrimaryId) {
                CatalogCacheHelper.writeMeta(catalogCacheDao, json, initialPrimaryId, meta, now)
            }
        }
        if (guide != null) {
            CatalogCacheHelper.writeEpisodeGuide(catalogCacheDao, json, resolvedPrimaryId, guide, now)
            if (initialPrimaryId != resolvedPrimaryId) {
                CatalogCacheHelper.writeEpisodeGuide(catalogCacheDao, json, initialPrimaryId, guide, now)
            }
        }
    }

    suspend fun resolveSeasonChain(meta: AnimeMeta): List<SeasonGraphNode> = withContext(ioDispatcher) {
        val extras = LinkedHashMap<String, AnimeMeta>()
        val visitedIds = HashSet<String>().apply {
            add(meta.id)
            meta.ids.anilist?.let { add("anilist:$it") }
        }
        var frontier = meta.relations
            .filter {
                (it.relationType == RelationType.PREQUEL || it.relationType == RelationType.SEQUEL) &&
                    SeasonGraphBuilder.isMainStoryFormat(it.format)
            }
            .map { rel ->
                val relIds = CanonicalIdHelper.canonicalize(rel.id, rel.ids)
                relIds.primary to relIds
            }
            .distinctBy { it.first }

        var depth = 0
        while (frontier.isNotEmpty() && depth < MAX_SEASON_GRAPH_HOPS && extras.size < 24) {
            val toFetch = frontier.filterNot { (key, _) -> key in visitedIds }
            if (toFetch.isEmpty()) break
            toFetch.forEach { (key, _) -> visitedIds += key }

            val fetched = coroutineScope {
                toFetch.take(6).map { (key, canonicalIds) ->
                    async {
                        val cached = CatalogCacheHelper.readMeta(catalogCacheDao, json, key)
                        if (cached != null) {
                            key to cached
                        } else {
                            val remote = withTimeoutOrNull(2_500L) {
                                suspendRunCatching {
                                    addonRepository.getMeta(id = key, ids = canonicalIds).data
                                }.getOrNull()
                            }
                            if (remote != null) {
                                CatalogCacheHelper.writeMeta(catalogCacheDao, json, key, remote, clockMs())
                            }
                            key to remote
                        }
                    }
                }.awaitAll()
            }

            val nextFrontier = mutableListOf<Pair<String, CanonicalIds>>()
            for ((key, neighborMeta) in fetched) {
                if (neighborMeta == null) continue
                extras[key] = neighborMeta
                neighborMeta.relations.forEach { rel ->
                    if ((rel.relationType == RelationType.PREQUEL || rel.relationType == RelationType.SEQUEL) &&
                        SeasonGraphBuilder.isMainStoryFormat(rel.format)
                    ) {
                        val relIds = CanonicalIdHelper.canonicalize(rel.id, rel.ids)
                        if (relIds.primary !in visitedIds) {
                            nextFrontier += relIds.primary to relIds
                        }
                    }
                }
            }
            frontier = nextFrontier.distinctBy { it.first }
            depth++
        }

        SeasonGraphBuilder.buildChain(meta, extras)
    }

    companion object {
        private const val MAX_SEASON_GRAPH_HOPS = 4
    }
}
