package com.anima.app.core.data

import androidx.room.Entity
import androidx.room.Index

@Entity(
    tableName = "downloads",
    primaryKeys = ["downloadId"],
    indices = [
        Index(value = ["animePrimaryId"]),
        Index(value = ["status"]),
        Index(value = ["updatedAtEpochMs"]),
    ],
)
data class DownloadEntity(
    val downloadId: String,
    val animePrimaryId: String,
    val anilistId: Int? = null,
    val malId: Int? = null,
    val animeTitle: String,
    val posterUrl: String? = null,
    val episodeNumber: Int,
    val episodeId: String? = null,
    val episodeTitle: String? = null,
    val thumbnailUrl: String? = null,
    val category: String = "SUB",
    val serverName: String? = null,
    val addonId: String? = null,
    val streamUrl: String,
    val streamFormat: String = "HLS",
    val headersJson: String = "{}",
    val subtitlesJson: String = "[]",
    val status: String = "queued",
    val progressFraction: Float = 0f,
    val bytesDownloaded: Long = 0L,
    val contentLengthBytes: Long = 0L,
    val errorMessage: String? = null,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
)
