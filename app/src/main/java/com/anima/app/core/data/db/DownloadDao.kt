package com.anima.app.core.data

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface DownloadDao {
    @Query("SELECT * FROM downloads ORDER BY updatedAtEpochMs DESC")
    fun observeAll(): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads WHERE animePrimaryId = :animePrimaryId ORDER BY episodeNumber ASC")
    fun observeByAnime(animePrimaryId: String): Flow<List<DownloadEntity>>

    @Query("SELECT COALESCE(SUM(bytesDownloaded), 0) FROM downloads")
    fun observeTotalBytes(): Flow<Long>

    @Query("SELECT * FROM downloads WHERE downloadId = :downloadId LIMIT 1")
    suspend fun getById(downloadId: String): DownloadEntity?

    @Query("SELECT * FROM downloads")
    suspend fun getAllSync(): List<DownloadEntity>

    @Query(
        "SELECT * FROM downloads WHERE animePrimaryId = :animePrimaryId " +
            "AND episodeNumber = :episodeNumber AND status = 'completed' " +
            "ORDER BY CASE WHEN category = :category THEN 0 ELSE 1 END, updatedAtEpochMs DESC LIMIT 1",
    )
    suspend fun getCompletedForEpisode(
        animePrimaryId: String,
        episodeNumber: Int,
        category: String,
    ): DownloadEntity?

    @Upsert
    suspend fun upsert(entity: DownloadEntity)

    @Query(
        "UPDATE downloads SET status = :status, progressFraction = :progressFraction, " +
            "bytesDownloaded = :bytesDownloaded, contentLengthBytes = :contentLengthBytes, " +
            "errorMessage = :errorMessage, updatedAtEpochMs = :updatedAtEpochMs " +
            "WHERE downloadId = :downloadId",
    )
    suspend fun updateTransferState(
        downloadId: String,
        status: String,
        progressFraction: Float,
        bytesDownloaded: Long,
        contentLengthBytes: Long,
        errorMessage: String?,
        updatedAtEpochMs: Long,
    )

    @Query(
        "UPDATE downloads SET subtitlesJson = :subtitlesJson, updatedAtEpochMs = :updatedAtEpochMs " +
            "WHERE downloadId = :downloadId",
    )
    suspend fun updateSubtitlesJson(
        downloadId: String,
        subtitlesJson: String,
        updatedAtEpochMs: Long,
    )

    @Query("DELETE FROM downloads WHERE downloadId = :downloadId")
    suspend fun deleteById(downloadId: String)

    @Query("DELETE FROM downloads WHERE animePrimaryId = :animePrimaryId")
    suspend fun deleteByAnime(animePrimaryId: String)

    @Query("DELETE FROM downloads")
    suspend fun clearAll()
}
