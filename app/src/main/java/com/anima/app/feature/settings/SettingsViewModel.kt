package com.anima.app.feature.settings

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.anima.app.BuildConfig
import com.anima.app.core.data.BackupRepository
import com.anima.app.core.data.CatalogRepository
import com.anima.app.core.data.DubCatalogSnapshot
import com.anima.app.core.data.DubInfoRepository
import com.anima.app.core.datastore.DetailsBackgroundMode
import com.anima.app.core.datastore.NavBarStyle
import com.anima.app.core.datastore.UserPreferences
import com.anima.app.core.datastore.UserPreferencesStore
import com.anima.app.core.engine.AddonRepository
import com.anima.app.core.model.AudioCategory
import com.anima.app.core.model.SubtitleStyleConfig
import com.anima.app.core.download.AnimaDownloadStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Immutable
data class SettingsUiState(
    val preferences: UserPreferences = UserPreferences(),
    val activeExtensionCount: Int = 0,
    val totalExtensionCount: Int = 0,
    val externalExtensionCount: Int = 0,
    val downloadedBytes: Long = 0L,
    val dubCatalogSummary: String = "Checking cached dub index…",
)

sealed interface SettingsEffect {
    data class ShowMessage(val message: String) : SettingsEffect
}

class SettingsViewModel(
    private val preferencesStore: UserPreferencesStore,
    private val addonRepository: AddonRepository,
    private val backupRepository: BackupRepository,
    private val catalogRepository: CatalogRepository,
    private val downloadStore: AnimaDownloadStore? = null,
    private val dubInfoRepository: DubInfoRepository? = null,
) : ViewModel() {

    private val _state = MutableStateFlow(SettingsUiState())
    val state: StateFlow<SettingsUiState> = _state.asStateFlow()

    private val _effects = Channel<SettingsEffect>(Channel.BUFFERED)
    val effects = _effects.receiveAsFlow()

    init {
        viewModelScope.launch {
            preferencesStore.preferencesFlow.collectLatest { prefs ->
                _state.update { it.copy(preferences = prefs) }
                refreshExtensionSummary(prefs)
            }
        }
        downloadStore?.let { store ->
            viewModelScope.launch {
                store.observeTotalBytes().collectLatest { total ->
                    _state.update { it.copy(downloadedBytes = total) }
                }
            }
        }
        dubInfoRepository?.let { repo ->
            viewModelScope.launch {
                repo.snapshotFlow.collectLatest { snap ->
                    _state.update { it.copy(dubCatalogSummary = formatDubSummary(snap)) }
                }
            }
        }
    }

    fun setPreferredCategory(category: AudioCategory) {
        viewModelScope.launch { preferencesStore.setPreferredCategory(category) }
    }

    fun setPreferredQuality(quality: String) {
        viewModelScope.launch { preferencesStore.setPreferredQuality(quality) }
    }

    fun setPreferredSubtitleLang(lang: String) {
        viewModelScope.launch { preferencesStore.setPreferredSubtitleLang(lang) }
    }

    fun setSubtitleFontSizeSp(sizeSp: Float) {
        viewModelScope.launch { preferencesStore.setSubtitleFontSizeSp(sizeSp) }
    }

    fun setSubtitleStyle(style: SubtitleStyleConfig) {
        viewModelScope.launch { preferencesStore.setSubtitleStyle(style) }
    }

    fun setAutoPlayNext(enabled: Boolean) {
        viewModelScope.launch { preferencesStore.setAutoPlayNext(enabled) }
    }

    fun setAutoSkipIntro(enabled: Boolean) {
        viewModelScope.launch { preferencesStore.setAutoSkipIntro(enabled) }
    }

    fun setAutoSkipOutro(enabled: Boolean) {
        viewModelScope.launch { preferencesStore.setAutoSkipOutro(enabled) }
    }

    fun setPreferLibassSubtitles(enabled: Boolean) {
        viewModelScope.launch { preferencesStore.setPreferLibassSubtitles(enabled) }
    }

    fun setShowAdultContent(enabled: Boolean) {
        viewModelScope.launch { preferencesStore.setShowAdultContent(enabled) }
    }

    fun setNavBarStyle(style: NavBarStyle) {
        viewModelScope.launch { preferencesStore.setNavBarStyle(style) }
    }

    fun setNavBarGlowEnabled(enabled: Boolean) {
        viewModelScope.launch { preferencesStore.setNavBarGlowEnabled(enabled) }
    }

    fun setDetailsBackgroundMode(mode: DetailsBackgroundMode) {
        viewModelScope.launch { preferencesStore.setDetailsBackgroundMode(mode) }
    }

    fun setHapticsEnabled(enabled: Boolean) {
        viewModelScope.launch { preferencesStore.setHapticsEnabled(enabled) }
    }

    fun setDoubleTapSeekSeconds(seconds: Int) {
        viewModelScope.launch { preferencesStore.setDoubleTapSeekSeconds(seconds) }
    }

    fun setWifiOnlyDownloads(wifiOnly: Boolean) {
        viewModelScope.launch { preferencesStore.setWifiOnlyDownloads(wifiOnly) }
    }

    fun clearAllDownloads() {
        viewModelScope.launch {
            downloadStore?.clearAllDownloads()
            _effects.trySend(SettingsEffect.ShowMessage("All offline downloads removed"))
        }
    }

    fun setTmdbApiKey(apiKey: String) {
        viewModelScope.launch {
            val trimmed = apiKey.trim()
            preferencesStore.setTmdbApiKey(trimmed)
            backupRepository.clearArtworkCache()
            val msg = if (trimmed.isNotEmpty()) {
                "Saved TMDB API key & cleared artwork cache"
            } else {
                "Cleared custom TMDB key; using AniZip + Metahub"
            }
            _effects.trySend(SettingsEffect.ShowMessage(msg))
        }
    }

    fun refreshDubInfoCache() {
        val repo = dubInfoRepository ?: return
        viewModelScope.launch {
            val snap = repo.refreshAll(force = true)
            val msg = if (snap.dubbedMalIds.isNotEmpty() || snap.scheduleLatestDubByAnilistId.isNotEmpty()) {
                "DubInfo synced (${snap.dubbedMalIds.size} dubbed titles)"
            } else {
                "DubInfo sync skipped (offline or unavailable)"
            }
            _effects.trySend(SettingsEffect.ShowMessage(msg))
        }
    }

    suspend fun buildBackupJson(): String =
        backupRepository.exportBackupJson(BuildConfig.VERSION_NAME)

    fun restoreFromBackupJson(rawJson: String) {
        viewModelScope.launch {
            val result = try {
                val summary = backupRepository.importBackupJson(rawJson).getOrThrow()
                withContext(Dispatchers.IO) {
                    summary.restoredCustomRepoUrls.forEach { url ->
                        runCatching { addonRepository.fetchRepository(url) }
                    }
                }
                Result.success(
                    "Restored ${summary.watchlistCount} library item(s) and ${summary.watchHistoryCount} history item(s)",
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Result.failure(t)
            }

            result.onSuccess { msg ->
                _effects.trySend(SettingsEffect.ShowMessage(msg))
                refreshSummary()
            }.onFailure { err ->
                _effects.trySend(SettingsEffect.ShowMessage(err.message ?: "Failed to restore backup"))
            }
        }
    }

    fun clearCache() {
        viewModelScope.launch {
            backupRepository.clearAllCaches()
            _effects.trySend(SettingsEffect.ShowMessage("Cache cleared"))
        }
    }

    fun clearWatchHistory() {
        viewModelScope.launch {
            catalogRepository.clearWatchHistory()
            _effects.trySend(SettingsEffect.ShowMessage("Watch history cleared"))
        }
    }

    fun refreshSummary() {
        viewModelScope.launch {
            refreshExtensionSummary(_state.value.preferences)
        }
    }

    private suspend fun refreshExtensionSummary(prefs: UserPreferences) {
        val summary = withContext(Dispatchers.IO) {
            val addons = addonRepository.getManifest()?.addons.orEmpty()
            val dubInfoActive = if ("dubinfo" !in prefs.disabledAddonIds) 1 else 0
            val active = addons.count { it.enabled && it.id !in prefs.disabledAddonIds } + dubInfoActive
            val external = addons.count { !it.isBuiltinCore }
            Triple(active, addons.size + 1, external)
        }
        _state.update {
            it.copy(
                activeExtensionCount = summary.first,
                totalExtensionCount = summary.second,
                externalExtensionCount = summary.third,
            )
        }
    }

    private fun formatDubSummary(snap: DubCatalogSnapshot): String = when {
        !snap.enabled -> "Disabled in Extensions (Sub badges only)"
        snap.dubbedMalIds.isEmpty() && snap.scheduleLatestDubByAnilistId.isEmpty() ->
            "Tap to sync MAL-Dubs & AniSchedule"
        else ->
            "${snap.dubbedMalIds.size} dubbed titles · ${snap.scheduleLatestDubByAnilistId.size} airing schedules"
    }
}
