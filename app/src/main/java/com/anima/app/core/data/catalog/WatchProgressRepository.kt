package com.anima.app.core.data

import androidx.compose.runtime.Immutable
import com.anima.app.core.model.AnimeCard
import com.anima.app.core.model.AnimeIdentity
import com.anima.app.core.model.AnimeMeta
import com.anima.app.core.model.CanonicalIds
import com.anima.app.core.model.WatchlistStatus
import kotlinx.coroutines.flow.Flow

@Immutable
data class ContinueWatchingItem(
    val entry: WatchHistoryEntity,
    val targetEpisodeNumber: Int = entry.episodeNumber,
    val isUpNext: Boolean = false,
    val backdropUrl: String? = null,
    val episodeThumbnailUrl: String? = null,
    val totalEpisodes: Int? = null,
    val hasDub: Boolean = false,
    val score: Double? = null,
) {
    val primaryId: String get() = entry.primaryId
    val title: String get() = entry.title
    val category: String get() = entry.category
    val artworkUrl: String?
        get() = episodeThumbnailUrl?.takeIf { it.isNotBlank() }
            ?: backdropUrl?.takeIf { it.isNotBlank() }
            ?: entry.posterUrl?.takeIf { it.isNotBlank() }
    val isLandscapeArtwork: Boolean
        get() = !episodeThumbnailUrl.isNullOrBlank() || !backdropUrl.isNullOrBlank()
    val progressFraction: Float
        get() = when {
            isUpNext -> 0f
            entry.durationMs > 0L -> (entry.positionMs.toFloat() / entry.durationMs.toFloat()).coerceIn(0f, 1f)
            entry.completed -> 1f
            entry.positionMs > 0L -> 0.05f
            else -> 0f
        }
}

/**
 * Coordinates user watch history, watchlist state, per-anime playback preferences,
 * and provider ID mapping persistence over Room DAOs.
 */
