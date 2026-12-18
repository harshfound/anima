package com.anima.app.core.network

import java.net.URI
import java.util.concurrent.ConcurrentHashMap
import java.util.Locale

/**
 * Thread-safe registry associating stream/subtitle URLs and CDN origins with exact declared
 * headers (`StreamSource.headers` / `SubtitleTrack.headers`) so Media3 DataSources apply ONLY
 * those headers across manifests, child playlists, and media segments.
 */
class StreamHeaderRegistry {
    private val exactUrlHeaders = ConcurrentHashMap<String, Map<String, String>>()
    private val hostHeaders = ConcurrentHashMap<String, Map<String, String>>()

    fun register(url: String, headers: Map<String, String>) {
        if (headers.isEmpty()) return
        val sanitized = headers.filterKeys { it.isNotBlank() }.mapValues { it.value.trim() }
        if (sanitized.isEmpty()) return
        exactUrlHeaders[url] = sanitized
        extractHost(url)?.let { host ->
            hostHeaders[host] = sanitized
        }
    }

    fun registerAll(urlToHeaders: Map<String, Map<String, String>>) {
        urlToHeaders.forEach { (url, headers) -> register(url, headers) }
    }

    fun resolve(url: String): Map<String, String> {
        exactUrlHeaders[url]?.let { return it }
        val host = extractHost(url) ?: return emptyMap()
        hostHeaders[host]?.let { return it }
        return hostHeaders.entries
            .firstOrNull { (registeredHost, _) ->
                host == registeredHost || host.endsWith(".$registeredHost")
            }
            ?.value
            ?: emptyMap()
    }

    fun unregister(url: String) {
        exactUrlHeaders.remove(url)
    }

    fun clear() {
        exactUrlHeaders.clear()
        hostHeaders.clear()
    }

    private fun extractHost(url: String): String? = runCatching {
        URI(url).host?.lowercase(Locale.ROOT)
    }.getOrNull()
}
