package com.anima.app.core.engine

import com.anima.app.core.model.AnimeIdentity
import com.anima.app.core.model.AnimeMeta
import com.anima.app.core.model.CanonicalIds
import com.anima.app.core.model.CatalogDescriptor
import com.anima.app.core.model.CatalogFilter
import com.anima.app.core.model.CatalogPage
import com.anima.app.core.model.EpisodeGuide
import com.anima.app.core.model.EpisodeRef
import com.anima.app.core.model.ProgressiveEvent
import com.anima.app.core.model.ResourceEnvelope
import com.anima.app.core.model.SchedulePage
import com.anima.app.core.model.SettingField
import com.anima.app.core.model.SkipMarker
import com.anima.app.core.model.StreamBundle
import com.anima.app.core.model.StreamQueryCategory
import com.anima.app.core.model.SubtitleTrack
import com.anima.app.core.network.AnimaCronetHttpExecutor
import com.anima.app.core.network.CancelTokenRegistry
import com.anima.app.core.network.CfChallengeSolver
import com.anima.app.core.network.NoOpCfChallengeSolver
import com.anima.app.core.network.SsrfGuard
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.nullable
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient

/**
 * Sandboxed QuickJS Anima addon runtime (`apiVersion = 1`):
 * - Bounded LRU pool of max [maxWarmVms] (default `4`) warm QuickJS VMs via [AddonSessionPool]
 * - Request encoding via [AddonRequestCodec], VM execution via [AddonVmExecutor]
 * - Progressive streams delegated to [AddonStreamRunner]
 */
