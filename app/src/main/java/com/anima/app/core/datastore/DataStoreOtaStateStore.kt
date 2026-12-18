package com.anima.app.core.datastore

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.anima.app.core.engine.OtaMetadataStorage
import com.anima.app.core.model.AddonInstallState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.IOException
import java.security.MessageDigest
import java.util.Locale

private val Context.animaOtaDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "anima_ota_state",
)

@Serializable
private data class StoredAddonInstallState(
    val addonId: String,
    val activeVersion: String? = null,
    val activeSha256: String? = null,
    val previousVersion: String? = null,
    val previousSha256: String? = null,
    val etag: String? = null,
    val failureStrikes: Int = 0,
    val quarantinedVersion: String? = null,
)

/**
 * DataStore-backed [OtaMetadataStorage] persisting Anima OTA manifest, mirror registry,
 * custom repository manifests, and per-addon active/quarantined versions.
 */
class DataStoreOtaStateStore(
    private val dataStore: DataStore<Preferences>,
    private val json: Json = DefaultJson,
) : OtaMetadataStorage {

    constructor(context: Context, json: Json = DefaultJson) : this(
        dataStore = context.applicationContext.animaOtaDataStore,
        json = json,
    )

    private val safeData: Flow<Preferences> = dataStore.data.catch { cause ->
        if (cause is IOException) emit(emptyPreferences()) else throw cause
    }

    override suspend fun getManifestEtag(): String? = safeData.first()[Keys.MANIFEST_ETAG]

    override suspend fun getCachedManifestJson(): String? = safeData.first()[Keys.CACHED_MANIFEST_JSON]

    override suspend fun getLastManifestSyncMs(): Long = safeData.first()[Keys.LAST_MANIFEST_SYNC_MS] ?: 0L

    override suspend fun saveManifest(
        manifestJson: String,
        etag: String?,
        syncedAtEpochMs: Long,
    ) {
        dataStore.edit { prefs ->
            prefs[Keys.CACHED_MANIFEST_JSON] = manifestJson
            prefs[Keys.LAST_MANIFEST_SYNC_MS] = syncedAtEpochMs
            if (etag.isNullOrBlank()) prefs.remove(Keys.MANIFEST_ETAG) else prefs[Keys.MANIFEST_ETAG] = etag
        }
    }

    override suspend fun getRepoManifestEtag(repoUrl: String): String? =
        safeData.first()[repoEtagKey(repoUrl)]

    override suspend fun getCachedRepoManifestJson(repoUrl: String): String? =
        safeData.first()[repoManifestKey(repoUrl)]

    override suspend fun saveRepoManifest(
        repoUrl: String,
        manifestJson: String,
        etag: String?,
        syncedAtEpochMs: Long,
    ) {
        dataStore.edit { prefs ->
            prefs[repoManifestKey(repoUrl)] = manifestJson
            val etagKey = repoEtagKey(repoUrl)
            if (etag.isNullOrBlank()) prefs.remove(etagKey) else prefs[etagKey] = etag
            prefs[Keys.LAST_MANIFEST_SYNC_MS] = syncedAtEpochMs
        }
    }

    override suspend fun removeRepoManifest(repoUrl: String) {
        dataStore.edit { prefs ->
            prefs.remove(repoManifestKey(repoUrl))
            prefs.remove(repoEtagKey(repoUrl))
        }
    }

    override suspend fun getMirrorsEtag(): String? = safeData.first()[Keys.MIRRORS_ETAG]

    override suspend fun getCachedMirrorsJson(): String? = safeData.first()[Keys.CACHED_MIRRORS_JSON]

    override suspend fun getLastMirrorsSyncMs(): Long = safeData.first()[Keys.LAST_MIRRORS_SYNC_MS] ?: 0L

    override suspend fun saveMirrors(
        mirrorsJson: String,
        etag: String?,
        syncedAtEpochMs: Long,
    ) {
        dataStore.edit { prefs ->
            prefs[Keys.CACHED_MIRRORS_JSON] = mirrorsJson
            prefs[Keys.LAST_MIRRORS_SYNC_MS] = syncedAtEpochMs
            if (etag.isNullOrBlank()) prefs.remove(Keys.MIRRORS_ETAG) else prefs[Keys.MIRRORS_ETAG] = etag
        }
    }

    override suspend fun getAddonState(addonId: String): AddonInstallState {
        val raw = safeData.first()[addonKey(addonId)] ?: return AddonInstallState(addonId = addonId)
        return runCatching {
            val stored = json.decodeFromString<StoredAddonInstallState>(raw)
            AddonInstallState(
                addonId = stored.addonId,
                activeVersion = stored.activeVersion,
                activeSha256 = stored.activeSha256,
                previousVersion = stored.previousVersion,
                previousSha256 = stored.previousSha256,
                etag = stored.etag,
                failureStrikes = stored.failureStrikes,
                quarantinedVersion = stored.quarantinedVersion,
            )
        }.getOrElse { AddonInstallState(addonId = addonId) }
    }

    override suspend fun saveAddonState(state: AddonInstallState) {
        val stored = StoredAddonInstallState(
            addonId = state.addonId,
            activeVersion = state.activeVersion,
            activeSha256 = state.activeSha256,
            previousVersion = state.previousVersion,
            previousSha256 = state.previousSha256,
            etag = state.etag,
            failureStrikes = state.failureStrikes,
            quarantinedVersion = state.quarantinedVersion,
        )
        dataStore.edit { prefs ->
            prefs[addonKey(state.addonId)] = json.encodeToString(stored)
        }
    }

    override suspend fun clearAddonState(addonId: String) {
        dataStore.edit { prefs -> prefs.remove(addonKey(addonId)) }
    }

    suspend fun clearAll() {
        dataStore.edit { it.clear() }
    }

    private fun addonKey(addonId: String) =
        stringPreferencesKey("addon_state_${addonId.trim().lowercase(Locale.ROOT)}")

    private fun repoManifestKey(repoUrl: String) =
        stringPreferencesKey("repo_manifest_${sha256Hex(repoUrl.trim())}")

    private fun repoEtagKey(repoUrl: String) =
        stringPreferencesKey("repo_etag_${sha256Hex(repoUrl.trim())}")

    private fun sha256Hex(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray())
        return buildString(digest.size * 2) {
            digest.forEach { byte ->
                append(((byte.toInt() ushr 4) and 0xF).toString(16))
                append((byte.toInt() and 0xF).toString(16))
            }
        }
    }

    private object Keys {
        val MANIFEST_ETAG = stringPreferencesKey("ota_manifest_etag")
        val CACHED_MANIFEST_JSON = stringPreferencesKey("ota_cached_manifest_json")
        val LAST_MANIFEST_SYNC_MS = longPreferencesKey("ota_last_manifest_sync_ms")
        val MIRRORS_ETAG = stringPreferencesKey("ota_mirrors_etag")
        val CACHED_MIRRORS_JSON = stringPreferencesKey("ota_cached_mirrors_json")
        val LAST_MIRRORS_SYNC_MS = longPreferencesKey("ota_last_mirrors_sync_ms")
    }

    companion object {
        val DefaultJson = Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
            isLenient = true
        }
    }
}

typealias OtaStateStore = DataStoreOtaStateStore
