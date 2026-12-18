package com.anima.app.core.engine

import co.touchlab.kermit.Logger
import com.anima.app.core.model.MirrorRegistry
import com.anima.app.core.network.SsrfGuard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.Locale

/**
 * Manages Anima's dynamic domain mirror registry (`mirrors.json`) respecting `ttlSeconds`.
 */
class MirrorRegistryManager(
    private val storage: OtaMetadataStorage,
    private val httpClient: OkHttpClient,
    private val bundledAssetSource: BundledAddonAssetSource? = null,
    private val json: Json = defaultJson,
    private val clockMs: () -> Long = System::currentTimeMillis,
    private val ssrfGuard: SsrfGuard? = null,
) {
    private val log = Logger.withTag("MirrorRegistry")
    private val syncMutex = Mutex()

    @Volatile
    private var cachedRegistry: MirrorRegistry? = null

    suspend fun preload(): MirrorRegistry = syncMutex.withLock {
        withContext(Dispatchers.IO) {
            loadOrSeedLocked()
        }
    }

    fun getMirrors(serviceId: String): List<String> {
        val registry = cachedRegistry ?: loadBundledFallbackOnly()
        val entry = registry.services[serviceId]
            ?: registry.services[serviceId.lowercase(Locale.ROOT)]
            ?: return emptyList()
        return entry.candidates()
    }

    fun currentRegistry(): MirrorRegistry =
        cachedRegistry ?: loadBundledFallbackOnly()

    suspend fun syncIfExpired(
        mirrorsUrl: String,
        fallbackMirrorUrl: String? = OtaUpdateManager.deriveJsDelivrMirrorUrl(mirrorsUrl),
        force: Boolean = false,
    ): MirrorRegistry = syncMutex.withLock {
        withContext(Dispatchers.IO) {
            val current = loadOrSeedLocked()
            val urls = listOfNotNull(
                mirrorsUrl.takeIf { it.isNotBlank() },
                fallbackMirrorUrl?.takeIf { it.isNotBlank() && it != mirrorsUrl },
            ).distinct()
            if (urls.isEmpty()) return@withContext current

            val lastSyncMs = storage.getLastMirrorsSyncMs()
            val ttlMs = current.ttlSeconds.coerceAtLeast(60L) * 1000L
            if (!force && lastSyncMs > 0L && (clockMs() - lastSyncMs) < ttlMs) {
                return@withContext current
            }

            val cachedRaw = storage.getCachedMirrorsJson()
            val etag = storage.getMirrorsEtag()

            for ((idx, candidateUrl) in urls.withIndex()) {
                val useEtag = if (idx == 0) etag else null
                when (val outcome = fetchMirrors(candidateUrl, useEtag)) {
                    is FetchMirrorsResult.NotModified -> {
                        if (!cachedRaw.isNullOrBlank()) {
                            storage.saveMirrors(cachedRaw, etag, clockMs())
                        }
                        return@withContext current
                    }

                    is FetchMirrorsResult.Updated -> {
                        val decoded = runCatching {
                            json.decodeFromString(MirrorRegistry.serializer(), outcome.rawJson)
                        }.getOrNull()
                        if (decoded != null) {
                            storage.saveMirrors(outcome.rawJson, outcome.etag, clockMs())
                            cachedRegistry = decoded
                            return@withContext decoded
                        }
                    }

                    FetchMirrorsResult.Failed -> Unit
                }
            }
            current
        }
    }

    suspend fun syncAdditionalMirrors(mirrorsUrls: List<String>): MirrorRegistry = syncMutex.withLock {
        withContext(Dispatchers.IO) {
            var current = loadOrSeedLocked()
            val mergedServices = current.services.toMutableMap()
            var changed = false

            for (rawUrl in mirrorsUrls.map { it.trim() }.filter { it.isNotBlank() }.distinct()) {
                val mirrorFallback = OtaUpdateManager.deriveJsDelivrMirrorUrl(rawUrl)
                val candidates = listOfNotNull(rawUrl, mirrorFallback?.takeIf { it != rawUrl })
                for (url in candidates) {
                    val outcome = fetchMirrors(url, etag = null)
                    if (outcome is FetchMirrorsResult.Updated) {
                        val decoded = runCatching {
                            json.decodeFromString(MirrorRegistry.serializer(), outcome.rawJson)
                        }.getOrNull()
                        if (decoded != null) {
                            mergedServices.putAll(decoded.services)
                            changed = true
                            break
                        }
                    }
                }
            }

            if (changed) {
                val bundledServices = loadBundledOnlyOrEmpty().services
                bundledServices.forEach { (k, v) -> mergedServices.putIfAbsent(k, v) }
                current = current.copy(services = mergedServices)
                val encoded = json.encodeToString(MirrorRegistry.serializer(), current)
                storage.saveMirrors(encoded, storage.getMirrorsEtag(), clockMs())
                cachedRegistry = current
            }
            current
        }
    }

    private fun loadBundledOnlyOrEmpty(): MirrorRegistry {
        val bundledRaw = bundledAssetSource?.readMirrorsJson() ?: return MirrorRegistry()
        return runCatching { json.decodeFromString(MirrorRegistry.serializer(), bundledRaw) }
            .getOrNull()
            ?: MirrorRegistry()
    }

    private suspend fun loadOrSeedLocked(): MirrorRegistry {
        cachedRegistry?.let { return it }

        val storedRaw = storage.getCachedMirrorsJson()
        if (!storedRaw.isNullOrBlank()) {
            val decoded = runCatching {
                json.decodeFromString(MirrorRegistry.serializer(), storedRaw)
            }.getOrNull()
            if (decoded != null) {
                cachedRegistry = decoded
                return decoded
            }
        }

        val bundledRaw = bundledAssetSource?.readMirrorsJson()
        if (!bundledRaw.isNullOrBlank()) {
            val decoded = runCatching {
                json.decodeFromString(MirrorRegistry.serializer(), bundledRaw)
            }.getOrNull()
            if (decoded != null) {
                storage.saveMirrors(bundledRaw, etag = null, syncedAtEpochMs = 0L)
                cachedRegistry = decoded
                return decoded
            }
        }

        return MirrorRegistry().also { cachedRegistry = it }
    }

    private fun loadBundledFallbackOnly(): MirrorRegistry {
        cachedRegistry?.let { return it }
        val bundledRaw = bundledAssetSource?.readMirrorsJson() ?: return MirrorRegistry()
        return runCatching {
            json.decodeFromString(MirrorRegistry.serializer(), bundledRaw)
        }.getOrNull()?.also { cachedRegistry = it } ?: MirrorRegistry()
    }

    private fun fetchMirrors(url: String, etag: String?): FetchMirrorsResult {
        val guardResult = runCatching { ssrfGuard?.validateUrl(url) }
        if (guardResult.isFailure) {
            log.w { "Blocked unsafe mirrors URL $url: ${guardResult.exceptionOrNull()?.message}" }
            return FetchMirrorsResult.Failed
        }
        val reqBuilder = Request.Builder().url(url).get()
        if (!etag.isNullOrBlank()) {
            reqBuilder.header("If-None-Match", etag)
        }
        return runCatching {
            httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                when {
                    resp.code == 304 -> FetchMirrorsResult.NotModified
                    resp.isSuccessful -> {
                        val body = resp.body.string()
                        if (body.isBlank()) {
                            FetchMirrorsResult.Failed
                        } else {
                            FetchMirrorsResult.Updated(
                                rawJson = body,
                                etag = resp.header("ETag") ?: etag,
                            )
                        }
                    }

                    else -> {
                        log.w { "Mirrors fetch returned HTTP ${resp.code} from $url" }
                        FetchMirrorsResult.Failed
                    }
                }
            }
        }.onFailure { err ->
            log.w(err) { "Mirrors fetch failed for $url" }
        }.getOrDefault(FetchMirrorsResult.Failed)
    }

    private sealed interface FetchMirrorsResult {
        data object NotModified : FetchMirrorsResult
        data class Updated(val rawJson: String, val etag: String?) : FetchMirrorsResult
        data object Failed : FetchMirrorsResult
    }

    companion object {
        val defaultJson = Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
            isLenient = true
        }
    }
}
