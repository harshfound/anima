package com.anima.app.core.engine

import com.anima.app.core.model.AddonInstallState
import com.anima.app.core.model.AddonManifest
import com.anima.app.core.model.ManifestAddon
import com.anima.app.core.model.UninstallAddonResult
import com.anima.app.core.network.RepoDeepLinkValidator
import com.anima.app.core.network.RepoUrlValidationResult
import com.anima.app.core.network.SsrfGuard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File

/**
 * Addon & manifest OTA/repository coordinator:
 * - Seeds & upgrades built-in legal core addons from APK `assets/addons/` (`isCore = true`)
 * - Delegates repository manifest syncing/merging to [OtaManifestStore]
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
            val statuses = linkedMapOf<String, AddonUpdateStatus>()

            if (primaryResult.manifest != null) {
                val activeManifest = if (repoResults.size > 1) {
                    manifestStore.mergeRepoManifests(repoResults)
                } else {
                    primaryResult.manifest
                }
                val primaryEtag = if (customRepoUrls.isEmpty()) storage.getManifestEtag() else null
                manifestStore.saveMergedManifest(activeManifest, primaryEtag)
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
                val updatedAddons = cached.addons.toMutableList()
                val indexById = updatedAddons.withIndex().associate { it.value.id to it.index }.toMutableMap()
                for ((repoUrl, repoManifest) in customManifestsByUrl) {
                    for (entry in repoManifest.addons) {
                        val isInstalled = installer.activeBundleFile(entry.id).isFile &&
                            !storage.getAddonState(entry.id).activeVersion.isNullOrBlank()
                        if (!isInstalled || entry.isBuiltinCore) continue
                        val normalized = entry.copy(isCore = false, isRemovable = true, repoUrl = repoUrl)
                        statuses[entry.id] = installer.syncAddonEntry(normalized)
                        val idx = indexById[entry.id]
                        if (idx != null) updatedAddons[idx] = normalized else {
                            indexById[entry.id] = updatedAddons.size
                            updatedAddons += normalized
                        }
                    }
                }
                val rebuilt = cached.copy(
                    resourceIndex = OtaHelpers.buildResourceIndex(updatedAddons, cached.resourceIndex),
                    addons = updatedAddons,
                )
                manifestStore.saveMergedManifest(rebuilt, storage.getManifestEtag())
                return@withContext OtaSyncReport(
                    manifestFromCache = repoResults.all { it.fromCache },
                    manifestFromMirror = repoResults.any { it.fromMirror },
                    manifest = rebuilt,
                    addonStatuses = statuses,
                )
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
        withContext(Dispatchers.IO) {
            val validation = RepoDeepLinkValidator.validateRepoUrl(repoUrl, ssrfGuard ?: SsrfGuard())
            if (validation is RepoUrlValidationResult.Invalid) {
                return@withContext RepoFetchOutcome.Error(validation.reason)
            }
            val cleanUrl = (validation as RepoUrlValidationResult.Valid).normalizedUrl
            val candidates = listOfNotNull(
                cleanUrl,
                deriveJsDelivrMirrorUrl(cleanUrl)?.takeIf { it != cleanUrl },
            )

            var lastError = "Unable to fetch repository manifest"
            for (candidate in candidates) {
                val request = Request.Builder().url(candidate).get().build()
                val result = runCatching {
                    httpClient.newCall(request).execute().use { response ->
                        if (!response.isSuccessful) {
                            lastError = "HTTP ${response.code} from repository"
                            null
                        } else {
                            val body = response.body.string()
                            val decoded = manifestStore.decodeManifestOrNull(body)
                            if (decoded == null) {
                                lastError = "Invalid or incompatible repository manifest"
                                null
                            } else {
                                Triple(decoded, body, response.header("ETag"))
                            }
                        }
                    }
                }.onFailure { err ->
                    lastError = err.message ?: "Network error"
                }.getOrNull()

                if (result != null) {
                    val (decoded, rawBody, etag) = result
                    storage.saveRepoManifest(cleanUrl, rawBody, etag, clockMs())
                    return@withContext RepoFetchOutcome.Success(decoded)
                }
            }
            RepoFetchOutcome.Error(lastError)
        }
    }

    suspend fun getCachedRepositoryManifest(repoUrl: String): AddonManifest? =
        withContext(Dispatchers.IO) {
            storage.getCachedRepoManifestJson(repoUrl.trim())?.let(manifestStore::decodeManifestOrNull)
        }

    suspend fun removeRepository(repoUrl: String) = syncMutex.withLock {
        withContext(Dispatchers.IO) { storage.removeRepoManifest(repoUrl.trim()) }
    }

    suspend fun installExternalAddon(repoUrl: String, entry: ManifestAddon): AddonUpdateStatus =
        syncMutex.withLock {
            withContext(Dispatchers.IO) {
                seedFromBundledAssetsLocked()
                val normalized = entry.copy(
                    isCore = false,
                    isRemovable = true,
                    enabled = true,
                    repoUrl = repoUrl.trim(),
                )
                val status = installer.syncAddonEntry(normalized)
                if (status is AddonUpdateStatus.Updated || status is AddonUpdateStatus.UpToDate) {
                    if (!installer.activeBundleFile(normalized.id).isFile) {
                        return@withContext AddonUpdateStatus.Failed("Addon bundle missing after check")
                    }
                    manifestStore.upsertActiveManifestEntry(normalized)
                }
                status
            }
        }

    suspend fun uninstallAddon(addonId: String): UninstallAddonResult = syncMutex.withLock {
        withContext(Dispatchers.IO) {
            seedFromBundledAssetsLocked()
            val cached = manifestStore.readCachedManifest()
            val existingEntry = cached?.addons?.firstOrNull { it.id == addonId }
            if (isCoreAddonLocked(addonId, existingEntry)) {
                return@withContext UninstallAddonResult.RejectedCoreAddon
            }

            val activeFile = installer.activeBundleFile(addonId)
            val prevFile = installer.previousBundleFile(addonId)
            val hadInstall = activeFile.exists() ||
                prevFile.exists() ||
                existingEntry != null ||
                !storage.getAddonState(addonId).activeVersion.isNullOrBlank()
            if (!hadInstall) return@withContext UninstallAddonResult.NotInstalled

            activeFile.delete()
            prevFile.delete()
            bytecodeCache.invalidate(addonId)
            storage.clearAddonState(addonId)

            if (cached != null) {
                val filteredAddons = cached.addons.filterNot { it.id == addonId }
                val updated = cached.copy(
                    resourceIndex = OtaHelpers.buildResourceIndex(filteredAddons, cached.resourceIndex),
                    addons = filteredAddons,
                )
                manifestStore.saveMergedManifest(updated, storage.getManifestEtag())
            }
            UninstallAddonResult.Uninstalled
        }
    }

    suspend fun isCoreAddon(addonId: String): Boolean = syncMutex.withLock {
        withContext(Dispatchers.IO) {
            seedFromBundledAssetsLocked()
            val entry = manifestStore.readCachedManifest()?.addons?.firstOrNull { it.id == addonId }
            isCoreAddonLocked(addonId, entry)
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
