package com.anima.app.core.download

import com.anima.app.core.common.suspendRunCatching
import com.anima.app.core.model.Mp4ChunkState
import com.anima.app.core.network.AnimaHttpClient
import com.anima.app.core.playback.DataUriCodec
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

internal object Mp4ChunkWorker {

    private const val CHECKPOINT_FLUSH_BYTES = 256L * 1024L
    private const val MAX_CHUNK_RETRIES = 6

    suspend fun downloadChunk(
        httpClient: AnimaHttpClient,
        url: String,
        allHeaders: Map<String, String>,
        chunk: Mp4ChunkState,
        totalBytes: Long,
        channel: FileChannel,
        totalDownloaded: AtomicLong,
        rangeRejectedByCdn: AtomicBoolean,
        timeoutFailures: AtomicInteger,
        concurrencyLimit: AtomicInteger,
        onCheckpoint: suspend () -> Unit,
        onBytesAdvanced: () -> Unit,
    ) = coroutineScope {
        var attempt = 0
        var unsavedBytes = 0L
        val buffer = ByteArray(64 * 1024)

        while (chunk.currentByte <= chunk.endByte && isActive) {
            if (rangeRejectedByCdn.get() && chunk.id != 0) return@coroutineScope
            if (!DataUriCodec.isHttpUrl(url)) {
                throw IOException("Unsupported MP4 download URL scheme for $url")
            }
            try {
                val reqBuilder = Request.Builder().url(url)
                allHeaders.forEach { (k, v) -> reqBuilder.header(k, v) }
                if (!rangeRejectedByCdn.get()) {
                    reqBuilder.header("Range", "bytes=${chunk.currentByte}-${chunk.endByte}")
                }

                httpClient.mediaOkHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        throw IOException("HTTP ${resp.code} on chunk ${chunk.id}")
                    }
                    if (resp.code == 200) {
                        if (chunk.id != 0) {
                            rangeRejectedByCdn.set(true)
                            return@use
                        }
                        if (chunk.currentByte > 0L) {
                            totalDownloaded.addAndGet(-chunk.currentByte)
                            chunk.currentByte = 0L
                        }
                        rangeRejectedByCdn.set(true)
                    }

                    val bodyStream = resp.body.byteStream()
                    val targetEnd = if (rangeRejectedByCdn.get()) totalBytes - 1 else chunk.endByte
                    while (isActive) {
                        val read = bodyStream.read(buffer)
                        if (read <= 0) break
                        val maxRemaining = (targetEnd - chunk.currentByte + 1L).coerceAtLeast(0L)
                        val toWrite = minOf(read.toLong(), maxRemaining).toInt()
                        if (toWrite <= 0) break

                        val writePos = chunk.currentByte
                        val bb = ByteBuffer.wrap(buffer, 0, toWrite)
                        var writtenTotal = 0
                        while (bb.hasRemaining()) {
                            writtenTotal += channel.write(bb, writePos + writtenTotal)
                        }
                        chunk.currentByte += toWrite
                        unsavedBytes += toWrite
                        totalDownloaded.addAndGet(toWrite.toLong())
                        onBytesAdvanced()

                        if (unsavedBytes >= CHECKPOINT_FLUSH_BYTES) {
                            unsavedBytes = 0L
                            onCheckpoint()
                        }
                        if (chunk.currentByte > targetEnd) break
                    }
                }
                if (unsavedBytes > 0L) {
                    unsavedBytes = 0L
                    onCheckpoint()
                }
                if (rangeRejectedByCdn.get() && chunk.id == 0 && chunk.currentByte >= totalBytes) {
                    return@coroutineScope
                }
            } catch (ce: CancellationException) {
                if (unsavedBytes > 0L) {
                    withContext(NonCancellable) {
                        suspendRunCatching { onCheckpoint() }
                    }
                }
                throw ce
            } catch (e: IOException) {
                attempt++
                if (unsavedBytes > 0L) {
                    unsavedBytes = 0L
                    suspendRunCatching { onCheckpoint() }
                }
                val fails = timeoutFailures.incrementAndGet()
                if (fails > 2 && concurrencyLimit.get() > 8) {
                    concurrencyLimit.set(8)
                }
                if (attempt >= MAX_CHUNK_RETRIES) throw e
                val backoff = (500L * attempt).coerceAtMost(4_000L)
                delay(backoff)
            }
        }
    }
}
