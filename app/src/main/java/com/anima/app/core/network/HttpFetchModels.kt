package com.anima.app.core.network

import java.util.Locale

internal data class HttpFetchRequest(
    val url: String,
    val method: String = "GET",
    val headers: Map<String, String> = emptyMap(),
    val body: String? = null,
    val timeoutMs: Long = 10_000L,
    val followRedirects: Boolean = true,
    val useCookieJar: Boolean = true,
    val transport: String = "auto",
    val cancelToken: String? = null,
)

internal data class HttpFetchRawResponse(
    val ok: Boolean,
    val status: Int,
    val finalUrl: String,
    val headers: Map<String, String>,
    val bodyBytes: ByteArray,
    val latencyMs: Long,
    val transportUsed: String,
)

internal class SsrfGuardExceptionWrapper(cause: Throwable) : Exception(cause)

internal object HttpFetchHeaderSupport {
    const val MAX_RESPONSE_BYTES = 16 * 1024 * 1024
    const val MAX_REDIRECTS = 8

    fun buildNormalizedHeaders(
        url: String,
        callerHeaders: Map<String, String>,
        useCookieJar: Boolean,
        cookieJar: DomainCookieJar,
    ): LinkedHashMap<String, String> {
        val out = LinkedHashMap<String, String>()
        for ((k, v) in callerHeaders) {
            if (k.isBlank()) continue
            val existing = out.keys.firstOrNull { it.equals(k, ignoreCase = true) }
            if (existing != null && existing != k) out.remove(existing)
            out[k] = v
        }

        if (useCookieJar) {
            val cookieHeader = cookieJar.cookieHeaderFor(url)
            val hasCfClearance = cookieHeader?.contains("cf_clearance=") == true
            if (hasCfClearance) {
                val clearedUa = cookieJar.getClearedUserAgent(url)
                if (!clearedUa.isNullOrBlank()) {
                    val uaKey = out.keys.firstOrNull { it.equals("User-Agent", ignoreCase = true) } ?: "User-Agent"
                    out[uaKey] = clearedUa
                }
                if (out.keys.none { it.equals("Cookie", ignoreCase = true) }) {
                    out["Cookie"] = cookieHeader
                }
            } else if (cookieHeader != null && out.keys.none { it.equals("Cookie", ignoreCase = true) }) {
                out["Cookie"] = cookieHeader
            }
        }
        return out
    }

    fun flattenHeaderEntries(
        entries: List<Map.Entry<String, String>>,
        url: String,
        useCookieJar: Boolean,
        cookieJar: DomainCookieJar,
    ): Map<String, String> {
        val grouped = linkedMapOf<String, MutableList<String>>()
        val setCookies = mutableListOf<String>()
        for (entry in entries) {
            val key = entry.key.lowercase(Locale.ROOT)
            if (key.startsWith(":") || key == "content-encoding" || key == "content-length") continue
            if (key == "set-cookie") setCookies += entry.value
            grouped.getOrPut(key) { mutableListOf() }.add(entry.value)
        }
        if (useCookieJar && setCookies.isNotEmpty()) {
            cookieJar.addFromSetCookieHeaders(url, setCookies)
        }
        return grouped.mapValues { (key, values) ->
            if (key == "set-cookie") values.joinToString("\n") else values.joinToString(", ")
        }
    }

    fun isForbiddenHttp2RequestHeader(name: String): Boolean {
        return when (name.trim().lowercase(Locale.ROOT)) {
            "accept-encoding",
            "content-length",
            "connection",
            "keep-alive",
            "proxy-connection",
            "transfer-encoding",
            "upgrade",
            "host",
            "te",
            -> true
            else -> false
        }
    }
}
