package com.anima.app.feature.player.state

import com.anima.app.core.common.Formatters
import com.anima.app.core.common.suspendRunCatching
import com.anima.app.core.model.StreamFormat
import com.anima.app.core.model.StreamSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.roundToLong

sealed interface StreamSizeState {
    data object Probing : StreamSizeState
    data class Ready(val label: String) : StreamSizeState
    data object Unavailable : StreamSizeState
}

internal class StreamSizeProber(
    private val httpClient: OkHttpClient,
) {
    private val cache = ConcurrentHashMap<String, StreamSizeState>()
    private val semaphore = Semaphore(permits = 4)
    private val _states = MutableStateFlow<Map<String, StreamSizeState>>(emptyMap())
    val states: StateFlow<Map<String, StreamSizeState>> = _states.asStateFlow()

    private var probeJob: Job? = null

    fun probeStreams(
        scope: CoroutineScope,
        streams: List<StreamSource>,
        episodeDurationMs: Long,
    ) {
        if (streams.isEmpty()) return
        probeJob?.cancel()
        probeJob = scope.launch(Dispatchers.IO) {
            val toProbe = streams.distinctBy { it.url }.filter { cache[it.url] == null }
            if (toProbe.isEmpty()) {
                publishCacheSnapshot()
                return@launch
            }
            toProbe.forEach { cache.putIfAbsent(it.url, StreamSizeState.Probing) }
            publishCacheSnapshot()

            toProbe.forEach { stream ->
                launch {
                    val result = try {
                        semaphore.withPermit {
                            withTimeoutOrNull(3_500L) {
                                probeSingle(stream, episodeDurationMs)
                            } ?: StreamSizeState.Unavailable
                        }
                    } catch (ce: CancellationException) {
                        cache.remove(stream.url, StreamSizeState.Probing)
                        throw ce
                    } catch (_: Throwable) {
                        StreamSizeState.Unavailable
                    }
                    cache[stream.url] = result
                    publishCacheSnapshot()
                }
            }
        }
    }

    fun refineFromBitrate(url: String, bitrateBitsPerSec: Int, episodeDurationMs: Long) {
        if (url.isBlank() || bitrateBitsPerSec <= 0) return
        val existing = cache[url]
        if (existing is StreamSizeState.Ready && !existing.label.startsWith("~")) return
        val durationSec = (episodeDurationMs / 1000.0).takeIf { it > 60.0 } ?: 1440.0
        val estimatedBytes = ((bitrateBitsPerSec / 8.0) * durationSec).roundToLong()
        if (estimatedBytes > 0L) {
            cache[url] = StreamSizeState.Ready(Formatters.formatApproximateStreamSize(estimatedBytes, approximate = true))
            publishCacheSnapshot()
        }
    }

    fun cancelPending() {
        probeJob?.cancel()
        probeJob = null
        var removed = false
        cache.entries.removeIf { (_, value) ->
            val isProbing = value is StreamSizeState.Probing
            if (isProbing) removed = true
            isProbing
        }
        if (removed) publishCacheSnapshot()
    }

    fun clearForEpisode() {
        cancelPending()
        cache.clear()
        _states.value = emptyMap()
    }

    private fun publishCacheSnapshot() {
        _states.update { cache.toMap() }
    }

    private suspend fun probeSingle(
        stream: StreamSource,
        episodeDurationMs: Long,
    ): StreamSizeState = withContext(Dispatchers.IO) {
        val url = stream.url
        if (!url.startsWith("http://", ignoreCase = true) && !url.startsWith("https://", ignoreCase = true)) {
            return@withContext StreamSizeState.Unavailable
        }
        val isHls = stream.format == StreamFormat.HLS || url.contains(".m3u8", ignoreCase = true)
        if (isHls) probeHls(stream, episodeDurationMs) else probeDirectMp4(stream)
    }

    private suspend fun probeDirectMp4(stream: StreamSource): StreamSizeState {
        val headReq = buildRequest(stream.url, stream.headers).head().build()
        val headLength = suspendRunCatching {
            httpClient.newCall(headReq).awaitCancellable().use { resp ->
                if (resp.isSuccessful) resp.header("Content-Length")?.toLongOrNull()?.takeIf { it > 0L } else null
            }
        }.getOrNull()
        if (headLength != null) {
            return StreamSizeState.Ready(Formatters.formatApproximateStreamSize(headLength, approximate = false))
        }

        val rangeReq = buildRequest(stream.url, stream.headers).get().header("Range", "bytes=0-0").build()
        val rangeLength = suspendRunCatching {
            httpClient.newCall(rangeReq).awaitCancellable().use { resp ->
                if (resp.isSuccessful || resp.code == 206) {
                    resp.header("Content-Range")?.substringAfterLast('/')?.trim()?.toLongOrNull()?.takeIf { it > 0L }
                        ?: resp.header("Content-Length")?.toLongOrNull()?.takeIf { it > 1L }
                } else {
                    null
                }
            }
        }.getOrNull()
        return if (rangeLength != null) {
            StreamSizeState.Ready(Formatters.formatApproximateStreamSize(rangeLength, approximate = false))
        } else {
            StreamSizeState.Unavailable
        }
    }

    private suspend fun probeHls(stream: StreamSource, episodeDurationMs: Long): StreamSizeState {
        val req = buildRequest(stream.url, stream.headers).get().build()
        val body = suspendRunCatching {
            httpClient.newCall(req).awaitCancellable().use { resp ->
                if (!resp.isSuccessful) null else resp.body?.string()
            }
        }.getOrNull() ?: return StreamSizeState.Unavailable

        val lines = body.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        val streamInfLines = lines.filter { it.startsWith("#EXT-X-STREAM-INF", ignoreCase = true) }
        if (streamInfLines.isNotEmpty()) {
            val targetHeight = HeightRegex.find(stream.quality)?.groupValues?.getOrNull(1)?.toIntOrNull()
            var bestBandwidth = 0L
            var matchedBandwidth = 0L
            for (line in streamInfLines) {
                val avgBw = AvgBandwidthRegex.find(line)?.groupValues?.getOrNull(1)?.toLongOrNull()
                val bw = avgBw ?: BandwidthRegex.find(line)?.groupValues?.getOrNull(1)?.toLongOrNull() ?: 0L
                if (bw > bestBandwidth) bestBandwidth = bw
                if (targetHeight != null) {
                    val resHeight = ResolutionRegex.find(line)?.groupValues?.getOrNull(1)?.toIntOrNull()
                    if (resHeight == targetHeight && bw > matchedBandwidth) matchedBandwidth = bw
                }
            }
            val chosenBw = if (matchedBandwidth > 0L) matchedBandwidth else bestBandwidth
            if (chosenBw > 0L) {
                val durationSec = (episodeDurationMs / 1000.0).takeIf { it > 60.0 } ?: 1440.0
                val estimatedBytes = ((chosenBw / 8.0) * durationSec).roundToLong()
                if (estimatedBytes > 0L) {
                    return StreamSizeState.Ready(Formatters.formatApproximateStreamSize(estimatedBytes, approximate = true))
                }
            }
            return StreamSizeState.Unavailable
        }

        val segmentUris = lines.filter { !it.startsWith("#") }
        if (segmentUris.isNotEmpty()) {
            val sampleRaw = segmentUris[segmentUris.size / 2]
            val sampleUrl = stream.url.toHttpUrlOrNull()?.resolve(sampleRaw)?.toString() ?: sampleRaw
            if (sampleUrl.startsWith("http://", ignoreCase = true) || sampleUrl.startsWith("https://", ignoreCase = true)) {
                val segHeadReq = buildRequest(sampleUrl, stream.headers).head().build()
                val segBytes = suspendRunCatching {
                    httpClient.newCall(segHeadReq).awaitCancellable().use { resp ->
                        if (resp.isSuccessful) resp.header("Content-Length")?.toLongOrNull()?.takeIf { it > 0L } else null
                    }
                }.getOrNull()
                if (segBytes != null) {
                    return StreamSizeState.Ready(Formatters.formatApproximateStreamSize(segBytes * segmentUris.size.toLong(), approximate = true))
                }
            }
        }
        return StreamSizeState.Unavailable
    }

    private fun buildRequest(url: String, headers: Map<String, String>): Request.Builder {
        val builder = Request.Builder().url(url)
        headers.forEach { (k, v) -> if (k.isNotBlank() && v.isNotBlank()) builder.header(k, v) }
        return builder
    }

    private companion object {
        val HeightRegex = Regex("""(\d{3,4})p""", RegexOption.IGNORE_CASE)
        val AvgBandwidthRegex = Regex("""AVERAGE-BANDWIDTH=(\d+)""")
        val BandwidthRegex = Regex("""BANDWIDTH=(\d+)""")
        val ResolutionRegex = Regex("""RESOLUTION=\d+x(\d+)""")
    }
}

private suspend fun Call.awaitCancellable(): Response = suspendCancellableCoroutine { cont ->
    cont.invokeOnCancellation { cancel() }
    enqueue(object : Callback {
        override fun onResponse(call: Call, response: Response) {
            if (cont.isActive) cont.resume(response) else response.close()
        }
        override fun onFailure(call: Call, e: IOException) {
            if (cont.isActive) cont.resumeWithException(e)
        }
    })
}
