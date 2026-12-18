package com.anima.app.core.download

import com.anima.app.core.network.AnimaHttpClient
import com.anima.app.core.playback.DataUriCodec
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.random.Random

/**
 * Parallel HLS segment worker, binary/key fetcher, AES-128-CBC decryptor, and atomic checkpoint writer
 * extracted from [HlsParallelDownloader].
 */
internal class HlsSegmentWorker(
    private val httpClient: AnimaHttpClient,
) {
    fun preCountCheckpointedSegments(
        playlist: HlsMediaPlaylist,
        dir: File,
        completed: AtomicInteger,
        bytes: AtomicLong,
    ) {
        playlist.segments.forEach { seg ->
            val f = File(dir, HlsMediaRemuxer.segmentFileName(seg.index))
            if (f.isFile && f.length() > 0L) {
                completed.incrementAndGet()
                bytes.addAndGet(f.length())
            }
        }
    }

    suspend fun downloadTrackSegments(
        playlist: HlsMediaPlaylist,
        targetDir: File,
        initialWorkers: Int,
        throttleWorkers: AtomicInteger,
        exactHeaders: Map<String, String>,
        keysCache: Map<String, ByteArray>,
        completedSegments: AtomicInteger,
        downloadedBytes: AtomicLong,
        onSegmentFinished: () -> Unit,
    ) {
        val nextIdx = AtomicInteger(0)
        coroutineScope {
            val workers = List(initialWorkers) { workerId ->
                async {
                    while (isActive) {
                        if (workerId >= throttleWorkers.get()) {
                            delay(250L)
                            if (nextIdx.get() >= playlist.segments.size) break
                            continue
                        }
                        val idx = nextIdx.getAndIncrement()
                        if (idx >= playlist.segments.size) break
                        val seg = playlist.segments[idx]
                        val outFile = File(targetDir, HlsMediaRemuxer.segmentFileName(seg.index))
                        if (outFile.isFile && outFile.length() > 0L) continue
                        val plainBytes = downloadAndDecryptSegment(seg, exactHeaders, keysCache, throttleWorkers)
                        val tmp = File(targetDir, "${outFile.name}.tmp")
                        tmp.writeBytes(plainBytes)
                        if (!tmp.renameTo(outFile)) {
                            tmp.copyTo(outFile, overwrite = true)
                            tmp.delete()
                        }
                        completedSegments.incrementAndGet()
                        downloadedBytes.addAndGet(outFile.length())
                        onSegmentFinished()
                    }
                }
            }
            workers.awaitAll()
        }
    }

    fun fetchBinaryRequired(url: String, headers: Map<String, String>, byteRange: HlsByteRange?): ByteArray {
        if (DataUriCodec.isDataUri(url)) {
            return DataUriCodec.decodeBytes(url)
                ?: throw IOException("Failed decoding data URI binary payload")
        }
        if (!DataUriCodec.isHttpUrl(url)) throw IOException("Unsupported segment URL scheme for $url")
        val req = Request.Builder()
            .url(url)
            .apply {
                headers.forEach { (k, v) -> header(k, v) }
                if (byteRange != null) {
                    header("Range", "bytes=${byteRange.offset}-${byteRange.offset + byteRange.length - 1}")
                }
            }
            .build()
        httpClient.mediaOkHttpClient.newCall(req).execute().use { resp ->
            if (resp.code == 429) throw Http429Exception("HTTP 429 for $url")
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code} for $url")
            return resp.body.bytes()
        }
    }

    private suspend fun downloadAndDecryptSegment(
        segment: HlsSegmentSpec,
        headers: Map<String, String>,
        keysCache: Map<String, ByteArray>,
        throttleWorkers: AtomicInteger,
    ): ByteArray {
        var attempt = 0
        while (true) {
            try {
                val rawBytes = fetchBinaryRequired(segment.url, headers, segment.byteRange)
                if (rawBytes.isEmpty()) throw IOException("Empty segment ${segment.index}")
                if (DownloadIntegrityValidator.looksLikeHtmlOrPlaylistMagic(rawBytes)) {
                    throw IOException("HTML/playlist returned instead of media segment ${segment.index}")
                }
                val keySpec = segment.key
                if (keySpec != null && keySpec.method.equals("AES-128", ignoreCase = true) && !keySpec.uri.isNullOrBlank()) {
                    val keyBytes = keysCache[keySpec.uri]
                        ?: throw IOException("Missing AES-128 key for segment ${segment.index}")
                    val iv = HlsPlaylistParser.deriveAes128Iv(keySpec.ivHex, segment.sequenceNumber)
                    return decryptAes128Cbc(rawBytes, keyBytes, iv)
                }
                return rawBytes
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Http429Exception) {
                throttleWorkers.updateAndGet { cur -> maxOf(2, cur / 2) }
                attempt++
                if (attempt >= MAX_SEG_RETRIES) throw e
                delay(2_000L * attempt + Random.nextLong(250L, 900L))
            } catch (e: IOException) {
                attempt++
                if (attempt >= MAX_SEG_RETRIES) throw e
                delay(450L * attempt + Random.nextLong(100L, 400L))
            }
        }
    }

    private fun decryptAes128Cbc(cipherBytes: ByteArray, keyBytes: ByteArray, iv: ByteArray): ByteArray {
        val secretKey = SecretKeySpec(keyBytes, "AES")
        val ivSpec = IvParameterSpec(iv)
        return try {
            val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
            cipher.init(Cipher.DECRYPT_MODE, secretKey, ivSpec)
            cipher.doFinal(cipherBytes)
        } catch (_: Exception) {
            val noPad = Cipher.getInstance("AES/CBC/NoPadding")
            noPad.init(Cipher.DECRYPT_MODE, secretKey, ivSpec)
            noPad.doFinal(cipherBytes)
        }
    }

    private class Http429Exception(message: String) : IOException(message)

    companion object {
        private const val MAX_SEG_RETRIES = 6
    }
}
