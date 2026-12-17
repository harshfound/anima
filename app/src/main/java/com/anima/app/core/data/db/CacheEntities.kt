package com.anima.app.core.data

import androidx.room.Entity
import androidx.room.Index

@Entity(tableName = "catalog_cache", primaryKeys = ["cacheKey"])
data class CatalogCacheEntity(
    val cacheKey: String,
    val payloadJson: String,
    val fetchedAtEpochMs: Long,
    val ttlMs: Long,
)

@Entity(
    tableName = "provider_mappings",
    primaryKeys = ["primaryId", "addonId"],
    indices = [
        Index(value = ["anilistId"]),
        Index(value = ["malId"]),
        Index(value = ["kitsuId"]),
    ],
)
data class ProviderMappingEntity(
    val primaryId: String,
    val addonId: String,
    val anilistId: Int? = null,
    val malId: Int? = null,
    val kitsuId: Int? = null,
    val imdbId: String? = null,
    val providerAnimeId: String,
    val matchedTitle: String? = null,
    val confidence: Float = 1.0f,
    val updatedAtEpochMs: Long,
)

@Entity(
    tableName = "engine_cache",
    primaryKeys = ["addonId", "cacheKey"],
    indices = [
        Index(value = ["addonId"]),
        Index(value = ["expiresAtMs"]),
    ],
)
data class EngineCacheEntity(
    val addonId: String,
    val cacheKey: String,
    val valueJson: String,
    val storedAtMs: Long,
    val ttlMs: Long,
    val swrMs: Long,
    val expiresAtMs: Long,
)

@Entity(
    tableName = "artwork_cache",
    primaryKeys = ["primaryId"],
    indices = [
        Index(value = ["fetchedAtEpochMs"]),
    ],
)
data class ArtworkCacheEntity(
    val primaryId: String,
    val anilistId: Int? = null,
    val malId: Int? = null,
    val kitsuId: Int? = null,
    val tmdbId: Int? = null,
    val tvdbId: Int? = null,
    val imdbId: String? = null,
    val posterUrl: String? = null,
    val backdropUrl: String? = null,
    val logoUrl: String? = null,
    val metahubChecked: Boolean = false,
    val fetchedAtEpochMs: Long,
)
