package com.anima.app.feature.extensions

import com.anima.app.core.common.suspendRunCatching
import com.anima.app.core.data.DubInfoRepository
import com.anima.app.core.datastore.UserPreferences
import com.anima.app.core.engine.AddonRepository
import com.anima.app.core.engine.AddonRuntimeHealth
import com.anima.app.core.engine.AddonUpdateStatus
import com.anima.app.core.engine.OtaSyncReport
import com.anima.app.core.engine.OtaUpdateManager
import com.anima.app.core.model.DubCatalogSnapshot
import com.anima.app.core.model.ManifestAddon
import com.anima.app.core.model.SettingField
import com.anima.app.core.model.UninstallAddonResult
import java.util.Locale
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject

internal object ExtensionsStateAssembler {

    data class SnapshotInputs(
        val prefs: UserPreferences,
        val healthMap: Map<String, AddonRuntimeHealth>,
        val installing: Set<String>,
        val refreshingRepos: Set<String>,
        val repoErrors: Map<String, String?>,
    )

    data class BuiltLists(
        val core: List<CoreExtensionUi>,
        val installedExternal: List<InstalledExtensionUi>,
        val repos: List<ExternalRepoUi>,
    )

    suspend fun assembleLists(
        addonRepository: AddonRepository,
        inputs: SnapshotInputs,
    ): BuiltLists {
        val activeManifest = addonRepository.getManifest()
        val activeAddons = activeManifest?.addons.orEmpty()
        val activeById = activeAddons.associateBy { it.id }

        val repoManifests = inputs.prefs.customRepoUrls.associateWith { repoUrl ->
            addonRepository.getCachedRepositoryManifest(repoUrl)
        }

        val latestAvailableById = mutableMapOf<String, ManifestAddon>()
        for ((_, manifest) in repoManifests) {
            for (entry in manifest?.addons.orEmpty()) {
                val prev = latestAvailableById[entry.id]
                if (prev == null || OtaUpdateManager.compareSemVer(entry.version, prev.version) > 0) {
                    latestAvailableById[entry.id] = entry
                }
            }
        }

        val dubInfoEnabled = DubInfoRepository.DUB_INFO_ADDON_ID !in inputs.prefs.disabledAddonIds
        val nativeDubInfoCore = CoreExtensionUi(
            id = DubInfoRepository.DUB_INFO_ADDON_ID,
            name = "DubInfo",
            version = "1.0.0",
            description = "O(1) English dub availability & airing episode cutoff via MAL-Dubs & AniSchedule.",
            logoModel = null,
            resourceLabels = listOf("Sub | Dub"),
            enabled = dubInfoEnabled,
            hasSettings = true,
        )

        val core = (activeAddons
            .filter { it.isBuiltinCore }
            .sortedBy { it.priority }
            .map { entry ->
                CoreExtensionUi(
                    id = entry.id,
                    name = entry.name,
                    version = entry.version,
                    description = entry.description,
                    logoModel = addonRepository.resolveAddonLogoModel(entry.id, entry),
                    resourceLabels = entry.resources.map { it.displayLabel() },
                    enabled = entry.enabled && entry.id !in inputs.prefs.disabledAddonIds,
                    hasSettings = entry.hasSettings,
                )
            } + nativeDubInfoCore).distinctBy { it.id }

        val installedExternal = activeAddons
            .filter { !it.isBuiltinCore }
            .sortedBy { it.priority }
            .map { entry ->
                val repoCandidate = latestAvailableById[entry.id]
                val updateVer = repoCandidate
                    ?.takeIf { OtaUpdateManager.compareSemVer(it.version, entry.version) > 0 }
                    ?.version
                InstalledExtensionUi(
                    id = entry.id,
                    name = entry.name,
                    version = entry.version,
                    availableUpdateVersion = updateVer,
                    author = entry.author,
                    description = entry.description,
                    logoModel = addonRepository.resolveAddonLogoModel(entry.id, entry),
                    resourceLabels = entry.resources.map { it.displayLabel() },
                    enabled = entry.enabled && entry.id !in inputs.prefs.disabledAddonIds,
                    hasSettings = entry.hasSettings,
                    repoUrl = entry.repoUrl,
                    health = inputs.healthMap[entry.id],
                )
            }

        val repos = inputs.prefs.customRepoUrls.map { repoUrl ->
            val manifest = repoManifests[repoUrl]
            val repoTitle = manifest?.repository?.slug
                ?: repoUrl.substringAfter("://").substringBefore('/')
            val available = manifest?.addons.orEmpty()
                .filter { !it.isBuiltinCore }
                .sortedBy { it.priority }
                .map { entry ->
                    val installed = activeById[entry.id]
                    val hasUpdate = installed != null &&
                        !installed.isBuiltinCore &&
                        OtaUpdateManager.compareSemVer(entry.version, installed.version) > 0
                    AvailableRepoAddonUi(
                        addon = entry,
                        repoUrl = repoUrl,
                        logoModel = addonRepository.resolveAddonLogoModel(entry.id, entry),
                        isInstalled = installed != null && !installed.isBuiltinCore,
                        installedVersion = installed?.version,
                        hasUpdate = hasUpdate,
                        isInstalling = entry.id in inputs.installing,
                    )
                }
            ExternalRepoUi(
                url = repoUrl,
                title = repoTitle,
                addonCount = available.size,
                isRefreshing = repoUrl in inputs.refreshingRepos,
                errorMessage = inputs.repoErrors[repoUrl],
                addons = available,
            )
        }

        return BuiltLists(core = core, installedExternal = installedExternal, repos = repos)
    }

