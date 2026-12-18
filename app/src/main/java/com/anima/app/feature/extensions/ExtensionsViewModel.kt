package com.anima.app.feature.extensions

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.anima.app.core.common.suspendRunCatching
import com.anima.app.core.data.DubInfoRepository
import com.anima.app.core.datastore.UserPreferences
import com.anima.app.core.datastore.UserPreferencesStore
import com.anima.app.core.engine.AddonRepository
import com.anima.app.core.engine.AddonUpdateStatus
import com.anima.app.core.engine.RepoFetchOutcome
import com.anima.app.core.model.ManifestAddon
import com.anima.app.core.model.UninstallAddonResult
import com.anima.app.core.network.RepoDeepLinkValidator
import com.anima.app.core.network.RepoUrlValidationResult
import com.anima.app.feature.extensions.ExtensionsStateAssembler.SnapshotInputs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

class ExtensionsViewModel(
    private val preferencesStore: UserPreferencesStore,
    private val addonRepository: AddonRepository,
    private val json: Json,
    private val dubInfoRepository: DubInfoRepository? = null,
) : ViewModel() {

    private val _state = MutableStateFlow(ExtensionsUiState())
    val state: StateFlow<ExtensionsUiState> = _state.asStateFlow()

    private val _effects = Channel<ExtensionsEffect>(Channel.BUFFERED)
    val effects = _effects.receiveAsFlow()

    private val installingAddonIds = MutableStateFlow<Set<String>>(emptySet())
    private val refreshingRepoUrls = MutableStateFlow<Set<String>>(emptySet())
    private val repoErrorsByUrl = MutableStateFlow<Map<String, String?>>(emptyMap())

    private val repoRefreshJobs = mutableMapOf<String, Job>()
    private val removingRepoUrls = mutableSetOf<String>()
    private val pendingToggleIds = mutableSetOf<String>()
    private val uninstallingIds = mutableSetOf<String>()
    private var settingsLoadJob: Job? = null
    private var latestPrefs = UserPreferences()
    private var lastAutoAddedUrl: String? = null

    init {
        viewModelScope.launch {
            combine(
                preferencesStore.preferencesFlow,
                addonRepository.healthFlow,
                installingAddonIds,
                refreshingRepoUrls,
                repoErrorsByUrl,
            ) { prefs, healthMap, installing, refreshingRepos, repoErrors ->
                SnapshotInputs(prefs, healthMap, installing, refreshingRepos, repoErrors)
            }.collect { inputs ->
                latestPrefs = inputs.prefs
                rebuildUiState(inputs)
            }
        }
    }

    fun handlePendingRepoFromNav(repoUrl: String?) {
        val cleaned = repoUrl?.trim()?.takeIf { it.isNotEmpty() } ?: return
        if (cleaned == lastAutoAddedUrl) return
        lastAutoAddedUrl = cleaned
        addAndFetchRepository(cleaned)
    }

    fun openAddRepoSheet(initialUrl: String = "") = _state.update { it.copy(isAddRepoSheetOpen = true, addRepoUrlInput = initialUrl, addRepoError = null) }
    fun dismissAddRepoSheet() { if (!_state.value.isAddingRepo) _state.update { it.copy(isAddRepoSheetOpen = false, addRepoError = null) } }

    fun updateRepoUrlInput(value: String) = _state.update { it.copy(addRepoUrlInput = value, addRepoError = null) }

    fun submitAddRepository() = launchAddRepository {
        when (val validation = withContext(Dispatchers.IO) { RepoDeepLinkValidator.validateRepoUrl(_state.value.addRepoUrlInput) }) {
            is RepoUrlValidationResult.Invalid -> _state.update { it.copy(isAddingRepo = false, addRepoError = validation.reason) }
            is RepoUrlValidationResult.Valid -> fetchAndPersistRepo(validation.normalizedUrl)
        }
    }

    fun addAndFetchRepository(repoUrl: String) = launchAddRepository { fetchAndPersistRepo(repoUrl) }

    private fun launchAddRepository(block: suspend () -> Unit) {
        if (_state.value.isAddingRepo) return
        viewModelScope.launch {
            _state.update { it.copy(isAddingRepo = true, addRepoError = null) }
            try {
                block()
            } finally {
                if (_state.value.isAddingRepo) _state.update { it.copy(isAddingRepo = false) }
            }
        }
    }

    private suspend fun fetchAndPersistRepo(repoUrl: String) {
        val outcome = suspendRunCatching { addonRepository.fetchRepository(repoUrl) }
            .getOrElse { RepoFetchOutcome.Error(it.message ?: "Failed to fetch repository") }
        when (outcome) {
            is RepoFetchOutcome.Success -> {
                suspendRunCatching { preferencesStore.addCustomRepoUrl(repoUrl) }
                repoErrorsByUrl.update { it - repoUrl }
                _state.update { it.copy(isAddingRepo = false, isAddRepoSheetOpen = false, addRepoUrlInput = "", addRepoError = null) }
                rebuildUiState()
                _effects.trySend(ExtensionsEffect.ShowMessage("Added repository (${outcome.manifest.addons.size} add-ons)"))
            }
            is RepoFetchOutcome.Error -> {
                _state.update { it.copy(isAddingRepo = false, addRepoError = outcome.reason) }
                _effects.trySend(ExtensionsEffect.ShowMessage(outcome.reason))
            }
        }
    }

    fun refreshRepository(repoUrl: String) {
        if (repoUrl in refreshingRepoUrls.value || repoUrl in removingRepoUrls) return
        repoRefreshJobs[repoUrl]?.cancel()
        repoRefreshJobs[repoUrl] = viewModelScope.launch {
            refreshingRepoUrls.update { it + repoUrl }
            try {
                val outcome = suspendRunCatching { addonRepository.fetchRepository(repoUrl) }
                    .getOrElse { RepoFetchOutcome.Error(it.message ?: "Refresh failed") }
                if (repoUrl !in latestPrefs.customRepoUrls) return@launch
                when (outcome) {
                    is RepoFetchOutcome.Success -> {
                        repoErrorsByUrl.update { it - repoUrl }
                        rebuildUiState()
                        _effects.trySend(ExtensionsEffect.ShowMessage("Repository refreshed"))
                    }
                    is RepoFetchOutcome.Error -> {
                        repoErrorsByUrl.update { it + (repoUrl to outcome.reason) }
                        _effects.trySend(ExtensionsEffect.ShowMessage(outcome.reason))
                    }
                }
            } finally {
                refreshingRepoUrls.update { it - repoUrl }
                repoRefreshJobs.remove(repoUrl)
            }
        }
    }

    fun refreshAll() {
        if (_state.value.isRefreshingAll) return
        viewModelScope.launch {
            _state.update { it.copy(isRefreshingAll = true) }
            try {
                val report = suspendRunCatching { addonRepository.syncAddons() }.getOrNull()
                rebuildUiState()
                _effects.trySend(ExtensionsEffect.ShowMessage(ExtensionsStateAssembler.syncSummaryMessage(report)))
            } finally {
                _state.update { it.copy(isRefreshingAll = false) }
            }
        }
    }

    fun removeRepository(repoUrl: String) {
        if (!removingRepoUrls.add(repoUrl)) return
        repoRefreshJobs.remove(repoUrl)?.cancel()
        refreshingRepoUrls.update { it - repoUrl }
        viewModelScope.launch {
            try {
                suspendRunCatching {
                    preferencesStore.removeCustomRepoUrl(repoUrl)
                    addonRepository.removeRepositoryCache(repoUrl)
                }.onSuccess {
                    repoErrorsByUrl.update { it - repoUrl }
                    _effects.trySend(ExtensionsEffect.ShowMessage("Repository removed"))
                }.onFailure { _effects.trySend(ExtensionsEffect.ShowMessage(it.message ?: "Failed to remove repository")) }
            } finally {
                removingRepoUrls.remove(repoUrl)
            }
        }
    }

    fun installAddon(repoUrl: String, entry: ManifestAddon) {
        if (entry.id in installingAddonIds.value) return
        viewModelScope.launch {
            installingAddonIds.update { it + entry.id }
            try {
                val status = suspendRunCatching { addonRepository.installExternalAddon(repoUrl, entry) }
                    .getOrElse { AddonUpdateStatus.Failed(it.message ?: "Install failed") }
                if (status is AddonUpdateStatus.Updated || status is AddonUpdateStatus.UpToDate) {
                    suspendRunCatching { preferencesStore.setAddonEnabled(entry.id, true) }
                    rebuildUiState()
                }
                _effects.trySend(ExtensionsEffect.ShowMessage(ExtensionsStateAssembler.installOutcomeMessage(entry, status)))
            } finally {
                installingAddonIds.update { it - entry.id }
            }
        }
    }

    fun updateAddon(item: InstalledExtensionUi) {
        val latest = ExtensionsStateAssembler.findLatestAddonUpdate(_state.value.repositories, item.id) ?: return
        installAddon(latest.first, latest.second)
    }

    fun requestUninstall(item: InstalledExtensionUi) = _state.update { it.copy(pendingUninstallAddon = item) }
    fun dismissUninstall() = _state.update { it.copy(pendingUninstallAddon = null) }

    fun confirmUninstall() {
        val target = _state.value.pendingUninstallAddon ?: return
        if (!uninstallingIds.add(target.id)) return
        _state.update { it.copy(pendingUninstallAddon = null) }
        viewModelScope.launch {
            try {
                suspendRunCatching { addonRepository.uninstallAddon(target.id) }.onSuccess { res ->
                    if (res == UninstallAddonResult.Uninstalled) {
                        suspendRunCatching { preferencesStore.setAddonEnabled(target.id, true) }
                    }
                    if (res != UninstallAddonResult.RejectedCoreAddon) rebuildUiState()
                    ExtensionsStateAssembler.uninstallOutcomeMessage(target, res)
                        ?.let { _effects.trySend(ExtensionsEffect.ShowMessage(it)) }
                }.onFailure { _effects.trySend(ExtensionsEffect.ShowMessage(it.message ?: "Failed to uninstall ${target.name}")) }
            } finally {
                uninstallingIds.remove(target.id)
            }
        }
    }

    fun toggleAddonEnabled(addonId: String, enabled: Boolean) {
        if (!pendingToggleIds.add(addonId)) return
        viewModelScope.launch {
            try {
                suspendRunCatching { preferencesStore.setAddonEnabled(addonId, enabled) }
                    .onFailure { _effects.trySend(ExtensionsEffect.ShowMessage("Failed to update add-on state")) }
            } finally {
                pendingToggleIds.remove(addonId)
            }
        }
    }

    fun openAddonSettings(addonId: String, addonName: String) {
        settingsLoadJob?.cancel()
        settingsLoadJob = viewModelScope.launch {
            _state.update { it.copy(isLoadingAddonSettings = true) }
            try {
                if (addonId == DubInfoRepository.DUB_INFO_ADDON_ID) {
                    val snap = dubInfoRepository?.let { repo -> suspendRunCatching { repo.refreshAll(force = true) }.getOrNull() }
                    _effects.trySend(ExtensionsEffect.ShowMessage(ExtensionsStateAssembler.dubRefreshMessage(snap)))
                    return@launch
                }
                val sheet = ExtensionsStateAssembler.loadSettingsSheet(
                    addonRepository, addonId, addonName, latestPrefs.addonSettingsJson[addonId] ?: "{}", json,
                )
                if (sheet == null) {
                    _effects.trySend(ExtensionsEffect.ShowMessage("Options unavailable for $addonName"))
                } else {
                    _state.update { it.copy(activeSettingsSheet = sheet) }
                }
            } finally {
                _state.update { it.copy(isLoadingAddonSettings = false) }
            }
        }
    }

    fun updateSettingDraft(key: String, value: String) {
        _state.update { current ->
            val sheet = current.activeSettingsSheet ?: return@update current
            current.copy(activeSettingsSheet = sheet.copy(values = sheet.values + (key to value)))
        }
    }

    fun saveAddonSettings() {
        val sheet = _state.value.activeSettingsSheet ?: return
        _state.update { it.copy(activeSettingsSheet = null) }
        viewModelScope.launch {
            suspendRunCatching {
                preferencesStore.setAddonSettingsJson(sheet.addonId, ExtensionsStateAssembler.encodeAddonSettingsJson(sheet))
            }.onSuccess {
                _effects.trySend(ExtensionsEffect.ShowMessage("Saved ${sheet.addonName} preferences"))
            }.onFailure { _effects.trySend(ExtensionsEffect.ShowMessage(it.message ?: "Failed to save preferences")) }
        }
    }

    fun dismissAddonSettings() = _state.update { it.copy(activeSettingsSheet = null) }

    private suspend fun rebuildUiState(
        inputs: SnapshotInputs = SnapshotInputs(
            latestPrefs, addonRepository.healthFlow.value, installingAddonIds.value,
            refreshingRepoUrls.value, repoErrorsByUrl.value,
        ),
    ) {
        val snapshot = withContext(Dispatchers.IO) { ExtensionsStateAssembler.assembleLists(addonRepository, inputs) }
        _state.update {
            it.copy(coreAddons = snapshot.core, installedExternal = snapshot.installedExternal, repositories = snapshot.repos)
        }
    }
}
