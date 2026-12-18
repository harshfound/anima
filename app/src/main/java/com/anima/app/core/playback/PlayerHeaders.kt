package com.anima.app.core.playback

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import com.anima.app.core.network.AnimaHttpClient
import com.anima.app.core.network.DomainCookieJar
import java.util.TreeMap
import java.util.Locale

/**
 * Strict header isolation & Media3 [HttpDataSource.Factory] wrapper for Anima.
 *
 * Guarantees:
 * - Never uses `DefaultHttpDataSource.Factory`; all HTTP(S) playback routes through pooled OkHttp / Cronet.
 * - Forwards ONLY headers explicitly declared on a `StreamSource` or `SubtitleTrack`
 *   (plus cleared `cf_clearance` cookie/UA only when solved in [DomainCookieJar]).
 * - Never injects default `Referer`, `Origin`, or `ExoPlayerLib` `User-Agent`.
 */
internal object PlayerHeaders {

    data class ExactHeaderSplit(
        val userAgent: String?,
        val properties: Map<String, String>,
        val allHeaders: Map<String, String>,
    )

    fun normalizeCaseInsensitive(headers: Map<String, String>): Map<String, String> {
        if (headers.isEmpty()) return emptyMap()
        val ordered = TreeMap<String, String>(String.CASE_INSENSITIVE_ORDER)
        headers.forEach { (rawKey, rawVal) ->
            val key = rawKey.trim()
            val value = rawVal.trim()
            if (key.isNotEmpty() && value.isNotEmpty()) {
                val canonical = canonicalHeaderName(key)
                ordered.remove(canonical)
                ordered[canonical] = value
            }
        }
        return LinkedHashMap(ordered)
    }

    fun splitExactHeaders(
        declaredHeaders: Map<String, String>,
        uri: String? = null,
        cookieJar: DomainCookieJar? = null,
    ): ExactHeaderSplit {
        val normalized = LinkedHashMap<String, String>(normalizeCaseInsensitive(declaredHeaders))

        if (cookieJar != null && !uri.isNullOrBlank()) {
            val cookieHeader = cookieJar.cookieHeaderFor(uri)
            if (cookieHeader?.contains("cf_clearance=") == true) {
                if (normalized.keys.none { it.equals("Cookie", ignoreCase = true) }) {
                    normalized["Cookie"] = cookieHeader
                }
                val clearedUa = cookieJar.getClearedUserAgent(uri)
                if (!clearedUa.isNullOrBlank() &&
                    normalized.keys.none { it.equals("User-Agent", ignoreCase = true) }
                ) {
                    normalized["User-Agent"] = clearedUa
                }
            }
        }

        val uaKey = normalized.keys.firstOrNull { it.equals("User-Agent", ignoreCase = true) }
        val userAgent = uaKey?.let { normalized[it] }?.takeIf { it.isNotBlank() }
        val properties = LinkedHashMap<String, String>(normalized.size)
        normalized.forEach { (k, v) ->
            if (!k.equals("User-Agent", ignoreCase = true)) {
                properties[k] = v
            }
        }
        return ExactHeaderSplit(
            userAgent = userAgent,
            properties = properties,
            allHeaders = normalized,
        )
    }

    @OptIn(UnstableApi::class)
    fun createStrictOkHttpDataSourceFactory(
        httpClient: AnimaHttpClient,
        declaredHeaders: Map<String, String> = emptyMap(),
        uri: String? = null,
    ): DataSource.Factory = wrapWithStrictHeaders(
        upstreamFactory = httpClient.createOkHttpDataSourceFactory(defaultUserAgent = null),
        declaredHeaders = declaredHeaders,
        uri = uri,
        cookieJar = httpClient.cookieJar,
    )

    /**
     * Wraps a pooled/HTTP3-capable [HttpDataSource.Factory] (HttpEngine / Cronet / OkHttp)
     * with strict per-request declared headers, ensuring zero default header leakage across segments.
     */
    @OptIn(UnstableApi::class)
    fun wrapWithStrictHeaders(
        upstreamFactory: HttpDataSource.Factory,
        declaredHeaders: Map<String, String>,
        uri: String? = null,
        cookieJar: DomainCookieJar? = null,
    ): DataSource.Factory {
        val baseSplit = splitExactHeaders(
            declaredHeaders = declaredHeaders,
            uri = uri,
            cookieJar = cookieJar,
        )
        return ResolvingDataSource.Factory(upstreamFactory) { dataSpec ->
            val requestUri = dataSpec.uri.toString()
            val effective = if (requestUri == uri) {
                baseSplit
            } else {
                splitExactHeaders(
                    declaredHeaders = declaredHeaders,
                    uri = requestUri,
                    cookieJar = cookieJar,
                )
            }
            dataSpec.buildUpon()
                .setHttpRequestHeaders(effective.allHeaders)
                .build()
        }
    }

    private fun canonicalHeaderName(key: String): String = when (key.lowercase(Locale.ROOT)) {
        "user-agent" -> "User-Agent"
        "referer" -> "Referer"
        "origin" -> "Origin"
        "cookie" -> "Cookie"
        "authorization" -> "Authorization"
        "accept" -> "Accept"
        else -> key
    }
}
