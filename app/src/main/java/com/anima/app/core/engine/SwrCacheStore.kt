package com.anima.app.core.engine

/**
 * Hybrid L1 in-memory LRU + L2 [SwrCacheStorage] (Room/SQLite) SWR cache scoped by `(addonId, cacheKey)`.
 *
 * - `get(addonId, key)` returns fresh UTF-8 value only (`null` when stale or expired).
 * - `getEntry(addonId, key)` returns `"fresh"` when `ageMs <= ttlMs`, `"stale"` when
 *   `ttlMs < ageMs <= ttlMs + swrMs`, or `null` when absent or hard-expired.
 */
class SwrCacheStore(
    private val storage: SwrCacheStorage? = null,
    private val maxL1Entries: Int = DEFAULT_MAX_L1_ENTRIES,
    private val maxL1Bytes: Int = DEFAULT_MAX_L1_BYTES,
    private val nowMs: () -> Long = System::currentTimeMillis,
) {
    private data class L1Record(
        val value: String,
        val byteSize: Int,
        val storedAtMs: Long,
        val ttlMs: Long,
        val swrMs: Long,
    )

    private val l1 = object : LinkedHashMap<String, L1Record>(64, 0.75f, true) {}
    private var l1Bytes = 0

    suspend fun get(addonId: String, key: String): String? {
        val entry = getEntry(addonId, key) ?: return null
        return if (entry.state == "fresh") entry.value else null
    }

    suspend fun getEntry(addonId: String, key: String): SwrCacheEntry? {
        val now = nowMs()
        val scoped = scopedKey(addonId, key)

        val l1Result = synchronized(l1) {
            val rec = l1[scoped] ?: return@synchronized L1Lookup.Miss
            val ageMs = (now - rec.storedAtMs).coerceAtLeast(0L)
            val hardLimit = rec.ttlMs + rec.swrMs
            if (ageMs > hardLimit) {
                removeL1Locked(scoped)
                L1Lookup.Expired
            } else {
                L1Lookup.Hit(
                    SwrCacheEntry(
                        value = rec.value,
                        storedAtMs = rec.storedAtMs,
                        ttlMs = rec.ttlMs,
                        staleWhileRevalidateMs = rec.swrMs,
                        state = if (ageMs <= rec.ttlMs) "fresh" else "stale",
                        ageMs = ageMs,
                    ),
                )
            }
        }

        when (l1Result) {
            is L1Lookup.Hit -> return l1Result.entry
            L1Lookup.Expired -> {
                storage?.delete(addonId, key)
                return null
            }
            L1Lookup.Miss -> Unit
        }

        val record = storage?.getEntry(addonId, key) ?: return null
        val ageMs = (now - record.storedAtMs).coerceAtLeast(0L)
        val hardLimit = record.ttlMs + record.swrMs
        if (ageMs > hardLimit) {
            storage.delete(addonId, key)
            return null
        }

        putL1(
            scoped = scoped,
            record = L1Record(
                value = record.value,
                byteSize = record.value.length * 2,
                storedAtMs = record.storedAtMs,
                ttlMs = record.ttlMs,
                swrMs = record.swrMs,
            ),
            now = now,
        )

        return SwrCacheEntry(
            value = record.value,
            storedAtMs = record.storedAtMs,
            ttlMs = record.ttlMs,
            staleWhileRevalidateMs = record.swrMs,
            state = if (ageMs <= record.ttlMs) "fresh" else "stale",
            ageMs = ageMs,
        )
    }

    suspend fun set(
        addonId: String,
        key: String,
        value: String,
        ttlMs: Long,
        staleWhileRevalidateMs: Long = 0L,
    ) {
        val safeTtl = ttlMs.coerceAtLeast(0L)
        val safeSwr = staleWhileRevalidateMs.coerceAtLeast(0L)
        if (safeTtl == 0L && safeSwr == 0L) {
            delete(addonId, key)
            return
        }

        val storedAt = nowMs()
        val scoped = scopedKey(addonId, key)
        putL1(
            scoped = scoped,
            record = L1Record(
                value = value,
                byteSize = value.length * 2,
                storedAtMs = storedAt,
                ttlMs = safeTtl,
                swrMs = safeSwr,
            ),
            now = storedAt,
        )
        storage?.upsert(
            SwrCacheRecord(
                addonId = addonId,
                cacheKey = key,
                value = value,
                storedAtMs = storedAt,
                ttlMs = safeTtl,
                swrMs = safeSwr,
            ),
        )
    }

    suspend fun delete(addonId: String, key: String) {
        synchronized(l1) {
            removeL1Locked(scopedKey(addonId, key))
        }
        storage?.delete(addonId, key)
    }

    suspend fun clearAddon(addonId: String) {
        synchronized(l1) {
            val prefix = "$addonId:"
            l1.keys.filter { it.startsWith(prefix) }.forEach { removeL1Locked(it) }
        }
        storage?.clearAddon(addonId)
    }

    suspend fun pruneExpired() {
        val now = nowMs()
        synchronized(l1) {
            evictL1Locked(now)
        }
        storage?.pruneExpired(now)
    }

    fun l1Size(): Int = synchronized(l1) { l1.size }

    private fun putL1(scoped: String, record: L1Record, now: Long) {
        if (record.byteSize > maxL1Bytes) return
        synchronized(l1) {
            removeL1Locked(scoped)
            l1[scoped] = record
            l1Bytes += record.byteSize
            evictL1Locked(now)
        }
    }

    private fun evictL1Locked(now: Long) {
        val expired = l1.entries
            .filter { (now - it.value.storedAtMs).coerceAtLeast(0L) > it.value.ttlMs + it.value.swrMs }
            .map { it.key }
        for (k in expired) removeL1Locked(k)

        val it = l1.entries.iterator()
        while ((l1.size > maxL1Entries || l1Bytes > maxL1Bytes) && it.hasNext()) {
            val eldest = it.next()
            l1Bytes = (l1Bytes - eldest.value.byteSize).coerceAtLeast(0)
            it.remove()
        }
    }

    private fun removeL1Locked(scopedKey: String) {
        l1.remove(scopedKey)?.let { removed ->
            l1Bytes = (l1Bytes - removed.byteSize).coerceAtLeast(0)
        }
    }

    private fun scopedKey(addonId: String, key: String): String = "$addonId:$key"

    private sealed interface L1Lookup {
        data object Miss : L1Lookup
        data object Expired : L1Lookup
        data class Hit(val entry: SwrCacheEntry) : L1Lookup
    }

    companion object {
        const val DEFAULT_MAX_L1_ENTRIES = 512
        const val DEFAULT_MAX_L1_BYTES = 4 * 1024 * 1024 // 4 MiB
    }
}