class WatchProgressRepository(
    private val watchHistoryDao: WatchHistoryDao,
    private val watchlistDao: WatchlistDao,
    private val playbackPrefsDao: AnimePlaybackPrefsDao,
    private val providerMappingDao: ProviderMappingDao,
    private val clockMs: () -> Long,
) {
    fun buildAnimeIdentity(
        meta: AnimeMeta,
        reconciledIds: CanonicalIds? = null,
    ): AnimeIdentity {
        val mergedIds = CanonicalIdHelper.merge(meta.ids, reconciledIds)
        return meta.copy(ids = mergedIds).toIdentity()
    }

    fun observeContinueWatching(limit: Int = 20): Flow<List<WatchHistoryEntity>> =
        watchHistoryDao.observeContinueWatching(limit)

    fun observeWatchHistory(): Flow<List<WatchHistoryEntity>> =
        watchHistoryDao.observeAll()

    fun observeWatchHistoryForAnime(ids: CanonicalIds): Flow<WatchHistoryEntity?> =
        watchHistoryDao.observeForAnime(
            primaryId = ids.primary,
            anilistId = ids.anilist,
            malId = ids.mal,
            kitsuId = ids.kitsu,
        )

    suspend fun getWatchHistoryForAnime(ids: CanonicalIds): WatchHistoryEntity? =
        watchHistoryDao.findByCanonicalIds(
            primaryId = ids.primary,
            anilistId = ids.anilist,
            malId = ids.mal,
            kitsuId = ids.kitsu,
        )

    suspend fun upsertWatchProgress(entity: WatchHistoryEntity) {
        val normalized = if (entity.updatedAtEpochMs > 0L) entity else entity.copy(updatedAtEpochMs = clockMs())
        watchHistoryDao.upsert(normalized)
    }

    suspend fun clearWatchHistoryEntry(primaryId: String) {
        watchHistoryDao.deleteByPrimaryId(primaryId)
    }

    suspend fun clearWatchHistory() {
        watchHistoryDao.clearAll()
    }

    fun observeWatchlist(status: WatchlistStatus? = null): Flow<List<WatchlistEntity>> =
        if (status == null) watchlistDao.observeAll() else watchlistDao.observeByStatus(status.wireValue)

    fun observeWatchlistEntry(ids: CanonicalIds): Flow<WatchlistEntity?> =
        watchlistDao.observeForAnime(
            primaryId = ids.primary,
            anilistId = ids.anilist,
            malId = ids.mal,
            kitsuId = ids.kitsu,
        )

    suspend fun getWatchlistEntry(ids: CanonicalIds): WatchlistEntity? =
        watchlistDao.findByCanonicalIds(
            primaryId = ids.primary,
            anilistId = ids.anilist,
            malId = ids.mal,
            kitsuId = ids.kitsu,
        )

    suspend fun upsertWatchlist(
        meta: AnimeMeta,
        status: WatchlistStatus,
        episodesWatched: Int? = null,
        ratingScore: Double? = null,
    ) {
        val canonical = CanonicalIdHelper.canonicalize(meta.id, meta.ids)
        val existing = getWatchlistEntry(canonical)
        val effectiveEpisodes = episodesWatched ?: when (status) {
            WatchlistStatus.COMPLETED -> meta.episodeCount ?: existing?.episodesWatched ?: 0
            else -> existing?.episodesWatched ?: 0
        }
        watchlistDao.upsert(
            WatchlistEntity(
                primaryId = canonical.primary,
                anilistId = canonical.anilist,
                malId = canonical.mal,
                kitsuId = canonical.kitsu,
                imdbId = canonical.imdb,
                title = meta.displayTitle,
                posterUrl = meta.poster,
                bannerUrl = meta.banner,
                format = meta.format.name,
                totalEpisodes = meta.episodeCount,
                status = status.wireValue,
                episodesWatched = effectiveEpisodes,
                ratingScore = ratingScore ?: existing?.ratingScore,
                updatedAtEpochMs = clockMs(),
            ),
        )
    }

    suspend fun upsertWatchlist(
        card: AnimeCard,
        status: WatchlistStatus,
        episodesWatched: Int = 0,
        ratingScore: Double? = null,
    ) {
        val canonical = CanonicalIdHelper.fromCard(card)
        val existing = getWatchlistEntry(canonical)
        watchlistDao.upsert(
            WatchlistEntity(
                primaryId = canonical.primary,
                anilistId = canonical.anilist,
                malId = canonical.mal,
                kitsuId = canonical.kitsu,
                imdbId = canonical.imdb,
                title = card.displayTitle,
                posterUrl = card.poster,
                bannerUrl = card.banner,
                format = card.format.name,
                totalEpisodes = card.episodeCount,
                status = status.wireValue,
                episodesWatched = episodesWatched,
                ratingScore = ratingScore ?: existing?.ratingScore,
                updatedAtEpochMs = clockMs(),
            ),
        )
    }

    suspend fun removeFromWatchlist(primaryId: String) {
        watchlistDao.deleteByPrimaryId(primaryId)
    }

    fun observeAnimePlaybackPrefs(ids: CanonicalIds): Flow<AnimePlaybackPrefsEntity?> =
        playbackPrefsDao.observeForAnime(
            primaryId = ids.primary,
            anilistId = ids.anilist,
            malId = ids.mal,
            kitsuId = ids.kitsu,
        )

    suspend fun getAnimePlaybackPrefs(ids: CanonicalIds): AnimePlaybackPrefsEntity? =
        playbackPrefsDao.findByCanonicalIds(
            primaryId = ids.primary,
            anilistId = ids.anilist,
            malId = ids.mal,
            kitsuId = ids.kitsu,
        )

    suspend fun saveAnimePlaybackPrefs(prefs: AnimePlaybackPrefsEntity) {
        val normalized = if (prefs.updatedAtEpochMs > 0L) prefs else prefs.copy(updatedAtEpochMs = clockMs())
        playbackPrefsDao.upsert(normalized)
    }

    suspend fun saveAnimePlaybackPrefs(
        ids: CanonicalIds,
        addonId: String? = null,
        server: String? = null,
        presentation: String? = null,
        audioLang: String? = null,
        subtitleLang: String? = null,
    ) {
        val canonical = CanonicalIdHelper.canonicalize(ids.primary, ids)
        val existing = getAnimePlaybackPrefs(canonical)
        playbackPrefsDao.upsert(
            AnimePlaybackPrefsEntity(
                primaryId = canonical.primary,
                anilistId = canonical.anilist ?: existing?.anilistId,
                malId = canonical.mal ?: existing?.malId,
                kitsuId = canonical.kitsu ?: existing?.kitsuId,
                imdbId = canonical.imdb ?: existing?.imdbId,
                addonId = addonId ?: existing?.addonId,
                server = server ?: existing?.server,
                presentation = presentation ?: existing?.presentation,
                audioLang = audioLang ?: existing?.audioLang,
                subtitleLang = subtitleLang ?: existing?.subtitleLang,
                updatedAtEpochMs = clockMs(),
            ),
        )
    }

    suspend fun clearAnimePlaybackPrefs(primaryId: String) {
        playbackPrefsDao.deleteByPrimaryId(primaryId)
    }

    suspend fun getCachedProviderMapping(ids: CanonicalIds, addonId: String): ProviderMappingEntity? {
        val canonical = CanonicalIdHelper.canonicalize(ids.primary, ids)
        return providerMappingDao.findByCanonicalIds(
            primaryId = canonical.primary,
            addonId = addonId,
            anilistId = canonical.anilist,
            malId = canonical.mal,
            kitsuId = canonical.kitsu,
        )
    }

    suspend fun saveProviderMapping(entity: ProviderMappingEntity) {
        providerMappingDao.upsert(entity)
    }
}
