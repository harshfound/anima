package com.anima.app.core.data

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface WatchHistoryDao {
    @Query("SELECT * FROM watch_history ORDER BY updatedAtEpochMs DESC")
    fun observeAll(): Flow<List<WatchHistoryEntity>>

    @Query("SELECT * FROM watch_history ORDER BY updatedAtEpochMs DESC LIMIT :limit")
    fun observeRecent(limit: Int = 20): Flow<List<WatchHistoryEntity>>

    @Query(
        "SELECT * FROM watch_history " +
            "WHERE completed = 0 AND positionMs > 0 " +
            "ORDER BY updatedAtEpochMs DESC LIMIT :limit",
    )
    fun observeContinueWatching(limit: Int = 20): Flow<List<WatchHistoryEntity>>

    @Query("SELECT * FROM watch_history WHERE primaryId = :primaryId LIMIT 1")
    fun observeByPrimaryId(primaryId: String): Flow<WatchHistoryEntity?>

    @Query("SELECT * FROM watch_history WHERE primaryId = :primaryId LIMIT 1")
    suspend fun getByPrimaryId(primaryId: String): WatchHistoryEntity?

    @Query(
        "SELECT * FROM watch_history WHERE " +
            "primaryId = :primaryId " +
            "OR (:anilistId IS NOT NULL AND anilistId = :anilistId) " +
            "OR (:malId IS NOT NULL AND malId = :malId) " +
            "OR (:kitsuId IS NOT NULL AND kitsuId = :kitsuId) " +
            "ORDER BY updatedAtEpochMs DESC LIMIT 1",
    )
    suspend fun findByCanonicalIds(
        primaryId: String,
        anilistId: Int? = null,
        malId: Int? = null,
        kitsuId: Int? = null,
    ): WatchHistoryEntity?

    @Query(
        "SELECT * FROM watch_history WHERE " +
            "primaryId = :primaryId " +
            "OR (:anilistId IS NOT NULL AND anilistId = :anilistId) " +
            "OR (:malId IS NOT NULL AND malId = :malId) " +
            "OR (:kitsuId IS NOT NULL AND kitsuId = :kitsuId) " +
            "ORDER BY updatedAtEpochMs DESC LIMIT 1",
    )
    fun observeForAnime(
        primaryId: String,
        anilistId: Int? = null,
        malId: Int? = null,
        kitsuId: Int? = null,
    ): Flow<WatchHistoryEntity?>

    @Query("SELECT * FROM watch_history ORDER BY updatedAtEpochMs DESC")
    suspend fun getAllSync(): List<WatchHistoryEntity>

    @Upsert
    suspend fun upsert(entity: WatchHistoryEntity)

    @Upsert
    suspend fun upsertAll(entities: List<WatchHistoryEntity>)

    @Query("DELETE FROM watch_history WHERE primaryId = :primaryId")
    suspend fun deleteByPrimaryId(primaryId: String)

    @Query("DELETE FROM watch_history")
    suspend fun clearAll()
}

@Dao
interface WatchlistDao {
    @Query("SELECT * FROM watchlist ORDER BY updatedAtEpochMs DESC")
    fun observeAll(): Flow<List<WatchlistEntity>>

    @Query("SELECT * FROM watchlist WHERE status = :status ORDER BY updatedAtEpochMs DESC")
    fun observeByStatus(status: String): Flow<List<WatchlistEntity>>

    @Query("SELECT * FROM watchlist WHERE primaryId = :primaryId LIMIT 1")
    fun observeByPrimaryId(primaryId: String): Flow<WatchlistEntity?>

    @Query("SELECT * FROM watchlist WHERE primaryId = :primaryId LIMIT 1")
    suspend fun getByPrimaryId(primaryId: String): WatchlistEntity?

    @Query(
        "SELECT * FROM watchlist WHERE " +
            "primaryId = :primaryId " +
            "OR (:anilistId IS NOT NULL AND anilistId = :anilistId) " +
            "OR (:malId IS NOT NULL AND malId = :malId) " +
            "OR (:kitsuId IS NOT NULL AND kitsuId = :kitsuId) " +
            "ORDER BY updatedAtEpochMs DESC LIMIT 1",
    )
    suspend fun findByCanonicalIds(
        primaryId: String,
        anilistId: Int? = null,
        malId: Int? = null,
        kitsuId: Int? = null,
    ): WatchlistEntity?

    @Query(
        "SELECT * FROM watchlist WHERE " +
            "primaryId = :primaryId " +
            "OR (:anilistId IS NOT NULL AND anilistId = :anilistId) " +
            "OR (:malId IS NOT NULL AND malId = :malId) " +
            "OR (:kitsuId IS NOT NULL AND kitsuId = :kitsuId) " +
            "ORDER BY updatedAtEpochMs DESC LIMIT 1",
    )
    fun observeForAnime(
        primaryId: String,
        anilistId: Int? = null,
        malId: Int? = null,
        kitsuId: Int? = null,
    ): Flow<WatchlistEntity?>

    @Query("SELECT * FROM watchlist ORDER BY updatedAtEpochMs DESC")
    suspend fun getAllSync(): List<WatchlistEntity>

    @Upsert
    suspend fun upsert(entity: WatchlistEntity)

    @Upsert
    suspend fun upsertAll(entities: List<WatchlistEntity>)

    @Query("DELETE FROM watchlist WHERE primaryId = :primaryId")
    suspend fun deleteByPrimaryId(primaryId: String)

    @Query("DELETE FROM watchlist")
    suspend fun clearAll()
}

@Dao
interface AnimePlaybackPrefsDao {
    @Query("SELECT * FROM anime_playback_prefs WHERE primaryId = :primaryId LIMIT 1")
    fun observeByPrimaryId(primaryId: String): Flow<AnimePlaybackPrefsEntity?>

    @Query("SELECT * FROM anime_playback_prefs WHERE primaryId = :primaryId LIMIT 1")
    suspend fun getByPrimaryId(primaryId: String): AnimePlaybackPrefsEntity?

    @Query(
        "SELECT * FROM anime_playback_prefs WHERE " +
            "primaryId = :primaryId " +
            "OR (:anilistId IS NOT NULL AND anilistId = :anilistId) " +
            "OR (:malId IS NOT NULL AND malId = :malId) " +
            "OR (:kitsuId IS NOT NULL AND kitsuId = :kitsuId) " +
            "ORDER BY updatedAtEpochMs DESC LIMIT 1",
    )
    suspend fun findByCanonicalIds(
        primaryId: String,
        anilistId: Int? = null,
        malId: Int? = null,
        kitsuId: Int? = null,
    ): AnimePlaybackPrefsEntity?

    @Query(
        "SELECT * FROM anime_playback_prefs WHERE " +
            "primaryId = :primaryId " +
            "OR (:anilistId IS NOT NULL AND anilistId = :anilistId) " +
            "OR (:malId IS NOT NULL AND malId = :malId) " +
            "OR (:kitsuId IS NOT NULL AND kitsuId = :kitsuId) " +
            "ORDER BY updatedAtEpochMs DESC LIMIT 1",
    )
    fun observeForAnime(
        primaryId: String,
        anilistId: Int? = null,
        malId: Int? = null,
        kitsuId: Int? = null,
    ): Flow<AnimePlaybackPrefsEntity?>

    @Upsert
    suspend fun upsert(entity: AnimePlaybackPrefsEntity)

    @Query("DELETE FROM anime_playback_prefs WHERE primaryId = :primaryId")
    suspend fun deleteByPrimaryId(primaryId: String)

    @Query("DELETE FROM anime_playback_prefs")
    suspend fun clearAll()
}
