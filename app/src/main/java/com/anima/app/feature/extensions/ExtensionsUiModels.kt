package com.anima.app.feature.extensions

import androidx.compose.runtime.Immutable
import com.anima.app.core.engine.AddonRuntimeHealth
import com.anima.app.core.model.AddonResource
import com.anima.app.core.model.ManifestAddon
import com.anima.app.core.model.SettingField

@Immutable
data class InstalledExtensionUi(
    val id: String,
    val name: String,
    val version: String,
    val availableUpdateVersion: String? = null,
    val author: String = "",
    val description: String = "",
    val logoModel: String? = null,
    val resourceLabels: List<String> = emptyList(),
    val enabled: Boolean = true,
    val hasSettings: Boolean = false,
    val repoUrl: String? = null,
    val health: AddonRuntimeHealth? = null,
)

@Immutable
data class AvailableRepoAddonUi(
    val addon: ManifestAddon,
    val repoUrl: String,
    val logoModel: String? = null,
    val isInstalled: Boolean = false,
    val installedVersion: String? = null,
    val hasUpdate: Boolean = false,
    val isInstalling: Boolean = false,
)

@Immutable
data class ExternalRepoUi(
    val url: String,
    val title: String,
    val addonCount: Int,
    val isRefreshing: Boolean = false,
    val errorMessage: String? = null,
    val addons: List<AvailableRepoAddonUi> = emptyList(),
)

@Immutable
data class CoreExtensionUi(
    val id: String,
    val name: String,
    val version: String,
    val description: String,
    val logoModel: String?,
    val resourceLabels: List<String>,
    val enabled: Boolean,
    val hasSettings: Boolean,
)

@Immutable
data class ActiveExtensionSettingsSheet(
    val addonId: String,
    val addonName: String,
    val fields: List<SettingField>,
    val values: Map<String, String>,
)

@Immutable
data class ExtensionsUiState(
    val installedExternal: List<InstalledExtensionUi> = emptyList(),
    val repositories: List<ExternalRepoUi> = emptyList(),
    val coreAddons: List<CoreExtensionUi> = emptyList(),
    val isAddRepoSheetOpen: Boolean = false,
    val addRepoUrlInput: String = "",
    val addRepoError: String? = null,
    val isAddingRepo: Boolean = false,
    val isRefreshingAll: Boolean = false,
    val pendingUninstallAddon: InstalledExtensionUi? = null,
    val activeSettingsSheet: ActiveExtensionSettingsSheet? = null,
    val isLoadingAddonSettings: Boolean = false,
)

sealed interface ExtensionsEffect {
    data class ShowMessage(val message: String) : ExtensionsEffect
}

internal fun AddonResource.displayLabel(): String = when (this) {
    AddonResource.CATALOG -> "Catalog"
    AddonResource.META -> "Meta"
    AddonResource.EPISODES -> "Episodes"
    AddonResource.MAPPINGS -> "Mappings"
    AddonResource.SCHEDULE -> "Schedule"
    AddonResource.STREAMS -> "Streams"
    AddonResource.SUBTITLES -> "Subtitles"
    AddonResource.SKIP -> "Skip"
}
