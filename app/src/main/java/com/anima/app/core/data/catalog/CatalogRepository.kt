package com.anima.app.core.data

import com.anima.app.core.datastore.UserPreferencesStore
import com.anima.app.core.engine.AddonRepository
import com.anima.app.core.model.AnimeCard
import com.anima.app.core.model.AnimeFormat
import com.anima.app.core.model.AnimeIdentity
import com.anima.app.core.model.AnimeMeta
import com.anima.app.core.model.CanonicalIds
import com.anima.app.core.model.CatalogFilter
import com.anima.app.core.model.CatalogPage
import com.anima.app.core.model.ResourceEnvelope
import com.anima.app.core.model.SchedulePage
import com.anima.app.core.common.suspendRunCatching
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json

/**
 * Unified Discovery & User Persistence facade coordinating catalog discovery,
 * anime detail composition, airing schedules, watch history, watchlist, and playback preferences.
 */
class CatalogRepository(
    addonRepository: AddonRepository,
    watchHistoryDao: WatchHistoryDao,
    watchlistDao: WatchlistDao,
    playbackPrefsDao: AnimePlaybackPrefsDao,
    catalogCacheDao: CatalogCacheDao,
    providerMappingDao: ProviderMappingDao,
    userPreferencesStore: UserPreferencesStore,
    episodeGuideMerger: EpisodeGuideMerger = EpisodeGuideMerger(),
    hdArtworkResolver: HdArtworkResolver? = null,
    dubInfoRepository: DubInfoRepository? = null,
    json: Json = UserPreferencesStore.DefaultJson,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    clockMs: () -> Long = System::currentTimeMillis,
) {
    private val watchHistoryDaoRef = watchHistoryDao
    private val catalogCacheDaoRef = catalogCacheDao
    private val hdArtworkResolverRef = hdArtworkResolver
    private val dubInfoRepositoryRef = dubInfoRepository
    private val jsonRef = json
    private val ioDispatcherRef = ioDispatcher
    private val clockMsRef = clockMs
    private val seedCardCache = SeedCardCache()

    private val homeCatalogService = HomeCatalogService(
        addonRepository = addonRepository,
        catalogCacheDao = catalogCacheDao,
        userPreferencesStore = userPreferencesStore,
        seedCardCache = seedCardCache,
        hdArtworkResolver = hdArtworkResolver,
        dubInfoRepository = dubInfoRepository,
        json = json,
        ioDispatcher = ioDispatcher,
        clockMs = clockMs,
    )

    private val searchService = CatalogSearchService(
        addonRepository = addonRepository,
        catalogCacheDao = catalogCacheDao,
        userPreferencesStore = userPreferencesStore,
        seedCardCache = seedCardCache,
        dubInfoRepository = dubInfoRepository,
        json = json,
        ioDispatcher = ioDispatcher,
        clockMs = clockMs,
    )

    private val detailSupport = AnimeDetailSupport(
        addonRepository = addonRepository,
        catalogCacheDao = catalogCacheDao,
        watchlistDao = watchlistDao,
        hdArtworkResolver = hdArtworkResolver,
        dubInfoRepository = dubInfoRepository,
        json = json,
        ioDispatcher = ioDispatcher,
        clockMs = clockMs,
    )

    private val detailService = AnimeDetailService(
        addonRepository = addonRepository,
        watchHistoryDao = watchHistoryDao,
        catalogCacheDao = catalogCacheDao,
        episodeGuideMerger = episodeGuideMerger,
        dubInfoRepository = dubInfoRepository,
        seedCardCache = seedCardCache,
        support = detailSupport,
        json = json,
        ioDispatcher = ioDispatcher,
        clockMs = clockMs,
    )

    private val watchProgressRepository = WatchProgressRepository(
        watchHistoryDao = watchHistoryDao,
        watchlistDao = watchlistDao,
        playbackPrefsDao = playbackPrefsDao,
        providerMappingDao = providerMappingDao,
        clockMs = clockMs,
    )

    fun observeHomeFeeds(
        forceRefresh: Boolean = false,
        limitPerRail: Int = DEFAULT_HOME_RAIL_LIMIT,
    ): Flow<SwrResource<HomeFeeds>> =
        homeCatalogService.observeHomeFeeds(forceRefresh, limitPerRail)

    fun observeCatalogPage(
        catalogId: String,
        page: Int = 1,
        limit: Int = 20,
        filter: CatalogFilter = CatalogFilter(),
        addonId: String? = null,
    ): Flow<SwrResource<CatalogPage>> =
        searchService.observeCatalogPage(catalogId, page, limit, filter, addonId)

    suspend fun getCatalogPage(
        catalogId: String,
        page: Int = 1,
        limit: Int = 20,
        filter: CatalogFilter = CatalogFilter(),
        addonId: String? = null,
    ): ResourceEnvelope<CatalogPage> =
        searchService.getCatalogPage(catalogId, page, limit, filter, addonId)

    suspend fun searchAnime(
        filter: CatalogSearchFilter,
        addonId: String? = null,
    ): ResourceEnvelope<CatalogPage> =
        searchService.searchAnime(filter, addonId)

    suspend fun getRecentSearches(): List<String> =
        searchService.getRecentSearches()

    suspend fun saveRecentSearches(items: List<String>) =
        searchService.saveRecentSearches(items)

    fun observeAiringSchedule(
        startUnix: Long? = null,
        endUnix: Long? = null,
        page: Int = 1,
        limit: Int = 50,
        forceRefresh: Boolean = false,
    ): Flow<SwrResource<SchedulePage>> =
        searchService.observeAiringSchedule(startUnix, endUnix, page, limit, forceRefresh)

    fun observeAnimeDetail(
        id: String,
        initialIds: CanonicalIds? = null,
        forceRefresh: Boolean = false,
    ): Flow<SwrResource<ComposedAnimeDetail>> =
        detailService.observeAnimeDetail(id, initialIds, forceRefresh)

    suspend fun composeAnimeDetail(
        id: String,
        initialIds: CanonicalIds? = null,
        awaitFillerOverlay: Boolean = true,
    ): ComposedAnimeDetail? =
        detailService.composeAnimeDetail(id, initialIds, awaitFillerOverlay)

    fun observeEpisodeGuide(
        id: String,
        ids: CanonicalIds? = null,
    ): Flow<EpisodeGuideResult> =
        detailService.observeEpisodeGuide(id, ids)

    suspend fun prefetchAnime(
        id: String,
        ids: CanonicalIds? = null,
    ): ComposedAnimeDetail? =
        detailService.prefetchAnime(id, ids)

    suspend fun resolveSeasonChain(meta: AnimeMeta): List<SeasonGraphNode> =
        detailService.resolveSeasonChain(meta)

    fun buildAnimeIdentity(
        meta: AnimeMeta,
        reconciledIds: CanonicalIds? = null,
    ): AnimeIdentity =
        watchProgressRepository.buildAnimeIdentity(meta, reconciledIds)

    fun findSeedMeta(id: String): AnimeMeta? {
        if (id.isBlank()) return null
        val canonical = CanonicalIdHelper.canonicalize(id)
        return seedCardCache.findSeedMeta(id, canonical)
    }

    fun observeContinueWatching(limit: Int = 20): Flow<List<WatchHistoryEntity>> =
        watchProgressRepository.observeContinueWatching(limit)

    fun observeContinueWatchingItems(limit: Int = 20): Flow<List<ContinueWatchingItem>> {
        val historyFlow = watchHistoryDaoRef.observeRecent(limit + 12)
        val dubFlow = dubInfoRepositoryRef?.snapshotFlow ?: flowOf(DubCatalogSnapshot())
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
                    CatalogCacheHelper.readMeta(catalogCacheDaoRef, jsonRef, canonical.primary)
                }.getOrNull() ?: seedCardCache.findSeedMeta(entry.primaryId, canonical)
                val cachedGuide = suspendRunCatching {
                    CatalogCacheHelper.readEpisodeGuide(catalogCacheDaoRef, jsonRef, canonical.primary)
                }.getOrNull()
                val cachedArtwork = hdArtworkResolverRef?.getCachedOnly(canonical)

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
                val hasDub = dubInfoRepositoryRef?.isCatalogDubbed(canonical, entry.primaryId) == true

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
        }.flowOn(ioDispatcherRef)
    }

    suspend fun markContinueWatchingCompleted(item: ContinueWatchingItem) {
        val entry = item.entry
        val updated = entry.copy(
            episodeNumber = item.targetEpisodeNumber,
            positionMs = entry.durationMs.takeIf { it > 0L } ?: entry.positionMs,
            completed = true,
            updatedAtEpochMs = clockMsRef(),
        )
        watchProgressRepository.upsertWatchProgress(updated)
    }

    fun observeWatchHistory(): Flow<List<WatchHistoryEntity>> =
        watchProgressRepository.observeWatchHistory()

    fun observeWatchHistoryForAnime(ids: CanonicalIds): Flow<WatchHistoryEntity?> =
        watchProgressRepository.observeWatchHistoryForAnime(ids)

    suspend fun getWatchHistoryForAnime(ids: CanonicalIds): WatchHistoryEntity? =
        watchProgressRepository.getWatchHistoryForAnime(ids)

    suspend fun upsertWatchProgress(entity: WatchHistoryEntity) =
        watchProgressRepository.upsertWatchProgress(entity)

    suspend fun clearWatchHistoryEntry(primaryId: String) =
        watchProgressRepository.clearWatchHistoryEntry(primaryId)

    suspend fun clearWatchHistory() =
        watchProgressRepository.clearWatchHistory()

    fun observeWatchlist(status: WatchlistStatus? = null): Flow<List<WatchlistEntity>> =
        watchProgressRepository.observeWatchlist(status)

    fun observeWatchlistEntry(ids: CanonicalIds): Flow<WatchlistEntity?> =
        watchProgressRepository.observeWatchlistEntry(ids)

    suspend fun getWatchlistEntry(ids: CanonicalIds): WatchlistEntity? =
        watchProgressRepository.getWatchlistEntry(ids)

    suspend fun upsertWatchlist(
        meta: AnimeMeta,
        status: WatchlistStatus,
        episodesWatched: Int? = null,
        ratingScore: Double? = null,
    ) = watchProgressRepository.upsertWatchlist(meta, status, episodesWatched, ratingScore)

    suspend fun upsertWatchlist(
        card: AnimeCard,
        status: WatchlistStatus,
        episodesWatched: Int = 0,
        ratingScore: Double? = null,
    ) = watchProgressRepository.upsertWatchlist(card, status, episodesWatched, ratingScore)

    suspend fun removeFromWatchlist(primaryId: String) =
        watchProgressRepository.removeFromWatchlist(primaryId)

    fun observeAnimePlaybackPrefs(ids: CanonicalIds): Flow<AnimePlaybackPrefsEntity?> =
        watchProgressRepository.observeAnimePlaybackPrefs(ids)

    suspend fun getAnimePlaybackPrefs(ids: CanonicalIds): AnimePlaybackPrefsEntity? =
        watchProgressRepository.getAnimePlaybackPrefs(ids)

    suspend fun saveAnimePlaybackPrefs(prefs: AnimePlaybackPrefsEntity) =
        watchProgressRepository.saveAnimePlaybackPrefs(prefs)

    suspend fun saveAnimePlaybackPrefs(
        ids: CanonicalIds,
        addonId: String? = null,
        server: String? = null,
        presentation: String? = null,
        audioLang: String? = null,
        subtitleLang: String? = null,
    ) = watchProgressRepository.saveAnimePlaybackPrefs(ids, addonId, server, presentation, audioLang, subtitleLang)

    suspend fun clearAnimePlaybackPrefs(primaryId: String) =
        watchProgressRepository.clearAnimePlaybackPrefs(primaryId)

    suspend fun getCachedProviderMapping(ids: CanonicalIds, addonId: String): ProviderMappingEntity? =
        watchProgressRepository.getCachedProviderMapping(ids, addonId)

    suspend fun saveProviderMapping(entity: ProviderMappingEntity) =
        watchProgressRepository.saveProviderMapping(entity)

    companion object {
        const val ANILIST_ADDON_ID = HomeCatalogService.ANILIST_ADDON_ID
        const val ANIMEFILLER_ADDON_ID = AnimeDetailService.ANIMEFILLER_ADDON_ID
        const val SEARCH_CATALOG_ID = CatalogSearchService.SEARCH_CATALOG_ID
        const val DEFAULT_HOME_RAIL_LIMIT = 12
        const val MAX_HERO_SPOTLIGHT_ITEMS = HomeCatalogService.MAX_HERO_SPOTLIGHT_ITEMS
        val HOME_CATALOG_IDS = HomeCatalogService.HOME_CATALOG_IDS
    }
}
