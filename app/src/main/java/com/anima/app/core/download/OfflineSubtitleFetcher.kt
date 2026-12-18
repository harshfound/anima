package com.anima.app.core.download

import android.content.Context
import androidx.core.net.toUri
import com.anima.app.core.common.sanitizeId
import com.anima.app.core.model.LocalSubtitleAsset
import com.anima.app.core.model.SubtitleFormat
import com.anima.app.core.model.SubtitleTrack
import com.anima.app.core.network.AnimaHttpClient
import okhttp3.Request
import java.io.File

/**
 * Downloads external subtitle files and referenced `.ass` / `.ssa` attachment fonts onto
 * app-private disk so styled offline playback works 100% in Airplane Mode.
 */
internal class OfflineSubtitleFetcher(
    private val appContext: Context,
    private val httpClient: AnimaHttpClient,
    private val subsDir: File,
) {
    fun downloadSubtitlesAndFonts(
        safeDownloadId: String,
        tracks: List<SubtitleTrack>,
        fallbackHeaders: Map<String, String>,
    ): List<LocalSubtitleAsset> {
        val targetDir = File(subsDir, safeDownloadId).apply { mkdirs() }
        val fontsDir = File(targetDir, "fonts").apply { mkdirs() }
        val assFontCacheDir = File(appContext.cacheDir, "ass_fonts").apply { mkdirs() }
        val saved = mutableListOf<LocalSubtitleAsset>()

        tracks.forEachIndexed { idx, track ->
            val rawUrl = track.url.trim()
            if (rawUrl.isEmpty() || (!rawUrl.startsWith("http://") && !rawUrl.startsWith("https://"))) {
                return@forEachIndexed
            }
            val headers = buildMap {
                putAll(fallbackHeaders)
                putAll(track.headers)
            }
            val request = Request.Builder()
                .url(rawUrl)
                .apply { headers.forEach { (k, v) -> if (k.isNotBlank()) header(k, v) } }
                .build()

            val bytes = runCatching {
                httpClient.mediaOkHttpClient.newCall(request).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val data = resp.body.bytes()
                    if (data.isEmpty() || DownloadIntegrityValidator.looksLikeHtmlOrPlaylistMagic(data)) {
                        return@use null
                    }
                    data
                }
            }.getOrNull() ?: return@forEachIndexed

            val ext = when (track.format) {
                SubtitleFormat.ASS -> "ass"
                SubtitleFormat.SSA -> "ssa"
                SubtitleFormat.SRT -> "srt"
                SubtitleFormat.VTT -> "vtt"
            }
            val outFile = File(targetDir, "sub_$idx.$ext")
            runCatching {
                outFile.writeBytes(bytes)
                saved += LocalSubtitleAsset(
                    label = track.label,
                    language = track.language,
                    format = track.format.name,
                    localPath = outFile.absolutePath,
                    originalUrl = rawUrl,
                )
            }

            if (track.format == SubtitleFormat.ASS || track.format == SubtitleFormat.SSA) {
                downloadAssFonts(track.fontUrls, headers, fontsDir, assFontCacheDir)
            }
        }
        return saved
    }

    fun loadOfflineFonts(downloadId: String, onFont: (String, ByteArray) -> Unit) {
        val safeId = OfflineDownloadHelper.sanitizePathSegment(downloadId)
        val fontsDir = File(File(subsDir, safeId), "fonts")
        if (!fontsDir.isDirectory) return
        fontsDir.listFiles().orEmpty().forEach { fontFile ->
            if (fontFile.isFile && fontFile.length() > 0L) {
                runCatching { onFont(fontFile.name, fontFile.readBytes()) }
            }
        }
    }

    private fun downloadAssFonts(
        fontUrls: List<String>,
        headers: Map<String, String>,
        fontsDir: File,
        assFontCacheDir: File,
    ) {
        fontUrls.forEach { fontUrl ->
            val trimmedFont = fontUrl.trim()
            if (!trimmedFont.startsWith("http://") && !trimmedFont.startsWith("https://")) return@forEach
            val fontName = trimmedFont.toUri().lastPathSegment
                ?.takeIf { it.isNotBlank() }
                ?.sanitizeId()
                ?: "font_${trimmedFont.hashCode().toUInt()}.ttf"
            val offlineFont = File(fontsDir, fontName)
            if (offlineFont.isFile && offlineFont.length() > 0L) return@forEach
            val fontReq = Request.Builder()
                .url(trimmedFont)
                .apply { headers.forEach { (k, v) -> if (k.isNotBlank()) header(k, v) } }
                .build()
            runCatching {
                httpClient.mediaOkHttpClient.newCall(fontReq).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val fBytes = resp.body.bytes()
                        if (fBytes.size > 256) {
                            offlineFont.writeBytes(fBytes)
                            File(assFontCacheDir, fontName).writeBytes(fBytes)
                        }
                    }
                }
            }
        }
    }
}
