package com.anima.app.core.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

class FakeWatchHistoryDao : WatchHistoryDao {
    private val items = MutableStateFlow<Map<String, WatchHistoryEntity>>(emptyMap())

    override fun observeAll(): Flow<List<WatchHistoryEntity>> =
        items.map { map -> map.values.sortedByDescending { it.updatedAtEpochMs } }

    override fun observeRecent(limit: Int): Flow<List<WatchHistoryEntity>> =
        items.map { map -> map.values.sortedByDescending { it.updatedAtEpochMs }.take(limit) }

    override fun observeContinueWatching(limit: Int): Flow<List<WatchHistoryEntity>> =
        items.map { map ->
            map.values
                .filter { !it.completed && it.positionMs > 0L }
                .sortedByDescending { it.updatedAtEpochMs }
                .take(limit)
        }

    override fun observeByPrimaryId(primaryId: String): Flow<WatchHistoryEntity?> =
        items.map { it[primaryId] }

    override suspend fun getByPrimaryId(primaryId: String): WatchHistoryEntity? =
        items.value[primaryId]

    override suspend fun findByCanonicalIds(
        primaryId: String,
        anilistId: Int?,
        malId: Int?,
        kitsuId: Int?,
    ): WatchHistoryEntity? = matchCanonical(items.value.values, primaryId, anilistId, malId, kitsuId)

    override fun observeForAnime(
        primaryId: String,
        anilistId: Int?,
        malId: Int?,
        kitsuId: Int?,
    ): Flow<WatchHistoryEntity?> =
        items.map { matchCanonical(it.values, primaryId, anilistId, malId, kitsuId) }

    override suspend fun getAllSync(): List<WatchHistoryEntity> =
        items.value.values.sortedByDescending { it.updatedAtEpochMs }

    override suspend fun upsert(entity: WatchHistoryEntity) {
        items.value = items.value + (entity.primaryId to entity)
    }

    override suspend fun upsertAll(entities: List<WatchHistoryEntity>) {
        items.value = items.value + entities.associateBy { it.primaryId }
    }

    override suspend fun deleteByPrimaryId(primaryId: String) {
        items.value = items.value - primaryId
    }

    override suspend fun clearAll() {
        items.value = emptyMap()
    }

    private fun matchCanonical(
        values: Collection<WatchHistoryEntity>,
        primaryId: String,
        anilistId: Int?,
        malId: Int?,
        kitsuId: Int?,
    ): WatchHistoryEntity? = values
        .filter {
            it.primaryId == primaryId ||
                (anilistId != null && it.anilistId == anilistId) ||
                (malId != null && it.malId == malId) ||
                (kitsuId != null && it.kitsuId == kitsuId)
        }
        .maxByOrNull { it.updatedAtEpochMs }
}

class FakeWatchlistDao : WatchlistDao {
    private val items = MutableStateFlow<Map<String, WatchlistEntity>>(emptyMap())

    override fun observeAll(): Flow<List<WatchlistEntity>> =
        items.map { map -> map.values.sortedByDescending { it.updatedAtEpochMs } }

    override fun observeByStatus(status: String): Flow<List<WatchlistEntity>> =
        items.map { map ->
            map.values.filter { it.status == status }.sortedByDescending { it.updatedAtEpochMs }
        }

    override fun observeByPrimaryId(primaryId: String): Flow<WatchlistEntity?> =
        items.map { it[primaryId] }

    override suspend fun getByPrimaryId(primaryId: String): WatchlistEntity? =
        items.value[primaryId]

    override suspend fun findByCanonicalIds(
        primaryId: String,
        anilistId: Int?,
        malId: Int?,
        kitsuId: Int?,
    ): WatchlistEntity? = matchCanonical(items.value.values, primaryId, anilistId, malId, kitsuId)

    override fun observeForAnime(
        primaryId: String,
        anilistId: Int?,
        malId: Int?,
        kitsuId: Int?,
    ): Flow<WatchlistEntity?> =
        items.map { matchCanonical(it.values, primaryId, anilistId, malId, kitsuId) }

    override suspend fun getAllSync(): List<WatchlistEntity> =
        items.value.values.sortedByDescending { it.updatedAtEpochMs }

    override suspend fun upsert(entity: WatchlistEntity) {
        items.value = items.value + (entity.primaryId to entity)
    }

    override suspend fun upsertAll(entities: List<WatchlistEntity>) {
        items.value = items.value + entities.associateBy { it.primaryId }
    }

    override suspend fun deleteByPrimaryId(primaryId: String) {
        items.value = items.value - primaryId
    }

    override suspend fun clearAll() {
        items.value = emptyMap()
    }

    private fun matchCanonical(
        values: Collection<WatchlistEntity>,
        primaryId: String,
        anilistId: Int?,
        malId: Int?,
        kitsuId: Int?,
    ): WatchlistEntity? = values
        .filter {
            it.primaryId == primaryId ||
                (anilistId != null && it.anilistId == anilistId) ||
                (malId != null && it.malId == malId) ||
                (kitsuId != null && it.kitsuId == kitsuId)
        }
        .maxByOrNull { it.updatedAtEpochMs }
}

class FakeAnimePlaybackPrefsDao : AnimePlaybackPrefsDao {
    private val items = MutableStateFlow<Map<String, AnimePlaybackPrefsEntity>>(emptyMap())

