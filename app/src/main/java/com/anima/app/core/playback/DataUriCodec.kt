package com.anima.app.core.playback

import okio.ByteString.Companion.decodeBase64
import java.net.URLDecoder
import java.util.Locale

/**
 * Pure helper for safely identifying HTTP/HTTPS URLs and decoding RFC 2397 `data:` URIs
 * (such as base64-encoded inline HLS child playlists produced by extractors) without ever
 * passing `data:` URLs to OkHttp `Request.Builder().url(...)`.
 */
internal object DataUriCodec {

    fun isHttpUrl(url: String?): Boolean {
        val trimmed = url?.trim().orEmpty()
        return trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
    }

    fun isDataUri(url: String?): Boolean =
        url?.trim()?.startsWith("data:", ignoreCase = true) == true

    fun decodeBytes(uri: String): ByteArray? {
        if (!isDataUri(uri)) return null
        val commaIndex = uri.indexOf(',')
        if (commaIndex < 0 || commaIndex >= uri.length - 1) return ByteArray(0)
        val meta = uri.substring(5, commaIndex).lowercase(Locale.ROOT)
        val payload = uri.substring(commaIndex + 1).trim()
        return runCatching {
            if (meta.contains(";base64")) {
                payload.replace("\n", "").replace("\r", "").decodeBase64()?.toByteArray()
            } else {
                URLDecoder.decode(payload, "UTF-8").toByteArray(Charsets.UTF_8)
            }
        }.getOrNull()
    }

    fun decodeText(uri: String): String? =
        decodeBytes(uri)?.toString(Charsets.UTF_8)
}
