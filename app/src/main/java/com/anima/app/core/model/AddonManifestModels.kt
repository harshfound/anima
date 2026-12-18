package com.anima.app.core.model

import androidx.compose.runtime.Immutable
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import java.util.Locale

@Serializable
enum class AddonResource {
    @SerialName("catalog")
    CATALOG,

    @SerialName("meta")
    META,

    @SerialName("episodes")
    EPISODES,

    @SerialName("mappings")
    MAPPINGS,

    @SerialName("schedule")
    SCHEDULE,

    @SerialName("streams")
    STREAMS,

    @SerialName("subtitles")
    SUBTITLES,

    @SerialName("skip")
    SKIP,
    ;

    val wireValue: String
        get() = name.lowercase(Locale.ROOT)
}

@Serializable
enum class HealthTier {
    @SerialName("verified")
    VERIFIED,

    @SerialName("degraded")
    DEGRADED,

    @SerialName("residential_only")
    RESIDENTIAL_ONLY,
}

@Immutable
@Serializable
data class SettingOption(
    val label: String,
    val value: String,
)

@Immutable
@Serializable
data class SettingField(
    val key: String,
    val label: String,
    val type: String,
    val default: JsonElement? = null,
    val group: String? = null,
    val description: String? = null,
    val options: List<SettingOption> = emptyList(),
    val min: Double? = null,
    val max: Double? = null,
)

sealed interface ProgressiveEvent {
    data class Source(val source: StreamSource) : ProgressiveEvent
    data class Subtitle(val subtitle: SubtitleTrack) : ProgressiveEvent
    data class Skip(val marker: SkipMarker, val addonId: String? = null) : ProgressiveEvent
    data class Diagnostic(val diagnostic: DiagnosticEvent) : ProgressiveEvent
    data class Progress(
        val addonId: String,
        val stage: String,
        val completed: Int,
        val total: Int? = null,
    ) : ProgressiveEvent

    data class AddonCompleted(
        val addonId: String,
        val elapsedMs: Long,
        val error: String? = null,
    ) : ProgressiveEvent
}

@Immutable
@Serializable
data class ManifestAddon(
    val id: String,
    val name: String,
    val description: String = "",
    val version: String,
    val author: String = "",
    val homepage: String? = null,
    val logo: String? = null,
    val logoPath: String? = null,
    val logoMirrors: List<String> = emptyList(),
    val resources: List<AddonResource> = emptyList(),
    val idPrefixes: List<String> = emptyList(),
    val mirrorServices: List<String> = emptyList(),
    val transport: String = "https",
    val priority: Int = 100,
    val defaultTimeoutBudgetMs: Long = 10_000L,
    val enabled: Boolean = true,
    val defaultEnabled: Boolean = true,
    val healthTier: HealthTier = HealthTier.VERIFIED,
    val languages: List<String> = listOf("en"),
    val categories: List<AudioCategory> = emptyList(),
    val requiresWebView: Boolean = false,
    val apiVersion: Int = 1,
    val sha256: String,
    val sizeBytes: Long = 0L,
    val bundlePath: String? = null,
    val url: String,
    val mirrors: List<String> = emptyList(),
    val hasSettings: Boolean = false,
    val supportsBatchCatalog: Boolean = false,
    val isCore: Boolean = false,
    val isRemovable: Boolean = true,
    val repoUrl: String? = null,
    val catalogs: List<CatalogDescriptor> = emptyList(),
) {
    val isBuiltinCore: Boolean
        get() = isCore || !isRemovable

    fun matchesId(canonicalId: String): Boolean {
        if (canonicalId.isBlank() || idPrefixes.isEmpty()) return false
        val lower = canonicalId.lowercase(Locale.ROOT)
        return idPrefixes.any { prefix ->
            prefix == "*" || lower.startsWith(prefix.lowercase(Locale.ROOT))
        }
    }
}

@Immutable
@Serializable
data class ManifestRepository(
    val slug: String,
    val branch: String = "main",
)

@Immutable
@Serializable
data class AddonManifest(
    val schemaVersion: Int = 1,
    val minHostApi: Int = 1,
    val version: String = "1.1.0",
    val generatedBy: String? = null,
    val repository: ManifestRepository? = null,
    val mirrorsUrl: String? = null,
    val resourceIndex: Map<AddonResource, List<String>> = emptyMap(),
    val addons: List<ManifestAddon> = emptyList(),
)

@Immutable
@Serializable
data class MirrorServiceEntry(
    val primary: String,
    val fallbacks: List<String> = emptyList(),
    val notes: String? = null,
) {
    fun candidates(): List<String> = buildList {
        if (primary.isNotBlank()) add(primary)
        fallbacks.filter { it.isNotBlank() }.forEach(::add)
    }.distinct()
}

@Immutable
@Serializable
data class MirrorRegistry(
    val schemaVersion: Int = 1,
    val updatedAt: String = "",
    val ttlSeconds: Long = 3600L,
    val services: Map<String, MirrorServiceEntry> = emptyMap(),
)

@Immutable
data class AddonInstallState(
    val addonId: String,
    val activeVersion: String? = null,
    val activeSha256: String? = null,
    val previousVersion: String? = null,
    val previousSha256: String? = null,
    val etag: String? = null,
    val failureStrikes: Int = 0,
    val quarantinedVersion: String? = null,
)

sealed interface UninstallAddonResult {
    data object Uninstalled : UninstallAddonResult
    data object RejectedCoreAddon : UninstallAddonResult
    data object NotInstalled : UninstallAddonResult
}
