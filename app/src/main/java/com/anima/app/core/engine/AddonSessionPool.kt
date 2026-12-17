package com.anima.app.core.engine

import com.anima.app.core.network.AnimaCronetHttpExecutor
import com.anima.app.core.network.CancelTokenRegistry
import com.anima.app.core.network.CfChallengeSolver
import com.dokar.quickjs.ModuleContent
import com.dokar.quickjs.ModuleImportType
import com.dokar.quickjs.ModuleLoader
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json

/**
 * Bounded LRU pool of warm QuickJS VM sessions keyed by `(addonId, sha256)`,
 * enforcing single-threaded VM execution, [BytecodeCache], and cooperative cancellation.
 */
internal class AddonSessionPool(
    private val bytecodeCache: BytecodeCache,
    private val json: Json,
    private val memoryLimitBytes: Long,
    private val maxStackSizeBytes: Long,
    private val evalTimeoutMs: Long,
    private val maxWarmVms: Int,
    private val cancelTokenRegistry: CancelTokenRegistry,
    private val httpExecutor: AnimaCronetHttpExecutor,
    private val swrCacheStore: SwrCacheStore,
    private val mirrorRegistryManager: MirrorRegistryManager?,
    private val cfChallengeSolver: CfChallengeSolver,
    private val quoteJson: (String) -> String,
) {
    private val sessionsMutex = Mutex()
    private val sessions = object : LinkedHashMap<String, WarmAddonSession>(8, 0.75f, true) {}

    suspend fun warmSessionCount(): Int = sessionsMutex.withLock { sessions.size }

    suspend fun warmSessionIds(): List<String> = sessionsMutex.withLock { sessions.keys.toList() }

    suspend fun <R> withSession(
        addonId: String,
        bundleSource: String,
        block: suspend (WarmAddonSession) -> R,
    ): R {
        val session = acquireSession(addonId, bundleSource)
        try {
            session.ensureBooted()
            return block(session)
        } finally {
            session.inFlightCount.decrementAndGet()
            session.touch()
            trimIdleSessions()
        }
    }

    fun invalidateAddon(addonId: String) {
        val toClose = synchronized(sessions) { sessions.remove(addonId) }
        toClose?.close()
    }

    fun closeAll() {
        val toClose = synchronized(sessions) {
            val list = sessions.values.toList()
            sessions.clear()
            list
        }
        toClose.forEach { it.close() }
    }

    private fun invalidateSessionIfMatches(addonId: String, session: WarmAddonSession) {
        val removed = synchronized(sessions) {
            if (sessions[addonId] === session) sessions.remove(addonId) else null
        }
        removed?.close()
    }

    private fun trimIdleSessions() {
        val cap = maxWarmVms.coerceAtLeast(1)
        val toClose = synchronized(sessions) {
            if (sessions.size <= cap) return@synchronized emptyList()
            val evicted = mutableListOf<WarmAddonSession>()
            val idleOldestFirst = sessions.entries
                .filter { it.value.inFlightCount.get() == 0 }
                .sortedBy { it.value.lastAccessedNs }
            var remainingSize = sessions.size
            for ((key, _) in idleOldestFirst) {
                if (remainingSize <= cap) break
                sessions.remove(key)?.let {
                    evicted += it
                    remainingSize--
                }
            }
            evicted
        }
        toClose.forEach { it.close() }
    }

    private suspend fun acquireSession(
        addonId: String,
        bundleSource: String,
    ): WarmAddonSession {
        val sha256 = EngineCrypto.sha256Hex(bundleSource)
        var evictedList: List<WarmAddonSession> = emptyList()

        val selected = sessionsMutex.withLock {
            val existing = synchronized(sessions) { sessions[addonId] }
            if (existing != null && !existing.closed && existing.sha256 == sha256) {
                existing.inFlightCount.incrementAndGet()
                existing.touch()
                existing
            } else {
                val created = WarmAddonSession(
                    addonId = addonId,
                    sha256 = sha256,
                    bundleSource = bundleSource,
                    json = json,
                    memoryLimitBytes = memoryLimitBytes,
                    maxStackSizeBytes = maxStackSizeBytes,
                    evalTimeoutMs = evalTimeoutMs,
                    cancelTokenRegistry = cancelTokenRegistry,
                    httpExecutor = httpExecutor,
                    swrCacheStore = swrCacheStore,
                    mirrorRegistryManager = mirrorRegistryManager,
                    cfChallengeSolver = cfChallengeSolver,
                    quoteJson = quoteJson,
                    moduleLoaderFactory = ::createModuleLoader,
                    onFailureInvalidate = ::invalidateSessionIfMatches,
                ).also {
                    it.inFlightCount.incrementAndGet()
                    it.touch()
                }
                synchronized(sessions) {
                    val toEvict = mutableListOf<WarmAddonSession>()
                    sessions.remove(addonId)?.let { toEvict += it }
                    val cap = maxWarmVms.coerceAtLeast(1)
                    if (sessions.size >= cap) {
                        val idleOldestFirst = sessions.entries
                            .filter { it.value.inFlightCount.get() == 0 }
                            .sortedBy { it.value.lastAccessedNs }
                        for ((candidateKey, _) in idleOldestFirst) {
                            if (sessions.size < cap) break
                            sessions.remove(candidateKey)?.let { toEvict += it }
                        }
                    }
                    sessions[addonId] = created
                    evictedList = toEvict
                }
                created
            }
        }

        evictedList.forEach { it.close() }
        return selected
    }

    private fun createModuleLoader(
        addonId: String,
        moduleName: String,
        sourceSha256: String,
        bundleSource: String,
    ): ModuleLoader = object : ModuleLoader {
        override fun load(name: String, type: ModuleImportType): ModuleContent? {
            if (name != moduleName || type != ModuleImportType.Js) return null
            val cachedBytecode = bytecodeCache.get(addonId, sourceSha256)
            return if (cachedBytecode != null) {
                ModuleContent.Bytecode(cachedBytecode)
            } else {
                ModuleContent.Source(bundleSource)
            }
        }

        override fun onCompiled(name: String, bytecode: ByteArray) {
            if (name == moduleName) bytecodeCache.put(addonId, sourceSha256, bytecode)
        }

        override fun onLoadFailed(name: String, type: ModuleImportType) {
            if (name == moduleName) bytecodeCache.invalidate(addonId)
        }
    }
}