    fun resolveSettingsValues(
        fields: List<SettingField>,
        savedJson: String,
        json: Json,
    ): Map<String, String> {
        val savedObj = runCatching {
            json.decodeFromString(JsonObject.serializer(), savedJson)
        }.getOrNull() ?: JsonObject(emptyMap())
        return fields.associate { field ->
            val savedVal = savedObj[field.key]?.let(::primitiveToString)
            val defaultVal = field.default?.let(::primitiveToString) ?: ""
            field.key to (savedVal ?: defaultVal)
        }
    }

    fun primitiveToString(element: JsonElement): String? {
        val prim = element as? JsonPrimitive ?: return element.toString()
        return prim.booleanOrNull?.toString() ?: prim.content
    }

    fun encodeAddonSettingsJson(sheet: ActiveExtensionSettingsSheet): String =
        buildJsonObject {
            sheet.fields.forEach { field ->
                val rawVal = sheet.values[field.key].orEmpty()
                when (field.type.lowercase(Locale.US)) {
                    "toggle" -> put(field.key, JsonPrimitive(rawVal.equals("true", ignoreCase = true)))
                    "number" -> {
                        val parsed = rawVal.toDoubleOrNull()
                        if (parsed != null) {
                            val clamped = parsed
                                .let { v -> field.min?.let { maxOf(v, it) } ?: v }
                                .let { v -> field.max?.let { minOf(v, it) } ?: v }
                            if (clamped % 1.0 == 0.0) {
                                put(field.key, JsonPrimitive(clamped.toLong()))
                            } else {
                                put(field.key, JsonPrimitive(clamped))
                            }
                        } else {
                            put(field.key, JsonPrimitive(rawVal))
                        }
                    }
                    else -> put(field.key, JsonPrimitive(rawVal))
                }
            }
        }.toString()

    fun findLatestAddonUpdate(repos: List<ExternalRepoUi>, addonId: String): Pair<String, ManifestAddon>? =
        repos
            .flatMap { repo -> repo.addons.filter { it.addon.id == addonId }.map { repo.url to it.addon } }
            .maxWithOrNull { a, b -> OtaUpdateManager.compareSemVer(a.second.version, b.second.version) }

    fun installOutcomeMessage(entry: ManifestAddon, status: AddonUpdateStatus): String = when (status) {
        is AddonUpdateStatus.Updated -> "Installed ${entry.name} v${status.version}"
        AddonUpdateStatus.UpToDate -> "${entry.name} is already up to date"
        is AddonUpdateStatus.QuarantinedSkipped -> "${entry.name} v${status.version} is quarantined"
        is AddonUpdateStatus.Failed -> "${entry.name}: ${status.reason}"
    }

    fun uninstallOutcomeMessage(target: InstalledExtensionUi, result: UninstallAddonResult): String? = when (result) {
        UninstallAddonResult.Uninstalled -> "Uninstalled ${target.name}"
        UninstallAddonResult.RejectedCoreAddon -> "${target.name} is a built-in core add-on"
        UninstallAddonResult.NotInstalled -> null
    }

    fun syncSummaryMessage(report: OtaSyncReport?): String {
        val updatedCount = report?.addonStatuses?.values?.count { it is AddonUpdateStatus.Updated } ?: 0
        return when {
            updatedCount == 1 -> "Updated 1 add-on"
            updatedCount > 1 -> "Updated $updatedCount add-ons"
            else -> "Repositories synced"
        }
    }

    suspend fun loadSettingsSheet(
        addonRepository: AddonRepository,
        addonId: String,
        addonName: String,
        savedJson: String,
        json: Json,
    ): ActiveExtensionSettingsSheet? {
        val fields = suspendRunCatching { addonRepository.getSettingsSchema(addonId) }.getOrNull() ?: return null
        val resolved = resolveSettingsValues(fields, savedJson, json)
        return ActiveExtensionSettingsSheet(addonId, addonName, fields, resolved)
    }

    fun dubRefreshMessage(snap: DubCatalogSnapshot?): String =
        if (snap != null && (snap.dubbedMalIds.isNotEmpty() || snap.scheduleLatestDubByAnilistId.isNotEmpty())) {
            "DubInfo refreshed (${snap.dubbedMalIds.size} dubbed · ${snap.scheduleLatestDubByAnilistId.size} airing)"
        } else {
            "DubInfo cache refresh failed; using fallback metadata"
        }
}
