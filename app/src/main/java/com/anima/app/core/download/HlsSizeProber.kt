package com.anima.app.core.download

import com.anima.app.core.network.AnimaHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit
import com.anima.app.core.playback.DataUriCodec
import com.anima.app.core.playback.PlayerHeaders

/**
 * Reusable HLS playlist text fetcher and pre-download byte size estimator.
 * Reuses fixed-timeout OkHttp clients instead of instantiating per-call builders.
 */
internal class HlsSizeProber(
    private val httpClient: AnimaHttpClient,
) {
    private val shortTimeoutClient by lazy {
        httpClient.mediaOkHttpClient.newBuilder()
            .callTimeout(5_000L, TimeUnit.MILLISECONDS)
            .build()
    }

    private val playlistDownloadClient by lazy {
        httpClient.mediaOkHttpClient.newBuilder()
            .callTimeout(15_000L, TimeUnit.MILLISECONDS)
            .build()
    }

    fun probeHlsEstimatedBytes(
        url: String,
        inlinePlaylist: String?,
        headers: Map<String, String>,
        preferredQuality: String?,
        preferEnglishAudio: Boolean = false,
    ): Long? {
        val exact = PlayerHeaders.splitExactHeaders(headers, uri = url, cookieJar = httpClient.cookieJar)
        val masterOrMediaText = inlinePlaylist?.takeIf { it.isNotBlank() }
            ?: fetchTextWithTimeout(url, exact.allHeaders, shortTimeout = true)
            ?: return null

        val variant: HlsVariant?
        val videoPlaylistUrl: String
        val videoText: String
        var audioPlaylistUrl: String? = null

        if (HlsPlaylistParser.isMasterPlaylist(masterOrMediaText)) {
            val master = HlsPlaylistParser.parseMasterPlaylist(url, masterOrMediaText)
            variant = HlsPlaylistParser.pickBestVariant(master.variants, preferredQuality) ?: return null
            videoPlaylistUrl = variant.url
            videoText = fetchTextWithTimeout(videoPlaylistUrl, exact.allHeaders, shortTimeout = true) ?: return null
            val audioRen = HlsPlaylistParser.pickAudioRendition(
                renditions = master.audioRenditions,
                audioGroupId = variant.audioGroupId,
                preferEnglish = preferEnglishAudio,
            )
            audioPlaylistUrl = audioRen?.uri
        } else {
            variant = null
            videoPlaylistUrl = url
            videoText = masterOrMediaText
        }

        val mediaPlaylist = HlsPlaylistParser.parseMediaPlaylist(videoPlaylistUrl, videoText)
        if (mediaPlaylist.segments.isEmpty()) return null

        val bwEstimate = variant?.bandwidth?.let { bw ->
            HlsPlaylistParser.estimateBytesFromBandwidth(mediaPlaylist.totalDurationSec, bw)
        }
        if (bwEstimate != null && bwEstimate >= 5L * 1024L * 1024L) {
            return bwEstimate
        }

        val sampleIndices = listOf(
            minOf(2, mediaPlaylist.segments.lastIndex),
            mediaPlaylist.segments.size / 2,
        ).distinct()

        val sampledSizes = sampleIndices.mapNotNull { idx ->
            probeSegmentByteSize(mediaPlaylist.segments[idx].url, exact.allHeaders)
        }
        val avgSegBytes = sampledSizes.takeIf { it.isNotEmpty() }?.average()?.toLong() ?: return bwEstimate

        var totalEstimate = avgSegBytes * mediaPlaylist.segments.size
        if (audioPlaylistUrl != null) {
            totalEstimate = (totalEstimate * 1.12).toLong()
        }
        return totalEstimate
    }

    fun fetchTextWithTimeout(
        url: String,
        headers: Map<String, String>,
        shortTimeout: Boolean = false,
    ): String? {
        if (DataUriCodec.isDataUri(url)) return DataUriCodec.decodeText(url)
        if (!DataUriCodec.isHttpUrl(url)) return null
        val client = if (shortTimeout) shortTimeoutClient else playlistDownloadClient
        return runCatching {
            val req = Request.Builder()
                .url(url)
                .apply { headers.forEach { (k, v) -> header(k, v) } }
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                resp.body.string()
            }
        }.getOrNull()
    }

    private fun probeSegmentByteSize(url: String, headers: Map<String, String>): Long? {
        if (DataUriCodec.isDataUri(url)) {
            return DataUriCodec.decodeBytes(url)?.size?.toLong()
        }
        if (!DataUriCodec.isHttpUrl(url)) return null
        val headLen = runCatching {
            val headReq = Request.Builder()
                .url(url)
                .head()
                .apply { headers.forEach { (k, v) -> header(k, v) } }
                .build()
            shortTimeoutClient.newCall(headReq).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                resp.header("Content-Length")?.toLongOrNull()?.takeIf { it > 0L }
            }
        }.getOrNull()
        if (headLen != null) return headLen

        return runCatching {
            val rangeReq = Request.Builder()
                .url(url)
                .header("Range", "bytes=0-0")
                .apply { headers.forEach { (k, v) -> header(k, v) } }
                .build()
            shortTimeoutClient.newCall(rangeReq).execute().use { resp ->
                resp.header("Content-Range")
                    ?.substringAfter('/', "")
                    ?.trim()
                    ?.toLongOrNull()
                    ?.takeIf { it > 0L }
            }
        }.getOrNull()
    }
}
