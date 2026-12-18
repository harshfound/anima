package com.anima.app.feature.settings

import android.content.ContentResolver
import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.anima.app.BuildConfig
import com.anima.app.core.common.suspendRunCatching
import com.anima.app.core.data.BackupRepository
import com.anima.app.core.data.DubInfoRepository
import com.anima.app.core.data.WatchProgressRepository
import com.anima.app.core.datastore.DetailsBackgroundMode
import com.anima.app.core.datastore.NavBarStyle
import com.anima.app.core.datastore.UserPreferences
import com.anima.app.core.datastore.UserPreferencesStore
import com.anima.app.core.download.AnimaDownloadStore
import com.anima.app.core.engine.AddonRepository
import com.anima.app.core.model.AudioCategory
import com.anima.app.core.model.DubCatalogSnapshot
import com.anima.app.core.model.SubtitleStyleConfig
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
    private val watchProgressRepository: WatchProgressRepository,
    private val downloadStore: AnimaDownloadStore? = null,
    private val dubInfoRepository: DubInfoRepository? = null,
) : ViewModel() {

    private val _state = MutableStateFlow(SettingsUiState())
    val state: StateFlow<SettingsUiState> = _state.asStateFlow()

    private val _effects = Channel<SettingsEffect>(Channel.BUFFERED)
    val effects = _effects.receiveAsFlow()

    private var isBackupBusy = false
    private var isClearingCache = false
    private var isClearingHistory = false
    private var isClearingDownloads = false
    private var isRefreshingDub = false
    private var isSavingTmdb = false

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

    fun setPreferredCategory(category: AudioCategory) = updatePref { setPreferredCategory(category) }
    fun setPreferredQuality(quality: String) = updatePref { setPreferredQuality(quality) }
    fun setPreferredSubtitleLang(lang: String) = updatePref { setPreferredSubtitleLang(lang) }
    fun setSubtitleFontSizeSp(sizeSp: Float) = updatePref { setSubtitleFontSizeSp(sizeSp) }
    fun setSubtitleStyle(style: SubtitleStyleConfig) = updatePref { setSubtitleStyle(style) }
    fun setAutoPlayNext(enabled: Boolean) = updatePref { setAutoPlayNext(enabled) }
    fun setAutoSkipIntro(enabled: Boolean) = updatePref { setAutoSkipIntro(enabled) }
    fun setAutoSkipOutro(enabled: Boolean) = updatePref { setAutoSkipOutro(enabled) }
    fun setPreferLibassSubtitles(enabled: Boolean) = updatePref { setPreferLibassSubtitles(enabled) }
    fun setShowAdultContent(enabled: Boolean) = updatePref { setShowAdultContent(enabled) }
    fun setNavBarStyle(style: NavBarStyle) = updatePref { setNavBarStyle(style) }
    fun setNavBarGlowEnabled(enabled: Boolean) = updatePref { setNavBarGlowEnabled(enabled) }
    fun setDetailsBackgroundMode(mode: DetailsBackgroundMode) = updatePref { setDetailsBackgroundMode(mode) }
    fun setHapticsEnabled(enabled: Boolean) = updatePref { setHapticsEnabled(enabled) }
    fun setDoubleTapSeekSeconds(seconds: Int) = updatePref { setDoubleTapSeekSeconds(seconds) }
    fun setWifiOnlyDownloads(wifiOnly: Boolean) = updatePref { setWifiOnlyDownloads(wifiOnly) }

    private inline fun updatePref(crossinline block: suspend UserPreferencesStore.() -> Unit) {
        viewModelScope.launch { suspendRunCatching { preferencesStore.block() } }
    }

    fun clearAllDownloads() {
        val store = downloadStore ?: return
        if (isClearingDownloads) return
        isClearingDownloads = true
        viewModelScope.launch {
            try {
                suspendRunCatching { store.clearAllDownloads() }
                    .onSuccess { _effects.trySend(SettingsEffect.ShowMessage("All offline downloads removed")) }
                    .onFailure { _effects.trySend(SettingsEffect.ShowMessage(it.message ?: "Failed to clear downloads")) }
            } finally {
                isClearingDownloads = false
            }
        }
    }

    fun setTmdbApiKey(apiKey: String) {
        if (isSavingTmdb) return
        isSavingTmdb = true
        viewModelScope.launch {
            try {
                val trimmed = apiKey.trim()
                suspendRunCatching {
                    preferencesStore.setTmdbApiKey(trimmed)
                    backupRepository.clearArtworkCache()
                }.onSuccess {
                    val msg = if (trimmed.isNotEmpty()) {
                        "Saved TMDB API key & cleared artwork cache"
                    } else {
                        "Cleared custom TMDB key; using AniZip + Metahub"
                    }
                    _effects.trySend(SettingsEffect.ShowMessage(msg))
                }.onFailure { err ->
                    _effects.trySend(SettingsEffect.ShowMessage(err.message ?: "Failed to save TMDB API key"))
                }
            } finally {
                isSavingTmdb = false
            }
        }
    }

    fun refreshDubInfoCache() {
        val repo = dubInfoRepository ?: return
        if (isRefreshingDub) return
        isRefreshingDub = true
        viewModelScope.launch {
            try {
                suspendRunCatching { repo.refreshAll(force = true) }
                    .onSuccess { snap ->
                        val msg = if (snap.dubbedMalIds.isNotEmpty() || snap.scheduleLatestDubByAnilistId.isNotEmpty()) {
                            "DubInfo synced (${snap.dubbedMalIds.size} dubbed titles)"
                        } else {
                            "DubInfo sync skipped (offline or unavailable)"
                        }
                        _effects.trySend(SettingsEffect.ShowMessage(msg))
                    }
                    .onFailure { _effects.trySend(SettingsEffect.ShowMessage("DubInfo sync skipped (offline or unavailable)")) }
            } finally {
                isRefreshingDub = false
            }
        }
    }

    fun exportBackupToUri(contentResolver: ContentResolver, uri: Uri) {
        if (isBackupBusy) return
        isBackupBusy = true
        viewModelScope.launch {
            try {
                suspendRunCatching {
                    val payload = backupRepository.exportBackupJson(BuildConfig.VERSION_NAME)
                    withContext(Dispatchers.IO) {
                        contentResolver.openOutputStream(uri)?.use { out ->
                            out.write(payload.toByteArray(Charsets.UTF_8))
                        } ?: error("Unable to open output file")
                    }
                }.onSuccess {
                    _effects.trySend(SettingsEffect.ShowMessage("Backup exported successfully"))
                }.onFailure { err ->
                    _effects.trySend(SettingsEffect.ShowMessage(err.message ?: "Failed to export backup"))
                }
            } finally {
                isBackupBusy = false
            }
        }
    }

    fun importBackupFromUri(contentResolver: ContentResolver, uri: Uri) {
        if (isBackupBusy) return
        isBackupBusy = true
        viewModelScope.launch {
            try {
                suspendRunCatching {
                    val rawJson = withContext(Dispatchers.IO) {
                        contentResolver.openInputStream(uri)?.use { input ->
                            input.bufferedReader(Charsets.UTF_8).readText()
                        } ?: error("Unable to read selected file")
                    }
                    val summary = backupRepository.importBackupJson(rawJson).getOrThrow()
                    withContext(Dispatchers.IO) {
                        summary.restoredCustomRepoUrls.forEach { url ->
                            suspendRunCatching { addonRepository.fetchRepository(url) }
                        }
                    }
                    "Restored ${summary.watchlistCount} library item(s) and ${summary.watchHistoryCount} history item(s)"
                }.onSuccess { msg ->
                    _effects.trySend(SettingsEffect.ShowMessage(msg))
                    refreshSummary()
                }.onFailure { err ->
                    _effects.trySend(SettingsEffect.ShowMessage(err.message ?: "Failed to restore backup"))
                }
            } finally {
                isBackupBusy = false
            }
        }
    }

    fun clearCache() {
        if (isClearingCache) return
        isClearingCache = true
        viewModelScope.launch {
            try {
                suspendRunCatching { backupRepository.clearAllCaches() }
                    .onSuccess { _effects.trySend(SettingsEffect.ShowMessage("Cache cleared")) }
                    .onFailure { _effects.trySend(SettingsEffect.ShowMessage(it.message ?: "Failed to clear cache")) }
            } finally {
                isClearingCache = false
            }
        }
    }

    fun clearWatchHistory() {
        if (isClearingHistory) return
        isClearingHistory = true
        viewModelScope.launch {
            try {
                suspendRunCatching { watchProgressRepository.clearWatchHistory() }
                    .onSuccess { _effects.trySend(SettingsEffect.ShowMessage("Watch history cleared")) }
                    .onFailure { _effects.trySend(SettingsEffect.ShowMessage(it.message ?: "Failed to clear history")) }
            } finally {
                isClearingHistory = false
            }
        }
    }

    fun refreshSummary() {
        viewModelScope.launch {
            suspendRunCatching { refreshExtensionSummary(_state.value.preferences) }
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
