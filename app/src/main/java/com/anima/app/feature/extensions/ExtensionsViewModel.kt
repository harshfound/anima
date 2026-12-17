package com.anima.app.feature.extensions

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.anima.app.core.data.DubInfoRepository
import com.anima.app.core.datastore.UserPreferences
import com.anima.app.core.datastore.UserPreferencesStore
import com.anima.app.core.engine.AddonRepository
import com.anima.app.core.engine.AddonUpdateStatus
import com.anima.app.core.engine.OtaUpdateManager
import com.anima.app.core.engine.RepoFetchOutcome
import com.anima.app.core.model.ManifestAddon
import com.anima.app.core.model.UninstallAddonResult
import com.anima.app.core.common.suspendRunCatching
import com.anima.app.core.network.RepoDeepLinkValidator
import com.anima.app.core.network.RepoUrlValidationResult
import com.anima.app.feature.extensions.ExtensionsStateAssembler.SnapshotInputs
import kotlinx.coroutines.Dispatchers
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
import kotlinx.serialization.json.JsonObject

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

    fun openAddRepoSheet(initialUrl: String = "") {
        _state.update { it.copy(isAddRepoSheetOpen = true, addRepoUrlInput = initialUrl, addRepoError = null) }
    }

    fun dismissAddRepoSheet() {
        if (_state.value.isAddingRepo) return
        _state.update { it.copy(isAddRepoSheetOpen = false, addRepoError = null) }
    }

    fun updateRepoUrlInput(value: String) {
        _state.update { it.copy(addRepoUrlInput = value, addRepoError = null) }
    }

    fun submitAddRepository() {
        if (_state.value.isAddingRepo) return
        val raw = _state.value.addRepoUrlInput
        viewModelScope.launch {
            _state.update { it.copy(isAddingRepo = true, addRepoError = null) }
            val validation = withContext(Dispatchers.IO) { RepoDeepLinkValidator.validateRepoUrl(raw) }
            when (validation) {
                is RepoUrlValidationResult.Invalid ->
                    _state.update { it.copy(isAddingRepo = false, addRepoError = validation.reason) }
                is RepoUrlValidationResult.Valid ->
                    addAndFetchRepositoryInternal(validation.normalizedUrl)
            }
        }
    }

    fun addAndFetchRepository(repoUrl: String) {
        if (_state.value.isAddingRepo) return
        viewModelScope.launch {
            _state.update { it.copy(isAddingRepo = true, addRepoError = null) }
            addAndFetchRepositoryInternal(repoUrl)
        }
    }

    private suspend fun addAndFetchRepositoryInternal(repoUrl: String) {
        val outcome = suspendRunCatching { addonRepository.fetchRepository(repoUrl) }
            .getOrElse { RepoFetchOutcome.Error(it.message ?: "Failed to fetch repository") }

        when (outcome) {
            is RepoFetchOutcome.Success -> {
                preferencesStore.addCustomRepoUrl(repoUrl)
                repoErrorsByUrl.update { it - repoUrl }
                _state.update {
                    it.copy(isAddingRepo = false, isAddRepoSheetOpen = false, addRepoUrlInput = "", addRepoError = null)
                }
                refreshSnapshotNow()
                _effects.trySend(ExtensionsEffect.ShowMessage("Added repository (${outcome.manifest.addons.size} add-ons)"))
            }
            is RepoFetchOutcome.Error -> {
                _state.update { it.copy(isAddingRepo = false, addRepoError = outcome.reason) }
                _effects.trySend(ExtensionsEffect.ShowMessage(outcome.reason))
            }
        }
    }

    fun refreshRepository(repoUrl: String) {
        if (repoUrl in refreshingRepoUrls.value) return
        viewModelScope.launch {
            refreshingRepoUrls.update { it + repoUrl }
            val outcome = suspendRunCatching { addonRepository.fetchRepository(repoUrl) }
                .getOrElse { RepoFetchOutcome.Error(it.message ?: "Refresh failed") }
            refreshingRepoUrls.update { it - repoUrl }
            when (outcome) {
                is RepoFetchOutcome.Success -> {
                    repoErrorsByUrl.update { it - repoUrl }
                    refreshSnapshotNow()
                    _effects.trySend(ExtensionsEffect.ShowMessage("Repository refreshed"))
                }
                is RepoFetchOutcome.Error -> {
                    repoErrorsByUrl.update { it + (repoUrl to outcome.reason) }
                    _effects.trySend(ExtensionsEffect.ShowMessage(outcome.reason))
                }
            }
        }
    }

    fun refreshAll() {
        if (_state.value.isRefreshingAll) return
        viewModelScope.launch {
            _state.update { it.copy(isRefreshingAll = true) }
            val report = suspendRunCatching { addonRepository.syncAddons() }.getOrNull()
            refreshSnapshotNow()
            _state.update { it.copy(isRefreshingAll = false) }
            val updatedCount = report?.addonStatuses?.values?.count { it is AddonUpdateStatus.Updated } ?: 0
            val msg = when {
                updatedCount == 1 -> "Updated 1 add-on"
                updatedCount > 1 -> "Updated $updatedCount add-ons"
                else -> "Repositories synced"
            }
            _effects.trySend(ExtensionsEffect.ShowMessage(msg))
        }
    }

    fun removeRepository(repoUrl: String) {
        viewModelScope.launch {
            preferencesStore.removeCustomRepoUrl(repoUrl)
            addonRepository.removeRepositoryCache(repoUrl)
            repoErrorsByUrl.update { it - repoUrl }
            _effects.trySend(ExtensionsEffect.ShowMessage("Repository removed"))
        }
    }

    fun installAddon(repoUrl: String, entry: ManifestAddon) {
        if (entry.id in installingAddonIds.value) return
        viewModelScope.launch {
            installingAddonIds.update { it + entry.id }
            val status = suspendRunCatching {
                addonRepository.installExternalAddon(repoUrl, entry)
            }.getOrElse { AddonUpdateStatus.Failed(it.message ?: "Install failed") }
            installingAddonIds.update { it - entry.id }

            when (status) {
                is AddonUpdateStatus.Updated -> {
                    preferencesStore.setAddonEnabled(entry.id, true)
                    refreshSnapshotNow()
                    _effects.trySend(ExtensionsEffect.ShowMessage("Installed ${entry.name} v${status.version}"))
                }
                AddonUpdateStatus.UpToDate -> {
                    preferencesStore.setAddonEnabled(entry.id, true)
                    refreshSnapshotNow()
                    _effects.trySend(ExtensionsEffect.ShowMessage("${entry.name} is already up to date"))
                }
                is AddonUpdateStatus.QuarantinedSkipped ->
                    _effects.trySend(ExtensionsEffect.ShowMessage("${entry.name} v${status.version} is quarantined"))
                is AddonUpdateStatus.Failed ->
                    _effects.trySend(ExtensionsEffect.ShowMessage("${entry.name}: ${status.reason}"))
            }
        }
    }

    fun updateAddon(item: InstalledExtensionUi) {
        val candidates = _state.value.repositories.flatMap { repo ->
            repo.addons.filter { it.addon.id == item.id }.map { repo.url to it.addon }
        }
        val latest = candidates.maxWithOrNull { a, b ->
            OtaUpdateManager.compareSemVer(a.second.version, b.second.version)
        } ?: return
        installAddon(latest.first, latest.second)
    }

    fun requestUninstall(item: InstalledExtensionUi) {
        _state.update { it.copy(pendingUninstallAddon = item) }
    }

    fun dismissUninstall() {
        _state.update { it.copy(pendingUninstallAddon = null) }
    }

    fun confirmUninstall() {
        val target = _state.value.pendingUninstallAddon ?: return
        _state.update { it.copy(pendingUninstallAddon = null) }
        viewModelScope.launch {
            when (addonRepository.uninstallAddon(target.id)) {
                UninstallAddonResult.Uninstalled -> {
                    preferencesStore.setAddonEnabled(target.id, true)
                    refreshSnapshotNow()
                    _effects.trySend(ExtensionsEffect.ShowMessage("Uninstalled ${target.name}"))
                }
                UninstallAddonResult.RejectedCoreAddon ->
                    _effects.trySend(ExtensionsEffect.ShowMessage("${target.name} is a built-in core add-on"))
                UninstallAddonResult.NotInstalled -> refreshSnapshotNow()
            }
        }
    }

    fun toggleAddonEnabled(addonId: String, enabled: Boolean) {
        viewModelScope.launch { preferencesStore.setAddonEnabled(addonId, enabled) }
    }

    fun openAddonSettings(addonId: String, addonName: String) {
        if (addonId == DubInfoRepository.DUB_INFO_ADDON_ID) {
            refreshDubInfoForSettings()
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(isLoadingAddonSettings = true) }
            val fields = suspendRunCatching { addonRepository.getSettingsSchema(addonId) }.getOrNull()
            if (fields == null) {
                _state.update { it.copy(isLoadingAddonSettings = false) }
                _effects.trySend(ExtensionsEffect.ShowMessage("Options unavailable for $addonName"))
                return@launch
            }
            val savedJson = latestPrefs.addonSettingsJson[addonId] ?: "{}"
            val savedObj = runCatching {
                json.decodeFromString(JsonObject.serializer(), savedJson)
            }.getOrNull() ?: JsonObject(emptyMap())
            val resolvedValues = fields.associate { field ->
                val savedVal = savedObj[field.key]?.let(ExtensionsStateAssembler::primitiveToString)
                val defaultVal = field.default?.let(ExtensionsStateAssembler::primitiveToString) ?: ""
                field.key to (savedVal ?: defaultVal)
            }
            _state.update {
                it.copy(
                    isLoadingAddonSettings = false,
                    activeSettingsSheet = ActiveExtensionSettingsSheet(addonId, addonName, fields, resolvedValues),
                )
            }
        }
    }

    private fun refreshDubInfoForSettings() {
        viewModelScope.launch {
            val repo = dubInfoRepository ?: return@launch
            _state.update { it.copy(isLoadingAddonSettings = true) }
            val snap = suspendRunCatching { repo.refreshAll(force = true) }.getOrNull()
            _state.update { it.copy(isLoadingAddonSettings = false) }
            val msg = if (snap != null && (snap.dubbedMalIds.isNotEmpty() || snap.scheduleLatestDubByAnilistId.isNotEmpty())) {
                "DubInfo refreshed (${snap.dubbedMalIds.size} dubbed · ${snap.scheduleLatestDubByAnilistId.size} airing)"
            } else {
                "DubInfo cache refresh failed; using fallback metadata"
            }
            _effects.trySend(ExtensionsEffect.ShowMessage(msg))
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
        viewModelScope.launch {
            val encoded = ExtensionsStateAssembler.encodeAddonSettingsJson(sheet)
            preferencesStore.setAddonSettingsJson(sheet.addonId, encoded)
            _state.update { it.copy(activeSettingsSheet = null) }
            _effects.trySend(ExtensionsEffect.ShowMessage("Saved ${sheet.addonName} preferences"))
        }
    }

    fun dismissAddonSettings() {
        _state.update { it.copy(activeSettingsSheet = null) }
    }

    private suspend fun refreshSnapshotNow() {
        rebuildUiState(
            SnapshotInputs(
                prefs = latestPrefs,
                healthMap = addonRepository.healthFlow.value,
                installing = installingAddonIds.value,
                refreshingRepos = refreshingRepoUrls.value,
                repoErrors = repoErrorsByUrl.value,
            ),
        )
    }

    private suspend fun rebuildUiState(inputs: SnapshotInputs) {
        val snapshot = withContext(Dispatchers.IO) {
            ExtensionsStateAssembler.assembleLists(addonRepository, inputs)
        }
        _state.update {
            it.copy(
                coreAddons = snapshot.core,
                installedExternal = snapshot.installedExternal,
                repositories = snapshot.repos,
            )
        }
    }
}
