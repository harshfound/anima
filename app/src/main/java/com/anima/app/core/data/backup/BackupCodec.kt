package com.anima.app.core.data

import com.anima.app.core.datastore.NavBarStyle
import com.anima.app.core.datastore.UserPreferences
import com.anima.app.core.model.AssOverrideMode
import com.anima.app.core.model.AudioCategory
import com.anima.app.core.model.SubtitleColorOption
import com.anima.app.core.model.SubtitleFontOption
import com.anima.app.core.model.SubtitleStyleConfig
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

object BackupCodec {
    private val PrettyJson = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        coerceInputValues = true
        encodeDefaults = true
    }

    fun encodeBackup(
        history: List<WatchHistoryEntity>,
        watchlist: List<WatchlistEntity>,
        preferences: UserPreferences,
        appVersion: String,
        exportedAtEpochMs: Long = System.currentTimeMillis(),
        json: Json = PrettyJson,
    ): String {
        val payload = AnimaBackupPayload(
            schemaVersion = AnimaBackupPayload.CURRENT_SCHEMA_VERSION,
            exportedAtEpochMs = exportedAtEpochMs,
            appVersion = appVersion,
            watchHistory = history.map { it.toBackupItem() },
            watchlist = watchlist.map { it.toBackupItem() },
            preferences = preferences.toBackupPreferences(),
        )
        return json.encodeToString(payload)
    }

    fun decodeAndValidate(
        rawJson: String,
        json: Json = PrettyJson,
    ): Result<AnimaBackupPayload> {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty() || !trimmed.startsWith("{")) {
            return Result.failure(IllegalArgumentException("Invalid backup file: expected JSON object"))
        }
        val parsed = runCatching {
            json.decodeFromString<AnimaBackupPayload>(trimmed)
        }.getOrElse { err ->
            return Result.failure(IllegalArgumentException("Corrupted or unreadable backup JSON", err))
        }
        if (parsed.schemaVersion !in 1..AnimaBackupPayload.CURRENT_SCHEMA_VERSION) {
            return Result.failure(
                IllegalArgumentException("Unsupported backup schema version: ${parsed.schemaVersion}"),
            )
        }
        val cleanedHistory = parsed.watchHistory.filter { it.primaryId.isNotBlank() && it.title.isNotBlank() }
        val cleanedWatchlist = parsed.watchlist.filter { it.primaryId.isNotBlank() && it.title.isNotBlank() }
        val cleanedRepos = parsed.preferences.customRepoUrls
            .map { it.trim() }
            .filter { it.startsWith("https://", ignoreCase = true) || it.startsWith("http://", ignoreCase = true) }
            .distinct()

        return Result.success(
            parsed.copy(
                watchHistory = cleanedHistory,
                watchlist = cleanedWatchlist,
                preferences = parsed.preferences.copy(
                    subtitleFontSizeSp = parsed.preferences.subtitleFontSizeSp.coerceIn(10f, 36f),
                    // Old backups may contain plaintext secrets; never restore them.
                    tmdbApiKey = "",
                    customRepoUrls = cleanedRepos.filterNot { it.hasEmbeddedCredential() },
                    addonSettingsJson = parsed.preferences.addonSettingsJson.withoutSecrets(),
                ),
            ),
        )
    }

    fun WatchHistoryEntity.toBackupItem() = BackupWatchHistoryItem(
        primaryId = primaryId,
        anilistId = anilistId,
        malId = malId,
        kitsuId = kitsuId,
        imdbId = imdbId,
        title = title,
        posterUrl = posterUrl,
        episodeNumber = episodeNumber,
        episodeTitle = episodeTitle,
        positionMs = positionMs,
        durationMs = durationMs,
        addonId = addonId,
        category = category,
        completed = completed,
        updatedAtEpochMs = updatedAtEpochMs,
    )

    fun BackupWatchHistoryItem.toEntity() = WatchHistoryEntity(
        primaryId = primaryId,
        anilistId = anilistId,
        malId = malId,
        kitsuId = kitsuId,
        imdbId = imdbId,
        title = title,
        posterUrl = posterUrl,
        episodeNumber = episodeNumber.coerceAtLeast(1),
        episodeTitle = episodeTitle,
        positionMs = positionMs.coerceAtLeast(0L),
        durationMs = durationMs.coerceAtLeast(0L),
        addonId = addonId,
        category = category,
        completed = completed,
        updatedAtEpochMs = updatedAtEpochMs,
    )

    fun WatchlistEntity.toBackupItem() = BackupWatchlistItem(
        primaryId = primaryId,
        anilistId = anilistId,
        malId = malId,
        kitsuId = kitsuId,
        imdbId = imdbId,
        title = title,
        posterUrl = posterUrl,
        bannerUrl = bannerUrl,
        format = format,
        totalEpisodes = totalEpisodes,
        status = status,
        episodesWatched = episodesWatched,
        ratingScore = ratingScore,
        updatedAtEpochMs = updatedAtEpochMs,
    )

    fun BackupWatchlistItem.toEntity() = WatchlistEntity(
        primaryId = primaryId,
        anilistId = anilistId,
        malId = malId,
        kitsuId = kitsuId,
        imdbId = imdbId,
        title = title,
        posterUrl = posterUrl,
        bannerUrl = bannerUrl,
        format = format,
        totalEpisodes = totalEpisodes,
        status = status,
        episodesWatched = episodesWatched.coerceAtLeast(0),
        ratingScore = ratingScore,
        updatedAtEpochMs = updatedAtEpochMs,
    )

    fun UserPreferences.toBackupPreferences() = BackupPreferences(
        preferredCategory = preferredCategory.wireValue,
        preferredQuality = preferredQuality,
        preferredSubtitleLang = preferredSubtitleLang,
        subtitleFontSizeSp = subtitleFontSizeSp,
        subtitleFont = subtitleStyle.font.wireValue,
        subtitleColor = subtitleStyle.color.wireValue,
        subtitleOutlinePx = subtitleStyle.outlineWidthPx,
        subtitleDropShadow = subtitleStyle.dropShadowEnabled,
        subtitleBgOpacity = subtitleStyle.backgroundOpacity,
        subtitleFontScale = subtitleStyle.fontScale,
        subtitleBottomMarginDp = subtitleStyle.bottomMarginDp,
        assOverrideMode = subtitleStyle.assOverrideMode.wireValue,
        subtitlesOnDub = subtitleStyle.subtitlesOnDub,
        autoSkipIntro = autoSkipIntro,
        autoSkipOutro = autoSkipOutro,
        autoPlayNext = autoPlayNext,
        preferLibassSubtitles = preferLibassSubtitles,
        showAdultContent = showAdultContent,
        navBarStyle = navBarStyle.wireValue,
        wifiOnlyDownloads = wifiOnlyDownloads,
        // Secrets are never exported: backups are shared as plain JSON files,
        // so the TMDB key and any credential-shaped add-on settings stay on
        // the device. Repos carrying embedded credentials are dropped too.
        tmdbApiKey = "",
        customRepoUrls = customRepoUrls.filterNot { it.hasEmbeddedCredential() },
        disabledAddonIds = disabledAddonIds,
        addonSettingsJson = addonSettingsJson.withoutSecrets(),
    )

    fun BackupPreferences.toUserPreferences() = UserPreferences(
        preferredCategory = AudioCategory.fromWire(preferredCategory),
        preferredQuality = preferredQuality.trim().ifBlank { "1080p" },
        preferredSubtitleLang = preferredSubtitleLang.trim().lowercase().ifBlank { "en" },
        subtitleFontSizeSp = subtitleFontSizeSp.coerceIn(10f, 36f),
        subtitleStyle = SubtitleStyleConfig(
            font = SubtitleFontOption.fromWire(subtitleFont),
            color = SubtitleColorOption.fromWire(subtitleColor),
            outlineWidthPx = subtitleOutlinePx.coerceIn(0f, 4f),
            dropShadowEnabled = subtitleDropShadow,
            backgroundOpacity = subtitleBgOpacity.coerceIn(0f, 0.75f),
            fontScale = subtitleFontScale.coerceIn(0.75f, 1.5f),
            bottomMarginDp = subtitleBottomMarginDp.coerceIn(8, 64),
            assOverrideMode = AssOverrideMode.fromWire(assOverrideMode),
            subtitlesOnDub = subtitlesOnDub,
        ),
        autoSkipIntro = autoSkipIntro,
        autoSkipOutro = autoSkipOutro,
        autoPlayNext = autoPlayNext,
        preferLibassSubtitles = preferLibassSubtitles,
        showAdultContent = showAdultContent,
        navBarStyle = NavBarStyle.fromWire(navBarStyle),
        wifiOnlyDownloads = wifiOnlyDownloads,
        // Secrets are never exported: backups are shared as plain JSON files,
        // so the TMDB key and any credential-shaped add-on settings stay on
        // the device. Repos carrying embedded credentials are dropped too.
        tmdbApiKey = "",
        customRepoUrls = customRepoUrls.filterNot { it.hasEmbeddedCredential() },
        disabledAddonIds = disabledAddonIds,
        addonSettingsJson = addonSettingsJson.withoutSecrets(),
    )

    // The auth lookahead keeps benign keys/params like "author" while
    // still catching auth/authToken/authorization.
    private val SecretKeyPattern =
        Regex("(?i)(api[_-]?key|access[_-]?token|auth(?!or(?!ization))|bearer|cookie|credential|password|passwd|private[_-]?key|secret|token)")

    /** Drops add-on settings whose key names a credential. */
    private fun Map<String, String>.withoutSecrets(): Map<String, String> =
        filterKeys { key -> !SecretKeyPattern.containsMatchIn(key) }

    /** Only the credential-shaped entries; used to keep on-device secrets across a restore. */
    internal fun Map<String, String>.secretEntriesOnly(): Map<String, String> =
        filterKeys { key -> SecretKeyPattern.containsMatchIn(key) }

    /** True for URLs embedding userinfo or credential query/fragment parameters. */
    private fun String.hasEmbeddedCredential(): Boolean {
        val authority = substringAfter("://", "")
            .substringBefore('/')
            .substringBefore('?')
            .substringBefore('#')
        if ('@' in authority) return true
        val params = substringAfter('?', "").substringBefore('#') +
            "&" + substringAfter('#', "")
        return params.split('&', ';').any { param ->
            '=' in param && SecretKeyPattern.containsMatchIn(param.substringBefore('='))
        }
    }
}
