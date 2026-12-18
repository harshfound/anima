package com.anima.app.core.data

import com.anima.app.core.common.suspendRunCatching
import com.anima.app.core.datastore.UserPreferencesStore
import com.anima.app.core.model.AnimeFormat
import com.anima.app.core.model.AnimeMeta
import com.anima.app.core.model.CanonicalIds
import com.anima.app.core.model.DubCatalogSnapshot
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.serialization.json.Json

/**
 * Composes enriched Continue Watching rails and synchronous seed metadata lookups
 * across watch history, Room SWR caches, cached HD artwork, and dub state.
 */
class CatalogRepository(
    private val watchHistoryDao: WatchHistoryDao,
    private val catalogCacheDao: CatalogCacheDao,
    private val seedCardCache: SeedCardCache,
    private val watchProgressRepository: WatchProgressRepository,
    private val hdArtworkResolver: HdArtworkResolver? = null,
    private val dubInfoRepository: DubInfoRepository? = null,
    private val json: Json = UserPreferencesStore.DefaultJson,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val clockMs: () -> Long = System::currentTimeMillis,
) {
    fun findSeedMeta(id: String): AnimeMeta? {
        if (id.isBlank()) return null
        val canonical = CanonicalIdHelper.canonicalize(id)
        return seedCardCache.findSeedMeta(id, canonical)
    }

    fun observeContinueWatchingItems(limit: Int = 20): Flow<List<ContinueWatchingItem>> {
        val historyFlow = watchHistoryDao.observeRecent(limit + 12)
        val dubFlow = dubInfoRepository?.snapshotFlow ?: flowOf(DubCatalogSnapshot())
        return combine(historyFlow, dubFlow) { entries, _ ->
            entries.mapNotNull { entry ->
                val canonical = CanonicalIdHelper.canonicalize(
                    entry.primaryId,
                    CanonicalIds(
                        primary = entry.primaryId,
                        anilist = entry.anilistId,
                        mal = entry.malId,
                        kitsu = entry.kitsuId,
                        imdb = entry.imdbId,
                    ),
                )
                val cachedMeta = suspendRunCatching {
                    CatalogCacheHelper.readMeta(catalogCacheDao, json, canonical.primary)
                }.getOrNull() ?: seedCardCache.findSeedMeta(entry.primaryId, canonical)
                val cachedGuide = suspendRunCatching {
                    CatalogCacheHelper.readEpisodeGuide(catalogCacheDao, json, canonical.primary)
                }.getOrNull()
                val cachedArtwork = hdArtworkResolver?.getCachedOnly(canonical)

                val totalEpisodes = cachedMeta?.episodeCount ?: cachedGuide?.totalRegular?.takeIf { it > 0 }
                val isMovie = cachedMeta?.format == AnimeFormat.MOVIE
                val isUpNext = entry.completed
                val targetEp = if (isUpNext) entry.episodeNumber + 1 else entry.episodeNumber

                if (!isUpNext && entry.positionMs <= 0L) return@mapNotNull null
                if (isUpNext) {
                    if (isMovie) return@mapNotNull null
                    val nextExistsInGuide = cachedGuide?.episodes?.any { it.number == targetEp }
                    val hasMoreByCount = totalEpisodes != null && targetEp <= totalEpisodes
                    if (nextExistsInGuide == false || (nextExistsInGuide == null && !hasMoreByCount)) {
                        return@mapNotNull null
                    }
                }

                val targetEpMeta = cachedGuide?.episodes?.firstOrNull { it.number == targetEp }
                val enrichedEntry = if (isUpNext && targetEpMeta?.title != null) {
                    entry.copy(episodeTitle = targetEpMeta.title)
                } else {
                    entry
                }
                val backdropUrl = cachedArtwork?.backdropUrl?.takeIf { it.isNotBlank() }
                    ?: cachedMeta?.banner?.takeIf { it.isNotBlank() }
                val hasDub = dubInfoRepository?.isCatalogDubbed(canonical, entry.primaryId) == true

                ContinueWatchingItem(
                    entry = enrichedEntry,
                    targetEpisodeNumber = targetEp,
                    isUpNext = isUpNext,
                    backdropUrl = backdropUrl,
                    episodeThumbnailUrl = targetEpMeta?.thumbnail?.takeIf { it.isNotBlank() },
                    totalEpisodes = totalEpisodes,
                    hasDub = hasDub,
                    score = cachedMeta?.score,
                )
            }.take(limit)
        }.flowOn(ioDispatcher)
    }

    suspend fun markContinueWatchingCompleted(item: ContinueWatchingItem) {
        val entry = item.entry
        val updated = entry.copy(
            episodeNumber = item.targetEpisodeNumber,
            positionMs = entry.durationMs.takeIf { it > 0L } ?: entry.positionMs,
            completed = true,
            updatedAtEpochMs = clockMs(),
        )
        watchProgressRepository.upsertWatchProgress(updated)
    }
}
