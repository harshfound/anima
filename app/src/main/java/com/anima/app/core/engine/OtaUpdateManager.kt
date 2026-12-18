package com.anima.app.core.engine

import com.anima.app.core.model.AddonInstallState
import com.anima.app.core.model.AddonManifest
import com.anima.app.core.model.ManifestAddon
import com.anima.app.core.model.UninstallAddonResult
import com.anima.app.core.network.SsrfGuard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import java.io.File

/**
 * Addon & manifest OTA/repository coordinator:
 * - Seeds & upgrades built-in legal core addons from APK `assets/addons/` (`isCore = true`)
 * - Delegates repository manifest syncing/merging to [OtaManifestStore] and [OtaRepoSyncHelper]
 * - Delegates SHA-256 verification, atomic swaps, and 2-strike rollback to [OtaBundleInstaller]
 */
class OtaUpdateManager(
    private val addonsRootDir: File,
    private val httpClient: OkHttpClient,
    private val storage: OtaMetadataStorage,
    private val bytecodeCache: BytecodeCache,
    private val json: Json = defaultJson,
    private val clockMs: () -> Long = System::currentTimeMillis,
    private val bundledAssetSource: BundledAddonAssetSource? = null,
    private val ssrfGuard: SsrfGuard? = null,
) {
    private val syncMutex = Mutex()
    private val manifestStore = OtaManifestStore(httpClient, storage, json, clockMs, bundledAssetSource, ssrfGuard)
    private val installer = OtaBundleInstaller(
        addonsRootDir = addonsRootDir,
        httpClient = httpClient,
        storage = storage,
        bytecodeCache = bytecodeCache,
        bundledAssetSource = bundledAssetSource,
        ssrfGuard = ssrfGuard,
    )
    private val repoSyncHelper = OtaRepoSyncHelper(
        httpClient = httpClient,
        storage = storage,
        bytecodeCache = bytecodeCache,
        manifestStore = manifestStore,
        installer = installer,
        clockMs = clockMs,
        ssrfGuard = ssrfGuard,
    )

    fun resolveAddonLogoModel(addonId: String, manifestAddon: ManifestAddon? = null): String? =
        bundledAssetSource?.resolveLogoModel(addonId, manifestAddon)
            ?: manifestAddon?.logo
            ?: manifestAddon?.logoMirrors?.firstOrNull()

    suspend fun sync(
        manifestUrl: String,
        mirrorManifestUrl: String? = deriveJsDelivrMirrorUrl(manifestUrl),
    ): OtaSyncReport = syncRepos(
        primaryManifestUrl = manifestUrl,
        primaryMirrorUrl = mirrorManifestUrl,
        customRepoUrls = emptyList(),
    )

    suspend fun syncRepos(
        primaryManifestUrl: String,
        primaryMirrorUrl: String? = deriveJsDelivrMirrorUrl(primaryManifestUrl),
        customRepoUrls: List<String> = emptyList(),
    ): OtaSyncReport = syncMutex.withLock {
        withContext(Dispatchers.IO) {
            seedFromBundledAssetsLocked()

            val primaryResult = if (primaryManifestUrl.isNotBlank()) {
                manifestStore.fetchRepoManifest(primaryManifestUrl, primaryMirrorUrl, isPrimary = true)
            } else {
                ManifestFetchResult(null, fromCache = false, fromMirror = false)
            }

            val repoResults = mutableListOf<ManifestFetchResult>()
            if (primaryResult.manifest != null) repoResults += primaryResult

            val customManifestsByUrl = linkedMapOf<String, AddonManifest>()
            for (
                customUrl in customRepoUrls
                    .map { it.trim() }
                    .filter { it.isNotBlank() && it != primaryManifestUrl }
                    .distinct()
            ) {
                val customRes = manifestStore.fetchRepoManifest(
                    repoUrl = customUrl,
                    mirrorUrl = deriveJsDelivrMirrorUrl(customUrl),
                    isPrimary = false,
                )
                if (customRes.manifest != null) {
                    customManifestsByUrl[customUrl] = customRes.manifest
                    repoResults += customRes
                }
            }

            val cached = manifestStore.readCachedManifest()
            if (primaryResult.manifest != null) {
                val activeManifest = if (repoResults.size > 1) {
                    manifestStore.mergeRepoManifests(repoResults)
                } else {
                    primaryResult.manifest
                }
                val primaryEtag = if (customRepoUrls.isEmpty()) storage.getManifestEtag() else null
                manifestStore.saveMergedManifest(activeManifest, primaryEtag)
                val statuses = linkedMapOf<String, AddonUpdateStatus>()
                for (entry in activeManifest.addons) {
                    if (!entry.enabled) continue
                    statuses[entry.id] = installer.syncAddonEntry(entry)
                }
                return@withContext OtaSyncReport(
                    manifestFromCache = repoResults.all { it.fromCache },
                    manifestFromMirror = repoResults.any { it.fromMirror },
                    manifest = activeManifest,
                    addonStatuses = statuses,
                )
            }

            if (cached != null && customManifestsByUrl.isNotEmpty()) {
                return@withContext repoSyncHelper.syncCustomInstalledAddons(cached, customManifestsByUrl, repoResults)
            }

            OtaSyncReport(
                manifestFromCache = cached != null,
                manifestFromMirror = false,
                manifest = cached,
                addonStatuses = emptyMap(),
            )
        }
    }

    suspend fun fetchAndCacheRepository(repoUrl: String): RepoFetchOutcome = syncMutex.withLock {
        withContext(Dispatchers.IO) { repoSyncHelper.fetchAndCacheRepository(repoUrl) }
    }

    suspend fun getCachedRepositoryManifest(repoUrl: String): AddonManifest? =
        withContext(Dispatchers.IO) { repoSyncHelper.getCachedRepositoryManifest(repoUrl) }

    suspend fun removeRepository(repoUrl: String) = syncMutex.withLock {
        withContext(Dispatchers.IO) { repoSyncHelper.removeRepository(repoUrl) }
    }

    suspend fun installExternalAddon(repoUrl: String, entry: ManifestAddon): AddonUpdateStatus =
        syncMutex.withLock {
            withContext(Dispatchers.IO) {
                seedFromBundledAssetsLocked()
                repoSyncHelper.installExternalAddon(repoUrl, entry)
            }
        }

    suspend fun uninstallAddon(addonId: String): UninstallAddonResult = syncMutex.withLock {
        withContext(Dispatchers.IO) {
            seedFromBundledAssetsLocked()
            repoSyncHelper.uninstallAddon(addonId)
        }
    }

    suspend fun isCoreAddon(addonId: String): Boolean = syncMutex.withLock {
        withContext(Dispatchers.IO) {
            seedFromBundledAssetsLocked()
            val entry = manifestStore.readCachedManifest()?.addons?.firstOrNull { it.id == addonId }
            repoSyncHelper.isCoreAddonLocked(addonId, entry)
        }
    }

    suspend fun ensureSeededFromAssets() = syncMutex.withLock {
        withContext(Dispatchers.IO) { seedFromBundledAssetsLocked() }
    }

    suspend fun getCachedManifest(): AddonManifest? = syncMutex.withLock {
        withContext(Dispatchers.IO) {
            seedFromBundledAssetsLocked()
            manifestStore.readCachedManifest()
        }
    }

    suspend fun getInstallState(addonId: String): AddonInstallState = storage.getAddonState(addonId)

    suspend fun readActiveBundle(addonId: String): String? = syncMutex.withLock {
        withContext(Dispatchers.IO) {
            seedFromBundledAssetsLocked()
            installer.readVerifiedActiveBundle(addonId) { id ->
                manifestStore.loadBundledManifest()?.addons?.firstOrNull { it.id == id }?.version
            }
        }
    }

    suspend fun recordExecutionSuccess(addonId: String) = syncMutex.withLock {
        val state = storage.getAddonState(addonId)
        val shouldClearStaleQuarantine =
            state.quarantinedVersion != null && state.activeVersion != state.quarantinedVersion
        if (state.failureStrikes != 0 || shouldClearStaleQuarantine) {
            storage.saveAddonState(
                state.copy(
                    failureStrikes = 0,
                    quarantinedVersion = if (shouldClearStaleQuarantine) null else state.quarantinedVersion,
                ),
            )
        }
    }

    suspend fun recordExecutionFailure(addonId: String): RollbackOutcome = syncMutex.withLock {
        withContext(Dispatchers.IO) {
            val state = storage.getAddonState(addonId)
            val newStrikes = state.failureStrikes + 1
            if (newStrikes < STRIKE_THRESHOLD) {
                storage.saveAddonState(state.copy(failureStrikes = newStrikes))
                return@withContext RollbackOutcome(
                    rolledBack = false,
                    quarantinedVersion = state.quarantinedVersion,
                    restoredVersion = null,
                    strikes = newStrikes,
                )
            }
            val bundledVersion = manifestStore.loadBundledManifest()?.addons?.firstOrNull { it.id == addonId }?.version
            installer.triggerRollbackNow(addonId, state, bundledVersion)
        }
    }

    suspend fun rollbackAddon(addonId: String): RollbackOutcome = syncMutex.withLock {
        withContext(Dispatchers.IO) {
            val state = storage.getAddonState(addonId)
            val bundledVersion = manifestStore.loadBundledManifest()?.addons?.firstOrNull { it.id == addonId }?.version
            installer.triggerRollbackNow(addonId, state, bundledVersion)
        }
    }

    suspend fun resetQuarantine(addonId: String) = syncMutex.withLock {
        val state = storage.getAddonState(addonId)
        if (state.quarantinedVersion != null || state.failureStrikes != 0) {
            storage.saveAddonState(state.copy(failureStrikes = 0, quarantinedVersion = null))
        }
    }

    private suspend fun seedFromBundledAssetsLocked() {
        addonsRootDir.mkdirs()
        val bundledManifest = manifestStore.seedBundledManifest() ?: return
        installer.seedBundledBundles(bundledManifest)
    }

    private fun isCoreAddonLocked(addonId: String, entry: ManifestAddon?): Boolean {
        if (addonId == "dubinfo") return true
        if (entry?.isBuiltinCore == true) return true
        return manifestStore.loadBundledManifest()?.addons?.any { it.id == addonId } == true
    }

    companion object {
        const val STRIKE_THRESHOLD = 2

        val defaultJson = Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
            isLenient = true
        }

        fun compareSemVer(lhs: String, rhs: String): Int = OtaHelpers.compareSemVer(lhs, rhs)

        fun deriveJsDelivrMirrorUrl(rawUrl: String): String? = OtaHelpers.deriveJsDelivrMirrorUrl(rawUrl)
    }
}
