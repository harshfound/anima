package com.anima.app.core.engine

import co.touchlab.kermit.Logger
import com.anima.app.core.network.AnimaCronetHttpExecutor
import com.anima.app.core.network.CancelTokenRegistry
import com.anima.app.core.network.CfChallengeSolver
import com.dokar.quickjs.ModuleLoader
import com.dokar.quickjs.QuickJs
import com.dokar.quickjs.binding.function
import kotlinx.coroutines.ExecutorCoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.coroutineContext

@Serializable
internal data class AddonIntrospection(
    val apiVersion: Int = 1,
    val methods: List<String> = emptyList(),
)

/**
 * Single warm QuickJS VM instance isolated on its own single-threaded dispatcher.
 */
internal class WarmAddonSession(
    val addonId: String,
    val sha256: String,
    private val bundleSource: String,
    private val json: Json,
    private val memoryLimitBytes: Long,
    private val maxStackSizeBytes: Long,
    private val evalTimeoutMs: Long,
    private val cancelTokenRegistry: CancelTokenRegistry,
    private val httpExecutor: AnimaCronetHttpExecutor,
    private val swrCacheStore: SwrCacheStore,
    private val mirrorRegistryManager: MirrorRegistryManager?,
    private val cfChallengeSolver: CfChallengeSolver,
    private val quoteJson: (String) -> String,
    private val moduleLoaderFactory: (addonId: String, moduleName: String, sha256: String, source: String) -> ModuleLoader,
    private val onFailureInvalidate: (addonId: String, session: WarmAddonSession) -> Unit,
) {
    private val log = Logger.withTag("WarmAddonSession")
    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "anima-qjs-$addonId").apply { isDaemon = true }
    }
    private val dispatcher: ExecutorCoroutineDispatcher = executor.asCoroutineDispatcher()
    private val callMutex = Mutex()
    private val activeSinks = ConcurrentHashMap<String, (String) -> Unit>()
    private val pendingReturns = ConcurrentHashMap<String, String?>()

    val inFlightCount = AtomicInteger(0)

    @Volatile
    var lastAccessedNs: Long = System.nanoTime()
        private set

    fun touch() {
        lastAccessedNs = System.nanoTime()
    }

    private var quickJs: QuickJs? = null
    private var supportedMethods: Set<String> = emptySet()
    private var callSeq: Long = 0L

    @Volatile
    var closed: Boolean = false
        private set

    suspend fun ensureBooted() {
        callMutex.withLock {
            if (closed) throw IllegalStateException("Session for $addonId is closed")
            if (quickJs != null) return
            withContext(dispatcher) { bootLocked() }
        }
    }

    fun hasMethod(methodName: String): Boolean = methodName in supportedMethods

    private suspend fun bootLocked() {
        val moduleName = "anima/addons/$addonId.mjs"
        val loader = moduleLoaderFactory(addonId, moduleName, sha256, bundleSource)
        val qjs = QuickJs.create(jobDispatcher = dispatcher, moduleLoader = loader)
        try {
            qjs.memoryLimit = memoryLimitBytes
            qjs.maxStackSize = maxStackSizeBytes
            qjs.evaluationTimeoutMillis = evalTimeoutMs

            AnimaHostBridge(
                addonId = addonId,
                httpExecutor = httpExecutor,
                swrCacheStore = swrCacheStore,
                mirrorRegistryManager = mirrorRegistryManager,
                cfChallengeSolver = cfChallengeSolver,
                cancelTokenRegistry = cancelTokenRegistry,
                json = json,
            ).attach(qjs)

            qjs.function("__animaSinkEmit") { args ->
                val sinkId = args.getOrNull(0)?.toString()
                val payload = args.getOrNull(1)?.toString()
                if (sinkId != null && payload != null) activeSinks[sinkId]?.invoke(payload)
                Unit
            }

            qjs.function("__animaReturn") { args ->
                val callId = args.getOrNull(0)?.toString()
                val payload = args.getOrNull(1)?.toString()
                if (callId != null) pendingReturns[callId] = payload ?: "null"
                Unit
            }

            val bootScript = """
                import * as mod from "$moduleName";
                const addon = mod.default ?? mod.addon ?? mod;
                if (!addon || typeof addon !== "object") {
                    throw new Error("Bundle '$addonId' did not export a default AnimaAddon");
                }
                globalThis.__ANIMA_ADDON__ = addon;
                const methods = [
                    "getSettingsSchema", "getCatalogs", "getCatalog", "getCatalogBatch",
                    "getSchedule", "getMeta", "resolveMappings", "getEpisodes",
                    "getSkipMarkers", "resolveStreams", "resolveSubtitles"
                ].filter((m) => typeof addon[m] === "function");
                __animaReturn("__boot__", JSON.stringify({
                    apiVersion: Number(addon.apiVersion || 1),
                    methods
                }));
            """.trimIndent()

            qjs.evaluate<Unit>(code = bootScript, filename = "boot_$addonId.mjs", asModule = true)

            val introJson = pendingReturns.remove("__boot__") ?: "{}"
            val intro = runCatching {
                json.decodeFromString(AddonIntrospection.serializer(), introJson)
            }.getOrDefault(AddonIntrospection())

            if (intro.apiVersion > AnimaHostBridge.HOST_API_VERSION) {
                throw IllegalStateException(
                    "Addon '$addonId' requires AnimaHost apiVersion=${intro.apiVersion} (host=${AnimaHostBridge.HOST_API_VERSION})",
                )
            }

            supportedMethods = intro.methods.toSet()
            quickJs = qjs
        } catch (t: Throwable) {
            runCatching { qjs.close() }
            throw t
        }
    }

    suspend fun invoke(
        methodName: String,
        reqJson: String?,
        timeoutMs: Long,
        cancelToken: String? = null,
        onSinkEventJson: ((String) -> Unit)? = null,
    ): String {
        val parentJob = coroutineContext[Job]
        val cancelListener = parentJob?.invokeOnCompletion { cause ->
            if (cause != null) cancelTokenRegistry.cancel(cancelToken)
        }
        try {
            return callMutex.withLock {
                if (closed) throw IllegalStateException("Session for $addonId is closed")
                withContext(dispatcher) {
                    if (quickJs == null) bootLocked()
                    val qjs = quickJs ?: throw IllegalStateException("QuickJS not booted for $addonId")
                    if (methodName !in supportedMethods) {
                        throw NoSuchMethodException("Addon '$addonId' does not implement $methodName()")
                    }

                    val callId = "c_${++callSeq}"
                    val sinkId = if (onSinkEventJson != null) {
                        "s_$callSeq".also { activeSinks[it] = onSinkEventJson }
                    } else {
                        null
                    }

                    try {
                        withTimeout(timeoutMs.coerceAtLeast(500L)) {
                            val argBlock = if (reqJson == null) {
                                "const req = undefined;"
                            } else {
                                "const req = JSON.parse(${quoteJson(reqJson)});"
                            }
                            val sinkBlock = if (sinkId != null) {
                                """
                                if (req && typeof req === "object") {
                                    req.sink = {
                                        emit: (ev) => __animaSinkEmit(${quoteJson(sinkId)}, JSON.stringify(ev))
                                    };
                                }
                                """.trimIndent()
                            } else {
                                ""
                            }
                            val callScript = """
                                const addon = globalThis.__ANIMA_ADDON__;
                                $argBlock
                                $sinkBlock
                                const res = await addon[${quoteJson(methodName)}](req);
                                __animaReturn(${quoteJson(callId)}, JSON.stringify(res === undefined ? null : res));
                            """.trimIndent()

                            qjs.evaluate<Unit>(
                                code = callScript,
                                filename = "call_${addonId}_${methodName}_$callSeq.mjs",
                                asModule = true,
                            )
                            pendingReturns.remove(callId) ?: "null"
                        }
                    } catch (t: Throwable) {
                        onFailureInvalidate(addonId, this@WarmAddonSession)
                        throw t
                    } finally {
                        if (sinkId != null) activeSinks.remove(sinkId)
                        pendingReturns.remove(callId)
                    }
                }
            }
        } finally {
            cancelListener?.dispose()
            cancelTokenRegistry.clear(cancelToken)
        }
    }

    fun close() {
        if (closed) return
        closed = true
        activeSinks.clear()
        pendingReturns.clear()
        val qjs = quickJs
        quickJs = null
        if (qjs != null) {
            runCatching {
                executor.execute { runCatching { qjs.close() } }
            }.onFailure { err ->
                log.w(err) { "Failed scheduling QuickJS close for $addonId" }
            }
        }
        executor.shutdown()
    }
}
