package com.anima.app.core.engine

import com.anima.app.core.model.ProgressiveEvent
import com.anima.app.core.model.ResourceEnvelope
import com.anima.app.core.network.AnimaCronetHttpExecutor
import com.anima.app.core.network.CancelTokenRegistry
import com.anima.app.core.network.CfChallengeSolver
import com.dokar.quickjs.QuickJs
import com.dokar.quickjs.binding.function
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/**
 * Handles QuickJS VM execution, JSON envelope serialization, sink event bridging,
 * and isolated one-shot evaluation setup/teardown for [AddonRuntime].
 */
internal class AddonVmExecutor(
    private val sessionPool: AddonSessionPool,
    private val decoder: AddonProgressiveDecoder,
    private val json: Json,
    private val ioDispatcher: CoroutineDispatcher,
    private val memoryLimitBytes: Long,
    private val maxStackSizeBytes: Long,
    private val evalTimeoutMs: Long,
    private val httpExecutor: AnimaCronetHttpExecutor,
    private val swrCacheStore: SwrCacheStore,
    private val mirrorRegistryManager: MirrorRegistryManager?,
    private val cfChallengeSolver: CfChallengeSolver,
    private val cancelTokenRegistry: CancelTokenRegistry,
) {
    suspend fun <T> invokeRawList(
        addonId: String,
        bundleSource: String,
        methodName: String,
        itemSerializer: KSerializer<T>,
        timeoutMs: Long,
    ): List<T> = sessionPool.withSession(addonId, bundleSource) { session ->
        if (!session.hasMethod(methodName)) return@withSession emptyList()
        val raw = session.invoke(methodName, reqJson = null, timeoutMs = timeoutMs)
        if (raw.isBlank() || raw == "null") return@withSession emptyList()
        json.decodeFromString(ListSerializer(itemSerializer), raw)
    }

    suspend fun <T> invokeEnvelope(
        addonId: String,
        bundleSource: String,
        methodName: String,
        reqJson: String,
        timeoutMs: Long,
        cancelToken: String,
        dataSerializer: KSerializer<T>,
    ): ResourceEnvelope<T> {
        val raw = sessionPool.withSession(addonId, bundleSource) { session ->
            session.invoke(methodName, reqJson, timeoutMs, cancelToken)
        }
        return json.decodeFromString(ResourceEnvelope.serializer(dataSerializer), raw)
    }

    suspend fun <T> invokeSinkEnvelope(
        addonId: String,
        bundleSource: String,
        methodName: String,
        reqJson: String,
        timeoutMs: Long,
        cancelToken: String,
        dataSerializer: KSerializer<T>,
        onEvent: (ProgressiveEvent) -> Unit,
    ): ResourceEnvelope<T> {
        val raw = sessionPool.withSession(addonId, bundleSource) { session ->
            session.invoke(
                methodName = methodName,
                reqJson = reqJson,
                timeoutMs = timeoutMs,
                cancelToken = cancelToken,
                onSinkEventJson = { evJson -> decoder.parseProgressiveEvent(evJson, addonId)?.let(onEvent) },
            )
        }
        return json.decodeFromString(ResourceEnvelope.serializer(dataSerializer), raw)
    }

    suspend fun evaluateRaw(
        addonId: String,
        code: String,
        asModule: Boolean = false,
    ): String? = withContext(ioDispatcher) {
        withTimeout(evalTimeoutMs) {
            val qjs = QuickJs.create(jobDispatcher = ioDispatcher)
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
                var captured: String? = null
                qjs.function("__animaReturn") { args ->
                    captured = args.getOrNull(0)?.toString()
                    Unit
                }
                val direct = qjs.evaluate<String?>(code = code, asModule = asModule)
                captured ?: direct
            } finally {
                qjs.close()
            }
        }
    }
}
