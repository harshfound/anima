package com.anima.app.core.engine

import android.os.Build
import co.touchlab.kermit.Logger
import com.anima.app.core.model.AddonInstallState
import com.anima.app.core.model.AddonManifest
import com.anima.app.core.model.ManifestAddon
import com.anima.app.core.network.SsrfGuard
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

internal class OtaBundleInstaller(
    private val addonsRootDir: File,
    private val httpClient: OkHttpClient,
    private val storage: OtaMetadataStorage,
    private val bytecodeCache: BytecodeCache,
    private val bundledAssetSource: BundledAddonAssetSource?,
    private val ssrfGuard: SsrfGuard?,
) {
    private val log = Logger.withTag("AnimaOtaInstaller")

    fun activeBundleFile(addonId: String): File =
        File(addonsRootDir, "active/${sanitizeId(addonId)}.mjs")

    fun previousBundleFile(addonId: String): File =
        File(addonsRootDir, "prev/${sanitizeId(addonId)}.mjs")

    suspend fun seedBundledBundles(bundledManifest: AddonManifest) {
        val source = bundledAssetSource ?: return
        for (entry in bundledManifest.addons) {
            if (!entry.enabled || entry.apiVersion > AnimaHostBridge.HOST_API_VERSION) continue
            val activeFile = activeBundleFile(entry.id)
            val state = storage.getAddonState(entry.id)
            val needsSeed = !activeFile.isFile || state.activeVersion.isNullOrBlank()
            val bundledIsNewer = state.activeVersion != null &&
                OtaHelpers.compareSemVer(entry.version, state.activeVersion) > 0
            if (!needsSeed && !bundledIsNewer) continue

            val bytes = source.readBundleBytes(entry.id, entry.bundlePath) ?: continue
            val actualSha = EngineCrypto.sha256Hex(bytes)
            if (entry.sha256.isNotBlank() && !actualSha.equals(entry.sha256, ignoreCase = true)) {
                log.w { "Bundled SHA mismatch for ${entry.id}: expected=${entry.sha256}, actual=$actualSha" }
                continue
            }

            if (activeFile.isFile && !state.activeVersion.isNullOrBlank()) {
                val prevFile = previousBundleFile(entry.id)
                prevFile.parentFile?.mkdirs()
                activeFile.copyTo(prevFile, overwrite = true)
            }

            atomicWriteFile(activeFile, bytes)
            bytecodeCache.invalidate(entry.id)
            val clearedQuarantine =
                if (state.quarantinedVersion == entry.version) state.quarantinedVersion else null
            storage.saveAddonState(
                state.copy(
                    addonId = entry.id,
                    activeVersion = entry.version,
                    activeSha256 = actualSha,
                    previousVersion = state.activeVersion ?: state.previousVersion,
                    previousSha256 = state.activeSha256 ?: state.previousSha256,
                    failureStrikes = 0,
                    quarantinedVersion = clearedQuarantine,
                ),
            )
        }
    }

    suspend fun readVerifiedActiveBundle(
        addonId: String,
        bundledVersionLookup: (String) -> String?,
    ): String? {
        val file = activeBundleFile(addonId)
        if (file.isFile) {
            val state = storage.getAddonState(addonId)
            val bytes = file.readBytes()
            val expectedSha = state.activeSha256
            if (!expectedSha.isNullOrBlank() &&
                !EngineCrypto.sha256Hex(bytes).equals(expectedSha, ignoreCase = true)
            ) {
                log.e { "Active bundle integrity check failed for $addonId; rolling back" }
                val outcome = triggerRollbackNow(addonId, state, bundledVersionLookup(addonId))
                if (outcome.rolledBack && activeBundleFile(addonId).isFile) {
                    return activeBundleFile(addonId).readText()
                }
                return null
            }
            return bytes.decodeToString()
        }
        return bundledAssetSource?.readBundleBytes(addonId)?.decodeToString()
    }

    suspend fun syncAddonEntry(entry: ManifestAddon): AddonUpdateStatus {
        if (entry.apiVersion > AnimaHostBridge.HOST_API_VERSION) {
            return AddonUpdateStatus.Failed("Requires newer app runtime")
        }

        val state = storage.getAddonState(entry.id)
        if (state.quarantinedVersion == entry.version) {
            return AddonUpdateStatus.QuarantinedSkipped(entry.version)
        }

        val activeFile = activeBundleFile(entry.id)
        val installedSha = if (activeFile.isFile) EngineCrypto.sha256Hex(activeFile.readBytes()) else null
        if (state.activeVersion != null &&
            OtaHelpers.compareSemVer(entry.version, state.activeVersion) < 0 &&
            activeFile.isFile
        ) {
            return AddonUpdateStatus.UpToDate
        }
        if (state.activeVersion == entry.version &&
            installedSha != null &&
            (entry.sha256.isBlank() || installedSha.equals(entry.sha256, ignoreCase = true))
        ) {
            return AddonUpdateStatus.UpToDate
        }

        val candidates = buildList {
            if (entry.url.isNotBlank()) add(entry.url to false)
            for (mirror in entry.mirrors) {
                if (mirror.isNotBlank() && mirror != entry.url) add(mirror to true)
            }
            OtaHelpers.deriveJsDelivrMirrorUrl(entry.url)?.let { derived ->
                if (derived != entry.url && none { it.first == derived }) add(derived to true)
            }
        }

        var lastError = "Update unavailable"
        for ((index, pair) in candidates.withIndex()) {
            val (candidateUrl, isMirror) = pair
            val etag = if (index == 0) state.etag else null
            when (val downloadResult = downloadBundle(candidateUrl, etag)) {
                BundleDownloadResult.NotModified -> {
                    if (installedSha != null &&
                        (entry.sha256.isBlank() || installedSha.equals(entry.sha256, ignoreCase = true))
                    ) {
                        return AddonUpdateStatus.UpToDate
                    }
                    lastError = "Verification mismatch"
                }

                is BundleDownloadResult.Downloaded -> {
                    val actualSha = EngineCrypto.sha256Hex(downloadResult.bytes)
                    if (entry.sha256.isNotBlank() && !actualSha.equals(entry.sha256, ignoreCase = true)) {
                        lastError = "Integrity check failed"
                        log.e { "Rejected ${entry.id} v${entry.version} from $candidateUrl: SHA mismatch" }
                        continue
                    }

                    if (activeFile.isFile && !state.activeVersion.isNullOrBlank()) {
                        val prevFile = previousBundleFile(entry.id)
                        prevFile.parentFile?.mkdirs()
                        activeFile.copyTo(prevFile, overwrite = true)
                    }

                    atomicWriteFile(activeFile, downloadResult.bytes)
                    bytecodeCache.invalidate(entry.id)

                    storage.saveAddonState(
                        AddonInstallState(
                            addonId = entry.id,
                            activeVersion = entry.version,
                            activeSha256 = actualSha,
                            previousVersion = state.activeVersion ?: state.previousVersion,
                            previousSha256 = state.activeSha256 ?: state.previousSha256,
                            etag = downloadResult.etag ?: state.etag,
                            failureStrikes = 0,
                            quarantinedVersion = null,
                        ),
                    )
                    return AddonUpdateStatus.Updated(entry.version, fromMirror = isMirror)
                }

                is BundleDownloadResult.Failed -> lastError = downloadResult.reason
            }
        }

        return AddonUpdateStatus.Failed(lastError)
    }

    suspend fun triggerRollbackNow(
        addonId: String,
        state: AddonInstallState,
        bundledVersion: String?,
    ): RollbackOutcome {
        val prevFile = previousBundleFile(addonId)
        val activeFile = activeBundleFile(addonId)
        val quarantined = state.activeVersion

        if (prevFile.isFile && !state.previousVersion.isNullOrBlank()) {
            val prevBytes = prevFile.readBytes()
            val expectedPrevSha = state.previousSha256
            if (expectedPrevSha.isNullOrBlank() ||
                EngineCrypto.sha256Hex(prevBytes).equals(expectedPrevSha, ignoreCase = true)
            ) {
                atomicWriteFile(activeFile, prevBytes)
                bytecodeCache.invalidate(addonId)
                storage.saveAddonState(
                    state.copy(
                        activeVersion = state.previousVersion,
                        activeSha256 = state.previousSha256,
                        previousVersion = null,
                        previousSha256 = null,
                        failureStrikes = 0,
                        quarantinedVersion = quarantined,
                    ),
                )
                return RollbackOutcome(
                    rolledBack = true,
                    quarantinedVersion = quarantined,
                    restoredVersion = state.previousVersion,
                    strikes = 0,
                )
            }
        }

        val bundledBytes = bundledAssetSource?.readBundleBytes(addonId)
        if (bundledBytes != null) {
            val resolvedVersion = bundledVersion ?: "bundled"
            val bundledSha = EngineCrypto.sha256Hex(bundledBytes)
            atomicWriteFile(activeFile, bundledBytes)
            bytecodeCache.invalidate(addonId)
            storage.saveAddonState(
                state.copy(
                    activeVersion = resolvedVersion,
                    activeSha256 = bundledSha,
                    failureStrikes = 0,
                    quarantinedVersion = quarantined,
                ),
            )
            return RollbackOutcome(
                rolledBack = true,
                quarantinedVersion = quarantined,
                restoredVersion = resolvedVersion,
                strikes = 0,
            )
        }

        storage.saveAddonState(
            state.copy(
                failureStrikes = OtaUpdateManager.STRIKE_THRESHOLD,
                quarantinedVersion = quarantined,
            ),
        )
        return RollbackOutcome(
            rolledBack = false,
            quarantinedVersion = quarantined,
            restoredVersion = null,
            strikes = OtaUpdateManager.STRIKE_THRESHOLD,
        )
    }

    private fun downloadBundle(url: String, etag: String?): BundleDownloadResult {
        val guardResult = runCatching { ssrfGuard?.validateUrl(url) }
        if (guardResult.isFailure) {
            return BundleDownloadResult.Failed("Blocked unsafe bundle URL")
        }
        val requestBuilder = Request.Builder()
            .url(url)
            .header("X-Anima-Client", "android/1")
            .get()
        if (!etag.isNullOrBlank()) requestBuilder.header("If-None-Match", etag)
        return try {
            httpClient.newCall(requestBuilder.build()).execute().use { response ->
                when {
                    response.code == 304 -> BundleDownloadResult.NotModified
                    response.isSuccessful -> {
                        val bytes = response.body.bytes()
                        if (bytes.isEmpty()) BundleDownloadResult.Failed("Empty response")
                        else BundleDownloadResult.Downloaded(bytes, response.header("ETag") ?: etag)
                    }
                    else -> BundleDownloadResult.Failed("HTTP ${response.code}")
                }
            }
        } catch (ioe: IOException) {
            BundleDownloadResult.Failed(ioe.message ?: "Network failure")
        }
    }

    private fun atomicWriteFile(target: File, bytes: ByteArray) {
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, "${target.name}.tmp")
        tmp.writeBytes(bytes)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                Files.move(
                    tmp.toPath(),
                    target.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE,
                )
                return
            } catch (_: IOException) {
                Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
                return
            }
        }
        if (!tmp.renameTo(target)) {
            tmp.copyTo(target, overwrite = true)
            tmp.delete()
        }
    }

    private fun sanitizeId(id: String): String =
        id.replace(Regex("[^a-zA-Z0-9._-]"), "_")

    private sealed interface BundleDownloadResult {
        data object NotModified : BundleDownloadResult
        data class Downloaded(val bytes: ByteArray, val etag: String?) : BundleDownloadResult
        data class Failed(val reason: String) : BundleDownloadResult
    }
}
