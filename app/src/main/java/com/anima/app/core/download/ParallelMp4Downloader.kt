package com.anima.app.core.download

import com.anima.app.core.model.Mp4ChunkState
import com.anima.app.core.model.Mp4ProbeResult
import com.anima.app.core.network.AnimaHttpClient
import com.anima.app.core.playback.DataUriCodec
import com.anima.app.core.playback.PlayerHeaders
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.Locale

@Serializable
internal data class Mp4Checkpoint(
    val url: String,
    val totalBytes: Long,
    val chunks: List<Mp4ChunkState>,
)

/**
 * High-speed 16-chunk parallel byte-range MP4 downloader with checkpoint resume and adaptive throttling.
 */
internal class ParallelMp4Downloader(
    private val httpClient: AnimaHttpClient,
    private val json: Json = Json { ignoreUnknownKeys = true },
) {
    private val probeClient by lazy {
        httpClient.mediaOkHttpClient.newBuilder()
            .callTimeout(8_000L, TimeUnit.MILLISECONDS)
            .build()
    }

    suspend fun probeMp4(
        url: String,
        headers: Map<String, String>,
    ): Mp4ProbeResult? = withContext(Dispatchers.IO) {
        if (!DataUriCodec.isHttpUrl(url)) return@withContext null
        val exact = PlayerHeaders.splitExactHeaders(headers, uri = url, cookieJar = httpClient.cookieJar)

        val headInfo = runCatching {
            val headReq = Request.Builder()
                .url(url)
                .head()
                .apply { exact.allHeaders.forEach { (k, v) -> header(k, v) } }
                .build()
            probeClient.newCall(headReq).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val ctype = resp.header("Content-Type")?.lowercase(Locale.ROOT)
                if (ctype != null && (ctype.contains("text/html") || ctype.contains("mpegurl"))) {
                    return@use Mp4ProbeResult(-1L, false, ctype)
                }
                val len = resp.header("Content-Length")?.toLongOrNull() ?: -1L
                val acceptRanges = resp.header("Accept-Ranges").equals("bytes", ignoreCase = true)
                Mp4ProbeResult(len, acceptRanges, ctype)
            }
        }.getOrNull()

        if (headInfo != null && headInfo.totalBytes < 0L && headInfo.contentType != null &&
            (headInfo.contentType.contains("text/html") || headInfo.contentType.contains("mpegurl"))
        ) {
            return@withContext null
        }
        if (headInfo != null && headInfo.totalBytes > 0L && headInfo.supportsByteRanges) {
            return@withContext headInfo
        }

        runCatching {
            val rangeReq = Request.Builder()
                .url(url)
                .header("Range", "bytes=0-0")
                .apply { exact.allHeaders.forEach { (k, v) -> header(k, v) } }
                .build()
            probeClient.newCall(rangeReq).execute().use { resp ->
                val ctype = resp.header("Content-Type")?.lowercase(Locale.ROOT)
                if (ctype != null && (ctype.contains("text/html") || ctype.contains("mpegurl"))) {
                    return@use null
                }
                when {
                    resp.code == 206 -> {
                        val total = resp.header("Content-Range")
                            ?.substringAfter('/', "")
                            ?.trim()
                            ?.toLongOrNull()
                            ?: -1L
                        if (total > 0L) Mp4ProbeResult(total, true, ctype) else null
                    }
                    resp.isSuccessful -> {
                        val total = resp.header("Content-Length")?.toLongOrNull() ?: headInfo?.totalBytes ?: -1L
                        if (total > 0L) Mp4ProbeResult(total, false, ctype) else null
                    }
                    else -> null
                }
            }
        }.getOrNull()
    }

    suspend fun download(
        url: String,
        headers: Map<String, String>,
        workDir: File,
        outputFile: File,
        isUnmeteredWifi: Boolean,
        episodeDurationSeconds: Int? = null,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        workDir.mkdirs()
        outputFile.parentFile?.mkdirs()

        val probe = probeMp4(url, headers)
            ?: throw IOException("MP4 preflight failed or server returned non-media response")

        val minSize = if ((episodeDurationSeconds ?: 0) >= 600) {
            DownloadIntegrityValidator.MIN_VALID_STANDARD_EPISODE_BYTES
        } else {
            DownloadIntegrityValidator.MIN_VALID_SHORT_EPISODE_BYTES
        }
        if (probe.totalBytes < minSize) {
            throw IOException("MP4 size ${probe.totalBytes} bytes is below minimum valid episode threshold")
        }

        val partFile = File(workDir, "${outputFile.name}.part")
        val checkpointFile = File(workDir, "mp4_checkpoint.json")
        val checkpointMutex = Mutex()

        val desiredChunkCount = when {
            !probe.supportsByteRanges -> 1
            isUnmeteredWifi -> 16
            else -> 8
        }

        val checkpoint = loadOrCreateCheckpoint(checkpointFile, partFile, url, probe.totalBytes, desiredChunkCount)
        if (!partFile.exists() || partFile.length() != probe.totalBytes) {
            RandomAccessFile(partFile, "rw").use { it.setLength(probe.totalBytes) }
        }

        val totalDownloaded = AtomicLong(
            checkpoint.chunks.sumOf { (it.currentByte - it.startByte).coerceAtLeast(0L) },
        )
        onProgress(totalDownloaded.get(), probe.totalBytes)

        val concurrencyLimit = AtomicInteger(desiredChunkCount)
        val timeoutFailures = AtomicInteger(0)
        val rangeRejectedByCdn = AtomicBoolean(false)
        val lastProgressNotifyAt = AtomicLong(0L)
        val nextChunkIdx = AtomicInteger(0)

        RandomAccessFile(partFile, "rw").use { raf ->
            val channel = raf.channel
            val exactHeaders = PlayerHeaders.splitExactHeaders(headers, uri = url, cookieJar = httpClient.cookieJar)

            try {
                coroutineScope {
                    val workers = List(desiredChunkCount) { workerId ->
                        async {
                            while (isActive) {
                                if (workerId >= concurrencyLimit.get()) {
                                    delay(250L)
                                    if (nextChunkIdx.get() >= checkpoint.chunks.size) break
                                    continue
                                }
                                val idx = nextChunkIdx.getAndIncrement()
                                if (idx >= checkpoint.chunks.size) break
                                val chunk = checkpoint.chunks[idx]
                                if (chunk.currentByte > chunk.endByte) continue
                                if (rangeRejectedByCdn.get() && chunk.id != 0) continue
                                Mp4ChunkWorker.downloadChunk(
                                    httpClient = httpClient,
                                    url = url,
                                    allHeaders = exactHeaders.allHeaders,
                                    chunk = chunk,
                                    totalBytes = probe.totalBytes,
                                    channel = channel,
                                    totalDownloaded = totalDownloaded,
                                    rangeRejectedByCdn = rangeRejectedByCdn,
                                    timeoutFailures = timeoutFailures,
                                    concurrencyLimit = concurrencyLimit,
                                    onCheckpoint = {
                                        checkpointMutex.withLock { saveCheckpoint(checkpointFile, checkpoint) }
                                    },
                                    onBytesAdvanced = {
                                        val now = System.currentTimeMillis()
                                        val prev = lastProgressNotifyAt.get()
                                        if (now - prev >= 350L && lastProgressNotifyAt.compareAndSet(prev, now)) {
                                            onProgress(totalDownloaded.get().coerceAtMost(probe.totalBytes), probe.totalBytes)
                                        }
                                    },
                                )
                            }
                        }
                    }
                    workers.awaitAll()
                }
            } catch (ce: CancellationException) {
                withContext(NonCancellable) {
                    checkpointMutex.withLock { saveCheckpoint(checkpointFile, checkpoint) }
                }
                throw ce
            }
            channel.force(true)
        }

        validateCompletedFile(rangeRejectedByCdn.get(), checkpoint, partFile, probe.totalBytes, episodeDurationSeconds)

        if (outputFile.exists()) outputFile.delete()
        if (!partFile.renameTo(outputFile)) {
            partFile.copyTo(outputFile, overwrite = true)
            partFile.delete()
        }
        checkpointFile.delete()
        onProgress(outputFile.length(), outputFile.length())
        outputFile
    }

    private fun validateCompletedFile(
        rangeRejected: Boolean,
        checkpoint: Mp4Checkpoint,
        partFile: File,
        totalBytes: Long,
        episodeDurationSeconds: Int?,
    ) {
        if (rangeRejected) {
            val singleDownloaded = checkpoint.chunks.firstOrNull()?.currentByte ?: 0L
            if (singleDownloaded < totalBytes) {
                throw IOException("Single-stream CDN download ended early ($singleDownloaded / $totalBytes)")
            }
        } else {
            val incomplete = checkpoint.chunks.firstOrNull { it.currentByte <= it.endByte }
            if (incomplete != null) {
                throw IOException("MP4 chunk ${incomplete.id} incomplete (${incomplete.currentByte} <= ${incomplete.endByte})")
            }
        }
        if (partFile.length() != totalBytes) {
            throw IOException("MP4 length mismatch (${partFile.length()} != $totalBytes)")
        }
        val validation = DownloadIntegrityValidator.validateSingleMediaFile(
            file = partFile,
            expectedEstimatedBytes = totalBytes,
            episodeDurationSeconds = episodeDurationSeconds,
        )
        if (validation is DownloadIntegrityResult.Invalid) {
            throw IOException(validation.reason)
        }
    }

    private fun loadOrCreateCheckpoint(
        checkpointFile: File,
        partFile: File,
        url: String,
        totalBytes: Long,
        chunkCount: Int,
    ): Mp4Checkpoint {
        if (checkpointFile.isFile && partFile.isFile && partFile.length() == totalBytes) {
            val saved = runCatching {
                json.decodeFromString<Mp4Checkpoint>(checkpointFile.readText())
            }.getOrNull()
            if (saved != null && saved.totalBytes == totalBytes && saved.chunks.isNotEmpty()) {
                return saved
            }
        }
        return Mp4Checkpoint(url = url, totalBytes = totalBytes, chunks = splitRanges(totalBytes, chunkCount)).also {
            saveCheckpoint(checkpointFile, it)
        }
    }

    private fun saveCheckpoint(file: File, checkpoint: Mp4Checkpoint) {
        val tmp = File(file.parentFile, "${file.name}.tmp")
        tmp.writeText(json.encodeToString(checkpoint))
        if (!tmp.renameTo(file)) {
            tmp.copyTo(file, overwrite = true)
            tmp.delete()
        }
    }

    companion object {
        fun splitRanges(totalBytes: Long, chunkCount: Int): List<Mp4ChunkState> {
            val safeCount = chunkCount.coerceAtLeast(1)
            val chunkSize = totalBytes / safeCount
            return List(safeCount) { idx ->
                val start = idx * chunkSize
                val end = if (idx == safeCount - 1) totalBytes - 1 else ((idx + 1) * chunkSize) - 1
                Mp4ChunkState(id = idx, startByte = start, currentByte = start, endByte = end)
            }
        }
    }
}
