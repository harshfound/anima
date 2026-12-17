package com.anima.app.core.engine

import com.anima.app.core.model.AddonInstallState
import com.anima.app.core.model.AudioCategory
import java.util.concurrent.ConcurrentHashMap

data class SwrCacheRecord(
    val addonId: String,
    val cacheKey: String,
    val value: String,
    val storedAtMs: Long,
    val ttlMs: Long,
    val swrMs: Long,
)

data class SwrCacheEntry(
    val value: String,
    val storedAtMs: Long,
    val ttlMs: Long,
    val staleWhileRevalidateMs: Long,
    val state: String,
    val ageMs: Long,
)

/**
 * Persistence contract for `AnimaHost.cache` Room/SQLite L2 storage, implemented in `core/data/`.
 */
interface SwrCacheStorage {
    suspend fun getEntry(addonId: String, cacheKey: String): SwrCacheRecord?
    suspend fun upsert(record: SwrCacheRecord)
    suspend fun delete(addonId: String, cacheKey: String)
    suspend fun clearAddon(addonId: String)
    suspend fun pruneExpired(nowMs: Long)
    suspend fun clearAll()
}

/**
 * Persistence contract for OTA manifest, mirror registry, and per-addon rollback state,
 * implemented via DataStore in `core/data/`.
 */
interface OtaMetadataStorage {
    suspend fun getManifestEtag(): String?
    suspend fun getCachedManifestJson(): String?
    suspend fun getLastManifestSyncMs(): Long
    suspend fun saveManifest(manifestJson: String, etag: String?, syncedAtEpochMs: Long)

    suspend fun getRepoManifestEtag(repoUrl: String): String? = null
    suspend fun getCachedRepoManifestJson(repoUrl: String): String? = null
    suspend fun saveRepoManifest(
        repoUrl: String,
        manifestJson: String,
        etag: String?,
        syncedAtEpochMs: Long,
    ) {}

    suspend fun removeRepoManifest(repoUrl: String) {}

    suspend fun getMirrorsEtag(): String? = null
    suspend fun getCachedMirrorsJson(): String? = null
    suspend fun getLastMirrorsSyncMs(): Long = 0L
    suspend fun saveMirrors(mirrorsJson: String, etag: String?, syncedAtEpochMs: Long) {}

    suspend fun getAddonState(addonId: String): AddonInstallState
    suspend fun saveAddonState(state: AddonInstallState)
    suspend fun clearAddonState(addonId: String) {}
}

data class EngineRuntimePreferences(
    val preferredCategory: AudioCategory = AudioCategory.SUB,
    val showAdultContent: Boolean = false,
    val otaManifestUrl: String = DEFAULT_OTA_MANIFEST_URL,
    val otaMirrorManifestUrl: String = DEFAULT_OTA_MIRROR_MANIFEST_URL,
    val mirrorsUrl: String = DEFAULT_MIRRORS_URL,
    val mirrorsCdnUrl: String = DEFAULT_MIRRORS_CDN_URL,
    val customRepoUrls: List<String> = emptyList(),
    val disabledAddonIds: Set<String> = emptySet(),
    val addonSettingsJson: Map<String, String> = emptyMap(),
) {
    companion object {
        const val DEFAULT_OTA_MANIFEST_URL = ""
        const val DEFAULT_OTA_MIRROR_MANIFEST_URL = ""
        const val DEFAULT_MIRRORS_URL = ""
        const val DEFAULT_MIRRORS_CDN_URL = ""
    }
}

/**
 * Decoupled provider returning runtime preferences from `core/data/`.
 */
fun interface EnginePreferencesProvider {
    suspend fun currentRuntimePreferences(): EngineRuntimePreferences
    suspend fun seedDefaultDisabledAddons(addonIds: Set<String>) {}
}

class InMemorySwrCacheStorage : SwrCacheStorage {
    private val map = ConcurrentHashMap<String, SwrCacheRecord>()

    override suspend fun getEntry(addonId: String, cacheKey: String): SwrCacheRecord? =
        map["$addonId:$cacheKey"]

    override suspend fun upsert(record: SwrCacheRecord) {
        map["${record.addonId}:${record.cacheKey}"] = record
    }

    override suspend fun delete(addonId: String, cacheKey: String) {
        map.remove("$addonId:$cacheKey")
    }

    override suspend fun clearAddon(addonId: String) {
        val prefix = "$addonId:"
        map.keys.filter { it.startsWith(prefix) }.forEach { map.remove(it) }
    }

    override suspend fun pruneExpired(nowMs: Long) {
        map.entries.removeIf { (_, r) -> r.storedAtMs + r.ttlMs + r.swrMs < nowMs }
    }

    override suspend fun clearAll() {
        map.clear()
    }
}

class InMemoryOtaMetadataStorage : OtaMetadataStorage {
    var manifestEtag: String? = null
    var manifestJson: String? = null
    var lastSyncMs: Long = 0L
    var mirrorsEtag: String? = null
    var mirrorsJson: String? = null
    var mirrorsLastSyncMs: Long = 0L
    private val repoEtags = ConcurrentHashMap<String, String>()
    private val repoManifests = ConcurrentHashMap<String, String>()
    private val addonStates = ConcurrentHashMap<String, AddonInstallState>()

    override suspend fun getManifestEtag(): String? = manifestEtag
    override suspend fun getCachedManifestJson(): String? = manifestJson
    override suspend fun getLastManifestSyncMs(): Long = lastSyncMs
    override suspend fun saveManifest(manifestJson: String, etag: String?, syncedAtEpochMs: Long) {
        this.manifestJson = manifestJson
        this.manifestEtag = etag
        this.lastSyncMs = syncedAtEpochMs
    }

    override suspend fun getRepoManifestEtag(repoUrl: String): String? = repoEtags[repoUrl]
    override suspend fun getCachedRepoManifestJson(repoUrl: String): String? = repoManifests[repoUrl]
    override suspend fun saveRepoManifest(repoUrl: String, manifestJson: String, etag: String?, syncedAtEpochMs: Long) {
        repoManifests[repoUrl] = manifestJson
        if (etag != null) repoEtags[repoUrl] = etag else repoEtags.remove(repoUrl)
        lastSyncMs = syncedAtEpochMs
    }

    override suspend fun removeRepoManifest(repoUrl: String) {
        repoManifests.remove(repoUrl)
        repoEtags.remove(repoUrl)
    }

    override suspend fun getMirrorsEtag(): String? = mirrorsEtag
    override suspend fun getCachedMirrorsJson(): String? = mirrorsJson
    override suspend fun getLastMirrorsSyncMs(): Long = mirrorsLastSyncMs
    override suspend fun saveMirrors(mirrorsJson: String, etag: String?, syncedAtEpochMs: Long) {
        this.mirrorsJson = mirrorsJson
        this.mirrorsEtag = etag
        this.mirrorsLastSyncMs = syncedAtEpochMs
    }

    override suspend fun getAddonState(addonId: String): AddonInstallState =
        addonStates[addonId] ?: AddonInstallState(addonId = addonId)

    override suspend fun saveAddonState(state: AddonInstallState) {
        addonStates[state.addonId] = state
    }

    override suspend fun clearAddonState(addonId: String) {
        addonStates.remove(addonId)
    }
}
