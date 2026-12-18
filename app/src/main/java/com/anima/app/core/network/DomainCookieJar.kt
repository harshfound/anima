package com.anima.app.core.network

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.Locale

/**
 * Persistent domain-scoped [CookieJar] shared across OkHttp 5, Cronet/HttpEngine, AnimaHostBridge,
 * and Media3 DataSources, locking solved Cloudflare `cf_clearance` User-Agents per domain.
 *
 * Disk hydration and persistence never block UI/startup threads: initial hydration runs eagerly in
 * the background (guarded lazily on first access), and disk writes are coalesced onto a single
 * background writer executor.
 */
class DomainCookieJar(
    private val storageFile: File? = null,
    private val nowMs: () -> Long = System::currentTimeMillis,
) : CookieJar {
    private val json = Json { ignoreUnknownKeys = true }
    private val cookieStore = ConcurrentHashMap<String, ConcurrentHashMap<String, StoredCookie>>()
    private val clearedUserAgents = ConcurrentHashMap<String, ClearedAgentEntry>()

    private val loadedFromDisk = AtomicBoolean(storageFile == null)
    private val loadLock = Any()
    private val persistPending = AtomicBoolean(false)
    private val persistWriteLock = Any()

    init {
        if (storageFile != null) {
            ioExecutor.execute { ensureLoaded() }
        }
    }

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        if (cookies.isEmpty()) return
        ensureLoaded()
        val now = nowMs()
        var mutated = false
        for (cookie in cookies) {
            val domain = cookie.domain.lowercase(Locale.ROOT)
            val domainBucket = cookieStore.getOrPut(domain) { ConcurrentHashMap() }
            val key = "${cookie.name}|${cookie.path}"
            if (cookie.expiresAt <= now) {
                if (domainBucket.remove(key) != null) mutated = true
            } else {
                domainBucket[key] = StoredCookie.fromOkHttp(cookie)
                mutated = true
            }
        }
        if (mutated) schedulePersist()
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        ensureLoaded()
        val now = nowMs()
        val matched = mutableListOf<Cookie>()
        var expiredRemoved = false

        for ((_, bucket) in cookieStore) {
            val it = bucket.entries.iterator()
            while (it.hasNext()) {
                val entry = it.next()
                if (entry.value.expiresAt <= now) {
                    it.remove()
                    expiredRemoved = true
                    continue
                }
                val okCookie = entry.value.toOkHttpCookie()
                if (okCookie.matches(url)) {
                    matched += okCookie
                }
            }
        }
        if (expiredRemoved) schedulePersist()
        return matched
    }

    fun addFromSetCookieHeaders(rawUrl: String, setCookieHeaders: List<String>) {
        val httpUrl = rawUrl.toHttpUrlOrNull() ?: return
        if (setCookieHeaders.isEmpty()) return
        val parsed = setCookieHeaders.mapNotNull { Cookie.parse(httpUrl, it) }
        saveFromResponse(httpUrl, parsed)
    }

    fun importRawCookieHeader(rawUrl: String, rawCookieHeader: String) {
        val httpUrl = rawUrl.toHttpUrlOrNull() ?: return
        val host = httpUrl.host.lowercase(Locale.ROOT)
        val cookies = rawCookieHeader.split(';')
            .mapNotNull { part ->
                val eq = part.indexOf('=')
                if (eq <= 0) return@mapNotNull null
                val name = part.substring(0, eq).trim()
                val value = part.substring(eq + 1).trim()
                if (name.isBlank()) return@mapNotNull null
                Cookie.Builder()
                    .name(name)
                    .value(value)
                    .domain(host)
                    .path("/")
                    .expiresAt(nowMs() + DEFAULT_IMPORTED_COOKIE_TTL_MS)
                    .build()
            }
        saveFromResponse(httpUrl, cookies)
    }

    fun cookieHeaderFor(rawUrl: String): String? {
        val httpUrl = rawUrl.toHttpUrlOrNull() ?: return null
        val cookies = loadForRequest(httpUrl)
        if (cookies.isEmpty()) return null
        return cookies.joinToString("; ") { "${it.name}=${it.value}" }
    }

    fun setClearedUserAgent(domainOrUrl: String, userAgent: String, ttlMs: Long = DEFAULT_IMPORTED_COOKIE_TTL_MS) {
        ensureLoaded()
        val host = domainOrUrl.toHttpUrlOrNull()?.host?.lowercase(Locale.ROOT)
            ?: domainOrUrl.trim().lowercase(Locale.ROOT)
        if (host.isBlank() || userAgent.isBlank()) return
        clearedUserAgents[host] = ClearedAgentEntry(
            domain = host,
            userAgent = userAgent,
            expiresAtMs = nowMs() + ttlMs,
        )
        schedulePersist()
    }

    fun getClearedUserAgent(rawUrl: String): String? {
        ensureLoaded()
        val host = rawUrl.toHttpUrlOrNull()?.host?.lowercase(Locale.ROOT) ?: return null
        val now = nowMs()
        clearedUserAgents[host]?.let { entry ->
            if (entry.expiresAtMs > now) return entry.userAgent
            clearedUserAgents.remove(host)
        }
        return clearedUserAgents.entries.firstOrNull { (registeredHost, entry) ->
            entry.expiresAtMs > now && (host == registeredHost || host.endsWith(".$registeredHost"))
        }?.value?.userAgent
    }

    fun clearDomain(domain: String) {
        ensureLoaded()
        val normalized = domain.trim().lowercase(Locale.ROOT)
        cookieStore.remove(normalized)
        clearedUserAgents.remove(normalized)
        schedulePersist()
    }

    fun clearAll() {
        ensureLoaded()
        cookieStore.clear()
        clearedUserAgents.clear()
        schedulePersist()
    }

    internal fun flushToDiskNow() {
        persistPending.set(false)
        persistSnapshotToDisk()
    }

    private fun ensureLoaded() {
        if (loadedFromDisk.get()) return
        synchronized(loadLock) {
            if (loadedFromDisk.get()) return
            loadFromDisk()
            loadedFromDisk.set(true)
        }
    }

    private fun loadFromDisk() {
        val file = storageFile ?: return
        if (!file.isFile) return
        val now = nowMs()
        runCatching {
            val payload = json.decodeFromString(PersistedPayload.serializer(), file.readText())
            for (cookie in payload.cookies) {
                if (cookie.expiresAt > now) {
                    val bucket = cookieStore.getOrPut(cookie.domain.lowercase(Locale.ROOT)) { ConcurrentHashMap() }
                    bucket["${cookie.name}|${cookie.path}"] = cookie
                }
            }
            for (agent in payload.clearedAgents) {
                if (agent.expiresAtMs > now) {
                    clearedUserAgents[agent.domain.lowercase(Locale.ROOT)] = agent
                }
            }
        }
    }

    private fun schedulePersist() {
        if (storageFile == null) return
        if (!persistPending.compareAndSet(false, true)) return
        ioExecutor.execute {
            persistPending.set(false)
            persistSnapshotToDisk()
        }
    }

    private fun persistSnapshotToDisk() {
        val file = storageFile ?: return
        synchronized(persistWriteLock) {
            val now = nowMs()
            val allCookies = cookieStore.values.flatMap { it.values }.filter { it.expiresAt > now }
            val allAgents = clearedUserAgents.values.filter { it.expiresAtMs > now }
            runCatching {
                val parent = file.parentFile
                parent?.mkdirs()
                val payload = PersistedPayload(cookies = allCookies, clearedAgents = allAgents)
                val encoded = json.encodeToString(PersistedPayload.serializer(), payload)
                val tmp = File(parent ?: File("."), "${file.name}.tmp")
                tmp.writeText(encoded)
                if (!tmp.renameTo(file)) {
                    file.writeText(encoded)
                    tmp.delete()
                }
            }
        }
    }

    @Serializable
    private data class StoredCookie(
        val name: String,
        val value: String,
        val expiresAt: Long,
        val domain: String,
        val path: String,
        val secure: Boolean,
        val httpOnly: Boolean,
        val hostOnly: Boolean,
        val persistent: Boolean,
    ) {
        fun toOkHttpCookie(): Cookie = Cookie.Builder()
            .name(name)
            .value(value)
            .expiresAt(expiresAt)
            .path(path)
            .apply {
                if (hostOnly) hostOnlyDomain(domain) else domain(domain)
                if (secure) secure()
                if (httpOnly) httpOnly()
            }
            .build()

        companion object {
            fun fromOkHttp(cookie: Cookie): StoredCookie = StoredCookie(
                name = cookie.name,
                value = cookie.value,
                expiresAt = cookie.expiresAt,
                domain = cookie.domain.lowercase(Locale.ROOT),
                path = cookie.path,
                secure = cookie.secure,
                httpOnly = cookie.httpOnly,
                hostOnly = cookie.hostOnly,
                persistent = cookie.persistent,
            )
        }
    }

    @Serializable
    private data class PersistedPayload(
        val cookies: List<StoredCookie> = emptyList(),
        val clearedAgents: List<ClearedAgentEntry> = emptyList(),
    )

    @Serializable
    private data class ClearedAgentEntry(
        val domain: String,
        val userAgent: String,
        val expiresAtMs: Long,
    )

    companion object {
        const val DEFAULT_IMPORTED_COOKIE_TTL_MS = 6L * 60L * 60L * 1000L

        private val ioExecutor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "anima-cookie-io").apply { isDaemon = true }
        }
    }
}