class AddonRuntime(
    httpClient: OkHttpClient,
    bytecodeCache: BytecodeCache,
    ssrfGuard: SsrfGuard = SsrfGuard(),
    json: Json = defaultJson,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    memoryLimitBytes: Long = DEFAULT_MEMORY_LIMIT_BYTES,
    maxStackSizeBytes: Long = DEFAULT_STACK_SIZE_BYTES,
    evalTimeoutMs: Long = DEFAULT_EVAL_TIMEOUT_MS,
    maxWarmVms: Int = DEFAULT_MAX_WARM_VMS,
    cancelTokenRegistry: CancelTokenRegistry = CancelTokenRegistry(),
    httpExecutor: AnimaCronetHttpExecutor = AnimaCronetHttpExecutor(
        baseHttpClient = httpClient,
        ssrfGuard = ssrfGuard,
        cancelTokenRegistry = cancelTokenRegistry,
    ),
    swrCacheStore: SwrCacheStore = SwrCacheStore(),
    mirrorRegistryManager: MirrorRegistryManager? = null,
    cfChallengeSolver: CfChallengeSolver = NoOpCfChallengeSolver,
) {
    private val decoder = AddonProgressiveDecoder(json)
    private val requestCodec = AddonRequestCodec(decoder, json)
    private val sessionPool = AddonSessionPool(
        bytecodeCache = bytecodeCache,
        json = json,
        memoryLimitBytes = memoryLimitBytes,
        maxStackSizeBytes = maxStackSizeBytes,
        evalTimeoutMs = evalTimeoutMs,
        maxWarmVms = maxWarmVms,
        cancelTokenRegistry = cancelTokenRegistry,
        httpExecutor = httpExecutor,
        swrCacheStore = swrCacheStore,
        mirrorRegistryManager = mirrorRegistryManager,
        cfChallengeSolver = cfChallengeSolver,
        quoteJson = decoder::jsonQuote,
    )
    private val vmExecutor = AddonVmExecutor(
        sessionPool = sessionPool,
        decoder = decoder,
        json = json,
        ioDispatcher = ioDispatcher,
        memoryLimitBytes = memoryLimitBytes,
        maxStackSizeBytes = maxStackSizeBytes,
        evalTimeoutMs = evalTimeoutMs,
        httpExecutor = httpExecutor,
        swrCacheStore = swrCacheStore,
        mirrorRegistryManager = mirrorRegistryManager,
        cfChallengeSolver = cfChallengeSolver,
        cancelTokenRegistry = cancelTokenRegistry,
    )
    private val streamRunner = AddonStreamRunner(
        sessionPool = sessionPool,
        decoder = decoder,
        cancelTokenRegistry = cancelTokenRegistry,
        json = json,
        ioDispatcher = ioDispatcher,
        budgetGraceMs = BUDGET_GRACE_MS,
    )

    suspend fun warmSessionCount(): Int = sessionPool.warmSessionCount()

    suspend fun warmSessionIds(): List<String> = sessionPool.warmSessionIds()

    suspend fun prewarm(addonId: String, bundleSource: String) {
        sessionPool.withSession(addonId, bundleSource) { /* booted & warm */ }
    }

    suspend fun supportsMethod(addonId: String, bundleSource: String, methodName: String): Boolean =
        sessionPool.withSession(addonId, bundleSource) { it.hasMethod(methodName) }

    suspend fun getSettingsSchema(addonId: String, bundleSource: String): List<SettingField> =
        vmExecutor.invokeRawList(addonId, bundleSource, "getSettingsSchema", SettingField.serializer(), DEFAULT_FAST_TIMEOUT_MS)

    suspend fun getCatalogs(addonId: String, bundleSource: String): List<CatalogDescriptor> =
        vmExecutor.invokeRawList(addonId, bundleSource, "getCatalogs", CatalogDescriptor.serializer(), DEFAULT_FAST_TIMEOUT_MS)

    suspend fun getCatalog(
        addonId: String,
        bundleSource: String,
        catalogId: String,
        page: Int = 1,
        limit: Int = 20,
        filter: CatalogFilter? = null,
        settingsJson: String = "{}",
        budgetMs: Long = DEFAULT_META_TIMEOUT_MS,
        allowStale: Boolean = true,
    ): ResourceEnvelope<CatalogPage> {
        val (cancelToken, reqJson) = requestCodec.encodeCatalog(catalogId, page, limit, filter, settingsJson, budgetMs, allowStale)
        return vmExecutor.invokeEnvelope(
            addonId, bundleSource, "getCatalog", reqJson,
            budgetMs + BUDGET_GRACE_MS, cancelToken, CatalogPage.serializer(),
        )
    }

    suspend fun getCatalogBatch(
        addonId: String,
        bundleSource: String,
        catalogIds: List<String>,
        limit: Int = 12,
        filter: CatalogFilter? = null,
        settingsJson: String = "{}",
        budgetMs: Long = DEFAULT_META_TIMEOUT_MS,
        allowStale: Boolean = true,
    ): ResourceEnvelope<Map<String, CatalogPage>> {
        val (cancelToken, reqJson) = requestCodec.encodeCatalogBatch(catalogIds, limit, filter, settingsJson, budgetMs, allowStale)
        return vmExecutor.invokeEnvelope(
            addonId, bundleSource, "getCatalogBatch", reqJson,
            budgetMs + BUDGET_GRACE_MS, cancelToken,
            MapSerializer(String.serializer(), CatalogPage.serializer()),
        )
    }

    suspend fun getSchedule(
        addonId: String,
        bundleSource: String,
        startUnix: Long? = null,
        endUnix: Long? = null,
        page: Int = 1,
        limit: Int = 50,
        sfw: Boolean? = null,
        settingsJson: String = "{}",
        budgetMs: Long = DEFAULT_META_TIMEOUT_MS,
        allowStale: Boolean = true,
    ): ResourceEnvelope<SchedulePage> {
        val (cancelToken, reqJson) = requestCodec.encodeSchedule(startUnix, endUnix, page, limit, sfw, settingsJson, budgetMs, allowStale)
        return vmExecutor.invokeEnvelope(
            addonId, bundleSource, "getSchedule", reqJson,
            budgetMs + BUDGET_GRACE_MS, cancelToken, SchedulePage.serializer(),
        )
    }

    suspend fun getMeta(
        addonId: String,
        bundleSource: String,
        id: String,
        ids: CanonicalIds? = null,
        settingsJson: String = "{}",
        budgetMs: Long = DEFAULT_META_TIMEOUT_MS,
        allowStale: Boolean = true,
    ): ResourceEnvelope<AnimeMeta?> {
        val (cancelToken, reqJson) = requestCodec.encodeIdLookup(id, ids, settingsJson, budgetMs, allowStale)
        return vmExecutor.invokeEnvelope(
            addonId, bundleSource, "getMeta", reqJson,
            budgetMs + BUDGET_GRACE_MS, cancelToken, AnimeMeta.serializer().nullable,
        )
    }

    suspend fun resolveMappings(
        addonId: String,
        bundleSource: String,
        id: String,
        ids: CanonicalIds? = null,
        settingsJson: String = "{}",
        budgetMs: Long = DEFAULT_META_TIMEOUT_MS,
        allowStale: Boolean = true,
    ): ResourceEnvelope<CanonicalIds?> {
        val (cancelToken, reqJson) = requestCodec.encodeIdLookup(id, ids, settingsJson, budgetMs, allowStale)
        return vmExecutor.invokeEnvelope(
            addonId, bundleSource, "resolveMappings", reqJson,
            budgetMs + BUDGET_GRACE_MS, cancelToken, CanonicalIds.serializer().nullable,
        )
    }

    suspend fun getEpisodes(
        addonId: String,
        bundleSource: String,
        id: String,
        ids: CanonicalIds? = null,
        includeSpecials: Boolean = true,
        includeFillerTags: Boolean = true,
        animeTitle: String? = null,
        settingsJson: String = "{}",
        budgetMs: Long = DEFAULT_META_TIMEOUT_MS,
        allowStale: Boolean = true,
    ): ResourceEnvelope<EpisodeGuide> {
        val (cancelToken, reqJson) = requestCodec.encodeEpisodes(
            id, ids, includeSpecials, includeFillerTags, animeTitle, settingsJson, budgetMs, allowStale,
        )
        return vmExecutor.invokeEnvelope(
            addonId, bundleSource, "getEpisodes", reqJson,
            budgetMs + BUDGET_GRACE_MS, cancelToken, EpisodeGuide.serializer(),
        )
    }

    suspend fun getSkipMarkers(
        addonId: String,
        bundleSource: String,
        id: String,
        ids: CanonicalIds? = null,
        episodeNumber: Int,
        episodeLengthSeconds: Int? = null,
        settingsJson: String = "{}",
        budgetMs: Long = DEFAULT_META_TIMEOUT_MS,
        allowStale: Boolean = true,
    ): ResourceEnvelope<List<SkipMarker>> {
        val (cancelToken, reqJson) = requestCodec.encodeSkipMarkers(
            id, ids, episodeNumber, episodeLengthSeconds, settingsJson, budgetMs, allowStale,
        )
        return vmExecutor.invokeEnvelope(
            addonId, bundleSource, "getSkipMarkers", reqJson,
            budgetMs + BUDGET_GRACE_MS, cancelToken, ListSerializer(SkipMarker.serializer()),
        )
    }

    suspend fun resolveStreams(
        addonId: String,
        bundleSource: String,
        anime: AnimeIdentity,
        episode: EpisodeRef,
        category: StreamQueryCategory = StreamQueryCategory.SUB,
        settingsJson: String = "{}",
        budgetMs: Long = DEFAULT_STREAM_TIMEOUT_MS,
        allowStale: Boolean = true,
        onEvent: (ProgressiveEvent) -> Unit = {},
    ): ResourceEnvelope<StreamBundle> {
        val (cancelToken, reqJson) = requestCodec.encodeStreams(anime, episode, category, settingsJson, budgetMs, allowStale)
        return vmExecutor.invokeSinkEnvelope(
            addonId, bundleSource, "resolveStreams", reqJson,
            budgetMs + BUDGET_GRACE_MS, cancelToken, StreamBundle.serializer(), onEvent,
        )
    }

    fun streamStreams(
        addonId: String,
        bundleSource: String,
        anime: AnimeIdentity,
        episode: EpisodeRef,
        category: StreamQueryCategory = StreamQueryCategory.SUB,
        settingsJson: String = "{}",
        budgetMs: Long = DEFAULT_STREAM_TIMEOUT_MS,
        allowStale: Boolean = true,
    ): Flow<ProgressiveEvent> = streamRunner.streamStreams(
        addonId, bundleSource, anime, episode, category, settingsJson, budgetMs, allowStale,
    )

    suspend fun resolveSubtitles(
        addonId: String,
        bundleSource: String,
        anime: AnimeIdentity,
        episode: EpisodeRef,
        preferredLanguages: List<String> = listOf("en"),
        settingsJson: String = "{}",
        budgetMs: Long = DEFAULT_STREAM_TIMEOUT_MS,
        allowStale: Boolean = true,
        onEvent: (ProgressiveEvent) -> Unit = {},
    ): ResourceEnvelope<List<SubtitleTrack>> {
        val (cancelToken, reqJson) = requestCodec.encodeSubtitles(anime, episode, preferredLanguages, settingsJson, budgetMs, allowStale)
        return vmExecutor.invokeSinkEnvelope(
            addonId, bundleSource, "resolveSubtitles", reqJson,
            budgetMs + BUDGET_GRACE_MS, cancelToken, ListSerializer(SubtitleTrack.serializer()), onEvent,
        )
    }

    fun streamSubtitles(
        addonId: String,
        bundleSource: String,
        anime: AnimeIdentity,
        episode: EpisodeRef,
        preferredLanguages: List<String> = listOf("en"),
        settingsJson: String = "{}",
        budgetMs: Long = DEFAULT_STREAM_TIMEOUT_MS,
        allowStale: Boolean = true,
    ): Flow<ProgressiveEvent> = streamRunner.streamSubtitles(
        addonId, bundleSource, anime, episode, preferredLanguages, settingsJson, budgetMs, allowStale,
    )

    suspend fun evaluateRaw(
        addonId: String,
        code: String,
        asModule: Boolean = false,
    ): String? = vmExecutor.evaluateRaw(addonId, code, asModule)

    fun invalidateAddon(addonId: String) = sessionPool.invalidateAddon(addonId)

    fun closeAll() = sessionPool.closeAll()

    companion object {
        const val DEFAULT_MEMORY_LIMIT_BYTES = 64L * 1024L * 1024L
        const val DEFAULT_STACK_SIZE_BYTES = 512L * 1024L
        const val DEFAULT_EVAL_TIMEOUT_MS = 60_000L
        const val DEFAULT_MAX_WARM_VMS = 4
        const val DEFAULT_FAST_TIMEOUT_MS = 3_000L
        const val DEFAULT_META_TIMEOUT_MS = 8_000L
        const val DEFAULT_STREAM_TIMEOUT_MS = 16_000L
        private const val BUDGET_GRACE_MS = 1_500L

        val defaultJson = Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
            isLenient = true
        }
    }
}
