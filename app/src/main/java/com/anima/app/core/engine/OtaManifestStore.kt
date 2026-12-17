package com.anima.app.core.engine

import co.touchlab.kermit.Logger
import com.anima.app.core.model.AddonManifest
import com.anima.app.core.model.ManifestAddon
import com.anima.app.core.network.SsrfGuard
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request

internal data class ManifestFetchResult(
    val manifest: AddonManifest?,
    val fromCache: Boolean,
    val fromMirror: Boolean,
)

internal class OtaManifestStore(
    private val httpClient: OkHttpClient,
    private val storage: OtaMetadataStorage,
    private val json: Json,
    private val clockMs: () -> Long,
    private val bundledAssetSource: BundledAddonAssetSource?,
    private val ssrfGuard: SsrfGuard?,
) {
    private val log = Logger.withTag("AnimaOtaManifests")

    @Volatile
    private var cachedBundledManifest: AddonManifest? = null

    fun loadBundledManifest(): AddonManifest? {
        cachedBundledManifest?.let { return it }
        val source = bundledAssetSource ?: return null
        val raw = source.readManifestJson() ?: return null
        val decoded = runCatching {
            json.decodeFromString(AddonManifest.serializer(), raw)
        }.getOrNull() ?: return null
        val normalized = decoded.copy(
            addons = decoded.addons.map { it.copy(isCore = true, isRemovable = false) },
        )
        cachedBundledManifest = normalized
        return normalized
    }

    suspend fun seedBundledManifest(): AddonManifest? {
        val source = bundledAssetSource ?: return null
        val bundledManifest = loadBundledManifest() ?: return null
        bundledManifest.addons.firstOrNull()?.let { source.hasLogo(it.id) }

        if (bundledManifest.minHostApi > AnimaHostBridge.HOST_API_VERSION) {
            log.e { "Bundled manifest requires minHostApi=${bundledManifest.minHostApi}" }
            return null
        }

        val existingCachedRaw = storage.getCachedManifestJson()
        if (existingCachedRaw.isNullOrBlank()) {
            storage.saveManifest(
                json.encodeToString(AddonManifest.serializer(), bundledManifest),
                etag = null,
                syncedAtEpochMs = 0L,
            )
            return bundledManifest
        }

        val cachedManifest = runCatching {
            json.decodeFromString(AddonManifest.serializer(), existingCachedRaw)
        }.getOrNull() ?: return bundledManifest

        val bundledIsNewerManifest =
            OtaHelpers.compareSemVer(bundledManifest.version, cachedManifest.version) > 0
        val cachedById = cachedManifest.addons.associateBy { it.id }.toMutableMap()
        var upgradedManifest = bundledIsNewerManifest
        for (bundledEntry in bundledManifest.addons) {
            val existingEntry = cachedById[bundledEntry.id]
            if (existingEntry == null ||
                !existingEntry.isCore ||
                OtaHelpers.compareSemVer(bundledEntry.version, existingEntry.version) > 0
            ) {
                cachedById[bundledEntry.id] = bundledEntry
                upgradedManifest = true
            }
        }
        if (upgradedManifest) {
            val mergedAddons = cachedById.values.toList()
            val preferredOrder =
                if (bundledIsNewerManifest) bundledManifest.resourceIndex else cachedManifest.resourceIndex
            val merged = cachedManifest.copy(
                version = if (bundledIsNewerManifest) bundledManifest.version else cachedManifest.version,
                minHostApi = maxOf(cachedManifest.minHostApi, bundledManifest.minHostApi),
                mirrorsUrl = bundledManifest.mirrorsUrl ?: cachedManifest.mirrorsUrl,
                resourceIndex = OtaHelpers.buildResourceIndex(mergedAddons, preferredOrder),
                addons = mergedAddons,
            )
            storage.saveManifest(
                json.encodeToString(AddonManifest.serializer(), merged),
                etag = null,
                syncedAtEpochMs = 0L,
            )
        }
        return bundledManifest
    }

    suspend fun fetchRepoManifest(
        repoUrl: String,
        mirrorUrl: String?,
        isPrimary: Boolean,
    ): ManifestFetchResult {
        val candidates = listOfNotNull(
            repoUrl to false,
            mirrorUrl?.takeIf { it.isNotBlank() && it != repoUrl }?.let { it to true },
        )
        val cachedEtag = if (isPrimary) storage.getManifestEtag() else storage.getRepoManifestEtag(repoUrl)
        val cachedRaw = if (isPrimary) storage.getCachedManifestJson() else storage.getCachedRepoManifestJson(repoUrl)

        for ((url, isMirror) in candidates) {
            val useEtag = if (!isMirror) cachedEtag else null
            when (val res = fetchManifestHttp(url, useEtag)) {
                HttpManifestResult.NotModified -> {
                    val decoded = cachedRaw?.let(::decodeManifestOrNull)
                    if (decoded != null) {
                        return ManifestFetchResult(decoded, fromCache = true, fromMirror = isMirror)
                    }
                }

                is HttpManifestResult.Fetched -> {
                    val decoded = decodeManifestOrNull(res.rawJson)
                    if (decoded == null) {
                        log.w { "Ignoring malformed/incompatible Anima manifest from $url" }
                        continue
                    }
                    if (isPrimary) {
                        storage.saveManifest(res.rawJson, res.etag, clockMs())
                    } else {
                        storage.saveRepoManifest(repoUrl, res.rawJson, res.etag, clockMs())
                    }
                    return ManifestFetchResult(decoded, fromCache = false, fromMirror = isMirror)
                }

                HttpManifestResult.Failed -> Unit
            }
        }

        val fallbackCached = cachedRaw?.let(::decodeManifestOrNull)
        return ManifestFetchResult(fallbackCached, fromCache = fallbackCached != null, fromMirror = false)
    }

    suspend fun saveMergedManifest(manifest: AddonManifest, etag: String?) {
        storage.saveManifest(
            json.encodeToString(AddonManifest.serializer(), manifest),
            etag,
            clockMs(),
        )
    }

    suspend fun upsertActiveManifestEntry(entry: ManifestAddon) {
        val cached = readCachedManifest() ?: AddonManifest()
        val updatedAddons = cached.addons.filterNot { it.id == entry.id } + entry
        val merged = cached.copy(
            resourceIndex = OtaHelpers.buildResourceIndex(updatedAddons, cached.resourceIndex),
            addons = updatedAddons,
        )
        saveMergedManifest(merged, storage.getManifestEtag())
    }

    suspend fun readCachedManifest(): AddonManifest? {
        val raw = storage.getCachedManifestJson() ?: return null
        return runCatching { json.decodeFromString(AddonManifest.serializer(), raw) }.getOrNull()
    }

    fun decodeManifestOrNull(rawJson: String): AddonManifest? =
        runCatching {
            val decoded = json.decodeFromString(AddonManifest.serializer(), rawJson)
            if (decoded.schemaVersion != 1 || decoded.minHostApi > AnimaHostBridge.HOST_API_VERSION) {
                log.w { "Incompatible manifest schema=${decoded.schemaVersion}, minHostApi=${decoded.minHostApi}" }
                return null
            }
            decoded
        }.getOrNull()

    fun mergeRepoManifests(results: List<ManifestFetchResult>): AddonManifest {
        val first = results.firstNotNullOfOrNull { it.manifest } ?: return AddonManifest()
        if (results.size == 1) return first

        val mergedAddons = linkedMapOf<String, ManifestAddon>()
        for (res in results) {
            val manifest = res.manifest ?: continue
            for (addon in manifest.addons) {
                val existing = mergedAddons[addon.id]
                if (existing == null || OtaHelpers.compareSemVer(addon.version, existing.version) > 0) {
                    mergedAddons[addon.id] = addon
                }
            }
        }
        val addonsList = mergedAddons.values.toList()
        return first.copy(
            resourceIndex = OtaHelpers.buildResourceIndex(addonsList, first.resourceIndex),
            addons = addonsList,
        )
    }

    private fun fetchManifestHttp(url: String, etag: String?): HttpManifestResult {
        val guardResult = runCatching { ssrfGuard?.validateUrl(url) }
        if (guardResult.isFailure) {
            log.w { "Blocked unsafe manifest URL $url: ${guardResult.exceptionOrNull()?.message}" }
            return HttpManifestResult.Failed
        }
        val requestBuilder = Request.Builder()
            .url(url)
            .header("X-Anima-Client", "android/1")
            // TODO(post-release): Attach X-Anima-Integrity token from Play Integrity when enabled
            .get()
        if (!etag.isNullOrBlank()) requestBuilder.header("If-None-Match", etag)
        return runCatching {
            httpClient.newCall(requestBuilder.build()).execute().use { response ->
                when {
                    response.code == 304 -> HttpManifestResult.NotModified
                    response.isSuccessful -> {
                        val body = response.body.string()
                        if (body.isBlank()) HttpManifestResult.Failed
                        else HttpManifestResult.Fetched(body, response.header("ETag") ?: etag)
                    }
                    else -> HttpManifestResult.Failed
                }
            }
        }.onFailure { err ->
            log.w(err) { "Manifest request failed for $url" }
        }.getOrDefault(HttpManifestResult.Failed)
    }

    private sealed interface HttpManifestResult {
        data object NotModified : HttpManifestResult
        data class Fetched(val rawJson: String, val etag: String?) : HttpManifestResult
        data object Failed : HttpManifestResult
    }
}
