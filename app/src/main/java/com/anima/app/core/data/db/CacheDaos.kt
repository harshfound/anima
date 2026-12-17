package com.anima.app.core.data

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface CatalogCacheDao {
    @Query("SELECT * FROM catalog_cache WHERE cacheKey = :cacheKey LIMIT 1")
    fun observeByKey(cacheKey: String): Flow<CatalogCacheEntity?>

    @Query("SELECT * FROM catalog_cache WHERE cacheKey = :cacheKey LIMIT 1")
    suspend fun getByKey(cacheKey: String): CatalogCacheEntity?

    @Upsert
    suspend fun upsert(entity: CatalogCacheEntity)

    @Query("DELETE FROM catalog_cache WHERE cacheKey = :cacheKey")
    suspend fun deleteByKey(cacheKey: String)

    @Query("DELETE FROM catalog_cache WHERE fetchedAtEpochMs + ttlMs < :cutoffEpochMs")
    suspend fun deleteExpired(cutoffEpochMs: Long)

    @Query("DELETE FROM catalog_cache")
    suspend fun clearAll()
}

@Dao
interface ProviderMappingDao {
    @Query("SELECT * FROM provider_mappings WHERE primaryId = :primaryId AND addonId = :addonId LIMIT 1")
    suspend fun getMapping(primaryId: String, addonId: String): ProviderMappingEntity?

    @Query("SELECT * FROM provider_mappings WHERE primaryId = :primaryId ORDER BY updatedAtEpochMs DESC")
    suspend fun getMappingsForAnime(primaryId: String): List<ProviderMappingEntity>

    @Query(
        "SELECT * FROM provider_mappings WHERE addonId = :addonId AND (" +
            "primaryId = :primaryId " +
            "OR (:anilistId IS NOT NULL AND anilistId = :anilistId) " +
            "OR (:malId IS NOT NULL AND malId = :malId) " +
            "OR (:kitsuId IS NOT NULL AND kitsuId = :kitsuId)" +
            ") ORDER BY updatedAtEpochMs DESC LIMIT 1",
    )
    suspend fun findByCanonicalIds(
        primaryId: String,
        addonId: String,
        anilistId: Int? = null,
        malId: Int? = null,
        kitsuId: Int? = null,
    ): ProviderMappingEntity?

    @Upsert
    suspend fun upsert(entity: ProviderMappingEntity)

    @Query("DELETE FROM provider_mappings WHERE primaryId = :primaryId AND addonId = :addonId")
    suspend fun deleteMapping(primaryId: String, addonId: String)

    @Query("DELETE FROM provider_mappings")
    suspend fun clearAll()
}

@Dao
interface EngineCacheDao {
    @Query("SELECT * FROM engine_cache WHERE addonId = :addonId AND cacheKey = :cacheKey LIMIT 1")
    suspend fun getEntry(addonId: String, cacheKey: String): EngineCacheEntity?

    @Upsert
    suspend fun upsert(entity: EngineCacheEntity)

    @Query("DELETE FROM engine_cache WHERE addonId = :addonId AND cacheKey = :cacheKey")
    suspend fun delete(addonId: String, cacheKey: String)

    @Query("DELETE FROM engine_cache WHERE addonId = :addonId")
    suspend fun clearAddon(addonId: String)

    @Query("DELETE FROM engine_cache WHERE expiresAtMs <= :nowMs")
    suspend fun pruneExpired(nowMs: Long)

    @Query("DELETE FROM engine_cache")
    suspend fun clearAll()
}

@Dao
interface ArtworkCacheDao {
    @Query("SELECT * FROM artwork_cache WHERE primaryId = :primaryId LIMIT 1")
    suspend fun getByPrimaryId(primaryId: String): ArtworkCacheEntity?

    @Upsert
    suspend fun upsert(entity: ArtworkCacheEntity)

    @Query("DELETE FROM artwork_cache")
    suspend fun clearAll()
}