    override fun observeByPrimaryId(primaryId: String): Flow<AnimePlaybackPrefsEntity?> =
        items.map { it[primaryId] }

    override suspend fun getByPrimaryId(primaryId: String): AnimePlaybackPrefsEntity? =
        items.value[primaryId]

    override suspend fun findByCanonicalIds(
        primaryId: String,
        anilistId: Int?,
        malId: Int?,
        kitsuId: Int?,
    ): AnimePlaybackPrefsEntity? = matchCanonical(items.value.values, primaryId, anilistId, malId, kitsuId)

    override fun observeForAnime(
        primaryId: String,
        anilistId: Int?,
        malId: Int?,
        kitsuId: Int?,
    ): Flow<AnimePlaybackPrefsEntity?> =
        items.map { matchCanonical(it.values, primaryId, anilistId, malId, kitsuId) }

    override suspend fun upsert(entity: AnimePlaybackPrefsEntity) {
        items.value = items.value + (entity.primaryId to entity)
    }

    override suspend fun deleteByPrimaryId(primaryId: String) {
        items.value = items.value - primaryId
    }

    override suspend fun clearAll() {
        items.value = emptyMap()
    }

    private fun matchCanonical(
        values: Collection<AnimePlaybackPrefsEntity>,
        primaryId: String,
        anilistId: Int?,
        malId: Int?,
        kitsuId: Int?,
    ): AnimePlaybackPrefsEntity? = values
        .filter {
            it.primaryId == primaryId ||
                (anilistId != null && it.anilistId == anilistId) ||
                (malId != null && it.malId == malId) ||
                (kitsuId != null && it.kitsuId == kitsuId)
        }
        .maxByOrNull { it.updatedAtEpochMs }
}

class FakeCatalogCacheDao : CatalogCacheDao {
    private val items = MutableStateFlow<Map<String, CatalogCacheEntity>>(emptyMap())

    override fun observeByKey(cacheKey: String): Flow<CatalogCacheEntity?> =
        items.map { it[cacheKey] }

    override suspend fun getByKey(cacheKey: String): CatalogCacheEntity? =
        items.value[cacheKey]

    override suspend fun upsert(entity: CatalogCacheEntity) {
        items.value = items.value + (entity.cacheKey to entity)
    }

    override suspend fun deleteByKey(cacheKey: String) {
        items.value = items.value - cacheKey
    }

    override suspend fun deleteExpired(cutoffEpochMs: Long) {
        items.value = items.value.filterValues { it.fetchedAtEpochMs + it.ttlMs >= cutoffEpochMs }
    }

    override suspend fun clearAll() {
        items.value = emptyMap()
    }
}

class FakeProviderMappingDao : ProviderMappingDao {
    private val items = MutableStateFlow<Map<Pair<String, String>, ProviderMappingEntity>>(emptyMap())

    override suspend fun getMapping(primaryId: String, addonId: String): ProviderMappingEntity? =
        items.value[primaryId to addonId]

    override suspend fun getMappingsForAnime(primaryId: String): List<ProviderMappingEntity> =
        items.value.values.filter { it.primaryId == primaryId }.sortedByDescending { it.updatedAtEpochMs }

    override suspend fun findByCanonicalIds(
        primaryId: String,
        addonId: String,
        anilistId: Int?,
        malId: Int?,
        kitsuId: Int?,
    ): ProviderMappingEntity? = items.value.values
        .filter {
            it.addonId == addonId && (
                it.primaryId == primaryId ||
                    (anilistId != null && it.anilistId == anilistId) ||
                    (malId != null && it.malId == malId) ||
                    (kitsuId != null && it.kitsuId == kitsuId)
                )
        }
        .maxByOrNull { it.updatedAtEpochMs }

    override suspend fun upsert(entity: ProviderMappingEntity) {
        items.value = items.value + ((entity.primaryId to entity.addonId) to entity)
    }

    override suspend fun deleteMapping(primaryId: String, addonId: String) {
        items.value = items.value - (primaryId to addonId)
    }

    override suspend fun clearAll() {
        items.value = emptyMap()
    }
}

class FakeEngineCacheDao : EngineCacheDao {
    private val items = mutableMapOf<Pair<String, String>, EngineCacheEntity>()

    override suspend fun getEntry(addonId: String, cacheKey: String): EngineCacheEntity? =
        items[addonId to cacheKey]

    override suspend fun upsert(entity: EngineCacheEntity) {
        items[entity.addonId to entity.cacheKey] = entity
    }

    override suspend fun delete(addonId: String, cacheKey: String) {
        items.remove(addonId to cacheKey)
    }

    override suspend fun clearAddon(addonId: String) {
        items.keys.filter { it.first == addonId }.forEach { items.remove(it) }
    }

    override suspend fun pruneExpired(nowMs: Long) {
        items.entries.removeIf { (_, entity) -> entity.expiresAtMs <= nowMs }
    }

    override suspend fun clearAll() {
        items.clear()
    }
}

class FakeArtworkCacheDao : ArtworkCacheDao {
    private val items = mutableMapOf<String, ArtworkCacheEntity>()

    override suspend fun getByPrimaryId(primaryId: String): ArtworkCacheEntity? =
        items[primaryId]

    override suspend fun upsert(entity: ArtworkCacheEntity) {
        items[entity.primaryId] = entity
    }

    override suspend fun clearAll() {
        items.clear()
    }
}
