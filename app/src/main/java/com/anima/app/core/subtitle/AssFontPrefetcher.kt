package com.anima.app.core.subtitle

import co.touchlab.kermit.Logger
import com.anima.app.core.network.AnimaHttpClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Request
import java.io.File
import java.security.MessageDigest
import java.util.Collections
import com.anima.app.core.playback.PlayerHeaders

/**
 * Pre-fetches external ASS/SSA subtitle font attachments (`SubtitleTrack.fontUrls`) into
 * `cacheDir/ass_fonts/` using ONLY `track.headers` and registers them with `AssHandler`.
 */
internal class AssFontPrefetcher(
    private val fontCacheDir: File,
    private val httpClient: AnimaHttpClient,
) {
    private val log = Logger.withTag("AssFontPrefetcher")
    private val registeredUrls = Collections.synchronizedSet(HashSet<String>())

    init {
        fontCacheDir.mkdirs()
    }

    suspend fun prefetchAndRegister(
        fontUrls: List<String>,
        headers: Map<String, String>,
        onFontLoaded: (fileName: String, bytes: ByteArray) -> Unit,
    ) = withContext(Dispatchers.IO) {
        if (fontUrls.isEmpty()) return@withContext
        val cleanHeaders = PlayerHeaders.normalizeCaseInsensitive(headers)

        coroutineScope {
            fontUrls.distinct().map { rawUrl ->
                val url = rawUrl.trim()
                async {
                    if (url.isEmpty() || !registeredUrls.add(url)) return@async
                    val fileName = deriveFontFileName(url)
                    val cachedFile = File(fontCacheDir, "${sha256Short(url)}_$fileName")
                    val bytes = readCachedFont(cachedFile)
                        ?: withTimeoutOrNull(FONT_FETCH_TIMEOUT_MS) {
                            downloadFont(url, cleanHeaders, cachedFile)
                        }
                    if (bytes != null && bytes.isNotEmpty()) {
                        runCatching { onFontLoaded(fileName, bytes) }
                            .onFailure { err ->
                                log.w(err) { "Failed registering ASS font $fileName" }
                            }
                    } else {
                        registeredUrls.remove(url)
                    }
                }
            }.awaitAll()
        }
    }

    private fun readCachedFont(file: File): ByteArray? =
        if (file.isFile && file.length() in 1L..MAX_FONT_BYTES) {
            runCatching { file.readBytes() }.getOrNull()
        } else {
            null
        }

    private fun downloadFont(
        url: String,
        headers: Map<String, String>,
        targetFile: File,
    ): ByteArray? = runCatching {
        val reqBuilder = Request.Builder().url(url)
        headers.forEach { (k, v) -> reqBuilder.header(k, v) }
        httpClient.okHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
            if (!resp.isSuccessful) return@use null
            val bodyBytes = resp.body.bytes()
            if (bodyBytes.isEmpty() || bodyBytes.size > MAX_FONT_BYTES) return@use null
            runCatching { targetFile.writeBytes(bodyBytes) }
            bodyBytes
        }
    }.onFailure { err ->
        log.w(err) { "Failed fetching ASS font from $url" }
    }.getOrNull()

    private fun deriveFontFileName(url: String): String {
        val segment = url.substringBefore('?').substringBefore('#').substringAfterLast('/')
        return segment.takeIf { it.isNotBlank() } ?: "font.ttf"
    }

    private fun sha256Short(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.take(8).joinToString("") { "%02x".format(it) }
    }

    companion object {
        private const val MAX_FONT_BYTES = 16L * 1024L * 1024L
        private const val FONT_FETCH_TIMEOUT_MS = 10_000L
    }
}
