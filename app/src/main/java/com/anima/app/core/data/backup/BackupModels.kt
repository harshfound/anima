package com.anima.app.core.data

import com.anima.app.core.model.AssOverrideMode
import com.anima.app.core.model.SubtitleColorOption
import com.anima.app.core.model.SubtitleFontOption
import kotlinx.serialization.Serializable

@Serializable
data class BackupWatchHistoryItem(
    val primaryId: String,
    val anilistId: Int? = null,
    val malId: Int? = null,
    val kitsuId: Int? = null,
    val imdbId: String? = null,
    val title: String,
    val posterUrl: String? = null,
    val episodeNumber: Int,
    val episodeTitle: String? = null,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val addonId: String? = null,
    val category: String = "SUB",
    val completed: Boolean = false,
    val updatedAtEpochMs: Long = 0L,
)

@Serializable
data class BackupWatchlistItem(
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
    val updatedAtEpochMs: Long = 0L,
)

@Serializable
data class BackupPreferences(
    val preferredCategory: String = "SUB",
    val preferredQuality: String = "1080p",
    val preferredSubtitleLang: String = "en",
    val subtitleFontSizeSp: Float = 17f,
    val subtitleFont: String = SubtitleFontOption.OPEN_SANS.wireValue,
    val subtitleColor: String = SubtitleColorOption.PURE_WHITE.wireValue,
    val subtitleOutlinePx: Float = 1.8f,
    val subtitleDropShadow: Boolean = true,
    val subtitleBgOpacity: Float = 0.0f,
    val subtitleFontScale: Float = 1.0f,
    val subtitleBottomMarginDp: Int = 24,
    val assOverrideMode: String = AssOverrideMode.NATIVE.wireValue,
    val subtitlesOnDub: Boolean = false,
    val autoSkipIntro: Boolean = false,
    val autoSkipOutro: Boolean = false,
    val autoPlayNext: Boolean = true,
    val preferLibassSubtitles: Boolean = true,
    val showAdultContent: Boolean = false,
    val navBarStyle: String = "floating",
    val wifiOnlyDownloads: Boolean = true,
    /** Kept for schema compatibility; always exported/restored empty. Secrets never enter backups. */
    val tmdbApiKey: String = "",
    val customRepoUrls: List<String> = emptyList(),
    val disabledAddonIds: Set<String> = emptySet(),
    val addonSettingsJson: Map<String, String> = emptyMap(),
)

@Serializable
data class AnimaBackupPayload(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val exportedAtEpochMs: Long = System.currentTimeMillis(),
    val appVersion: String = "",
    val watchHistory: List<BackupWatchHistoryItem> = emptyList(),
    val watchlist: List<BackupWatchlistItem> = emptyList(),
    val preferences: BackupPreferences = BackupPreferences(),
) {
    companion object {
        const val CURRENT_SCHEMA_VERSION = 1
    }
}
