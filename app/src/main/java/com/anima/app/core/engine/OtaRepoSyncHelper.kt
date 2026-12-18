package com.anima.app.core.engine

import com.anima.app.core.model.AddonManifest
import com.anima.app.core.model.ManifestAddon
import com.anima.app.core.model.UninstallAddonResult
import com.anima.app.core.network.RepoDeepLinkValidator
import com.anima.app.core.network.RepoUrlValidationResult
import com.anima.app.core.network.SsrfGuard
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

/**
 * Third-party addon repository fetching, caching, addon install/uninstall, and custom repo sync helper
 * extracted from [OtaUpdateManager].
 */
internal class OtaRepoSyncHelper(
    private val httpClient: OkHttpClient,
    private val storage: OtaMetadataStorage,
    private val bytecodeCache: BytecodeCache,
    private val manifestStore: OtaManifestStore,
    private val installer: OtaBundleInstaller,
    private val clockMs: () -> Long,
    private val ssrfGuard: SsrfGuard?,
) {
    suspend fun syncCustomInstalledAddons(
        cached: AddonManifest,
        customManifestsByUrl: Map<String, AddonManifest>,
        repoResults: List<ManifestFetchResult>,
    ): OtaSyncReport {
        val statuses = linkedMapOf<String, AddonUpdateStatus>()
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
                if (idx != null) {
                    updatedAddons[idx] = normalized
                } else {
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
        return OtaSyncReport(
            manifestFromCache = repoResults.all { it.fromCache },
            manifestFromMirror = repoResults.any { it.fromMirror },
            manifest = rebuilt,
            addonStatuses = statuses,
        )
    }

    suspend fun fetchAndCacheRepository(repoUrl: String): RepoFetchOutcome {
        val validation = RepoDeepLinkValidator.validateRepoUrl(repoUrl, ssrfGuard ?: SsrfGuard())
        if (validation is RepoUrlValidationResult.Invalid) {
            return RepoFetchOutcome.Error(validation.reason)
        }
        val cleanUrl = (validation as RepoUrlValidationResult.Valid).normalizedUrl
        val candidates = listOfNotNull(
            cleanUrl,
            OtaHelpers.deriveJsDelivrMirrorUrl(cleanUrl)?.takeIf { it != cleanUrl },
        )

        var lastError = "Unable to fetch repository manifest"
        for (candidate in candidates) {
            val request = Request.Builder().url(candidate).get().build()
            val result = try {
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
            } catch (err: IOException) {
                lastError = err.message ?: "Network error"
                null
            } catch (err: IllegalArgumentException) {
                lastError = err.message ?: "Invalid repository URL"
                null
            }

            if (result != null) {
                val (decoded, rawBody, etag) = result
                storage.saveRepoManifest(cleanUrl, rawBody, etag, clockMs())
                return RepoFetchOutcome.Success(decoded)
            }
        }
        return RepoFetchOutcome.Error(lastError)
    }

    suspend fun getCachedRepositoryManifest(repoUrl: String): AddonManifest? =
        storage.getCachedRepoManifestJson(repoUrl.trim())?.let(manifestStore::decodeManifestOrNull)

    suspend fun removeRepository(repoUrl: String) {
        storage.removeRepoManifest(repoUrl.trim())
    }

    suspend fun installExternalAddon(repoUrl: String, entry: ManifestAddon): AddonUpdateStatus {
        val normalized = entry.copy(
            isCore = false,
            isRemovable = true,
            enabled = true,
            repoUrl = repoUrl.trim(),
        )
        val status = installer.syncAddonEntry(normalized)
        if (status is AddonUpdateStatus.Updated || status is AddonUpdateStatus.UpToDate) {
            if (!installer.activeBundleFile(normalized.id).isFile) {
                return AddonUpdateStatus.Failed("Addon bundle missing after check")
            }
            manifestStore.upsertActiveManifestEntry(normalized)
        }
        return status
    }

    suspend fun uninstallAddon(addonId: String): UninstallAddonResult {
        val cached = manifestStore.readCachedManifest()
        val existingEntry = cached?.addons?.firstOrNull { it.id == addonId }
        if (isCoreAddonLocked(addonId, existingEntry)) {
            return UninstallAddonResult.RejectedCoreAddon
        }

        val activeFile = installer.activeBundleFile(addonId)
        val prevFile = installer.previousBundleFile(addonId)
        val hadInstall = activeFile.exists() ||
            prevFile.exists() ||
            existingEntry != null ||
            !storage.getAddonState(addonId).activeVersion.isNullOrBlank()
        if (!hadInstall) return UninstallAddonResult.NotInstalled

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
        return UninstallAddonResult.Uninstalled
    }

    fun isCoreAddonLocked(addonId: String, entry: ManifestAddon?): Boolean {
        if (addonId == "dubinfo") return true
        if (entry?.isBuiltinCore == true) return true
        return manifestStore.loadBundledManifest()?.addons?.any { it.id == addonId } == true
    }
}
