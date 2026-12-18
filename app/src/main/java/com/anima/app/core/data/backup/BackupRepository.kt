package com.anima.app.core.data

import com.anima.app.core.data.BackupCodec.secretEntriesOnly
import com.anima.app.core.data.BackupCodec.toEntity
import com.anima.app.core.data.BackupCodec.toUserPreferences
import com.anima.app.core.datastore.UserPreferencesStore
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

data class BackupRestoreSummary(
    val watchHistoryCount: Int,
    val watchlistCount: Int,
    val restoredCustomRepoUrls: List<String> = emptyList(),
)

/**
 * Coordinates full user data backup, restore, and cache clearing so ViewModels remain
 * decoupled from raw Room DAOs and serialization codecs.
 */
class BackupRepository(
    private val preferencesStore: UserPreferencesStore,
    private val watchHistoryDao: WatchHistoryDao,
    private val watchlistDao: WatchlistDao,
    private val catalogCacheDao: CatalogCacheDao,
    private val engineCacheDao: EngineCacheDao,
    private val artworkCacheDao: ArtworkCacheDao,
    private val json: Json = UserPreferencesStore.DefaultJson,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    suspend fun exportBackupJson(appVersion: String): String = withContext(ioDispatcher) {
        val history = watchHistoryDao.getAllSync()
        val watchlist = watchlistDao.getAllSync()
        val prefs = preferencesStore.current()
        BackupCodec.encodeBackup(
            history = history,
            watchlist = watchlist,
            preferences = prefs,
            appVersion = appVersion,
            json = json,
        )
    }

    suspend fun importBackupJson(rawJson: String): Result<BackupRestoreSummary> = withContext(ioDispatcher) {
        val payload = BackupCodec.decodeAndValidate(rawJson, json).getOrElse {
            return@withContext Result.failure(it)
        }
        val historyEntities = payload.watchHistory.map { it.toEntity() }
        val watchlistEntities = payload.watchlist.map { it.toEntity() }
        if (historyEntities.isNotEmpty()) watchHistoryDao.upsertAll(historyEntities)
        if (watchlistEntities.isNotEmpty()) watchlistDao.upsertAll(watchlistEntities)
        // Backups never carry secrets, so a restore must not wipe the
        // secrets already on this device.
        val currentPrefs = preferencesStore.current()
        val restoredPrefs = payload.preferences.toUserPreferences().let { restored ->
            restored.copy(
                tmdbApiKey = currentPrefs.tmdbApiKey,
                addonSettingsJson = restored.addonSettingsJson +
                    currentPrefs.addonSettingsJson.secretEntriesOnly(),
            )
        }
        preferencesStore.restoreFromBackup(restoredPrefs)
        Result.success(
            BackupRestoreSummary(
                watchHistoryCount = historyEntities.size,
                watchlistCount = watchlistEntities.size,
                restoredCustomRepoUrls = restoredPrefs.customRepoUrls,
            ),
        )
    }

    suspend fun clearAllCaches() = withContext(ioDispatcher) {
        catalogCacheDao.clearAll()
        engineCacheDao.clearAll()
        artworkCacheDao.clearAll()
    }

    suspend fun clearArtworkCache() = withContext(ioDispatcher) {
        artworkCacheDao.clearAll()
    }
}
