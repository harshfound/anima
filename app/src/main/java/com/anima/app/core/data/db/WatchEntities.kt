package com.anima.app.core.data

import androidx.room.Entity
import androidx.room.Index

@Entity(
    tableName = "watch_history",
    primaryKeys = ["primaryId"],
    indices = [
        Index(value = ["anilistId"]),
        Index(value = ["malId"]),
        Index(value = ["kitsuId"]),
        Index(value = ["updatedAtEpochMs"]),
    ],
)
data class WatchHistoryEntity(
    val primaryId: String,
    val anilistId: Int? = null,
    val malId: Int? = null,
    val kitsuId: Int? = null,
    val imdbId: String? = null,
    val title: String,
    val posterUrl: String? = null,
    val episodeNumber: Int,
    val episodeTitle: String? = null,
    val positionMs: Long,
    val durationMs: Long,
    val addonId: String? = null,
    val category: String = "SUB",
    val completed: Boolean = false,
    val updatedAtEpochMs: Long,
)

@Entity(
    tableName = "watchlist",
    primaryKeys = ["primaryId"],
    indices = [
        Index(value = ["anilistId"]),
        Index(value = ["malId"]),
        Index(value = ["kitsuId"]),
        Index(value = ["status"]),
        Index(value = ["updatedAtEpochMs"]),
    ],
)
data class WatchlistEntity(
    val primaryId: String,
    val anilistId: Int? = null,
    val malId: Int? = null,
    val kitsuId: Int? = null,
    val imdbId: String? = null,
    val title: String,
    val posterUrl: String? = null,
    val bannerUrl: String? = null,
    val format: String? = null,
    val totalEpisodes: Int? = null,
    val status: String,
    val episodesWatched: Int = 0,
    val ratingScore: Double? = null,
    val updatedAtEpochMs: Long,
)

@Entity(
    tableName = "anime_playback_prefs",
    primaryKeys = ["primaryId"],
    indices = [
        Index(value = ["anilistId"]),
        Index(value = ["malId"]),
        Index(value = ["kitsuId"]),
    ],
)
data class AnimePlaybackPrefsEntity(
    val primaryId: String,
    val anilistId: Int? = null,
    val malId: Int? = null,
    val kitsuId: Int? = null,
    val imdbId: String? = null,
    val addonId: String? = null,
    val server: String? = null,
    val presentation: String? = null,
    val audioLang: String? = null,
    val subtitleLang: String? = null,
    val updatedAtEpochMs: Long,
)
