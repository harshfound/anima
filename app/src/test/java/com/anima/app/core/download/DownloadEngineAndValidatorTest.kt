package com.anima.app.core.download

import com.anima.app.core.model.AudioCategory
import com.anima.app.core.model.StreamFormat
import com.anima.app.core.model.StreamPresentation
import com.anima.app.core.model.StreamSource
import com.anima.app.core.model.SubtitleFormat
import com.anima.app.core.network.AnimaHttpClient
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.io.path.createTempDirectory
import com.anima.app.core.playback.PlayerTrackDefaults
import com.anima.app.core.playback.StreamSelector
import com.anima.app.core.subtitle.SubtitleEngine
import com.anima.app.core.playback.SubtitleOption

class DownloadEngineAndValidatorTest {

    @Test
    fun validatorRejectsStubsHtmlAndShortDurationAndAcceptsValidMp4() {
        val dir = createTempDirectory("anima_val_test").toFile()
        try {
            val stub = File(dir, "stub.mp4").apply { writeBytes(ByteArray(95_000)) }
            val html = File(dir, "error.mp4").apply {
                writeBytes("<!DOCTYPE html><html><body>403</body></html>".toByteArray())
            }
            val playlist = File(dir, "fake.mp4").apply {
                writeBytes("#EXTM3U\n#EXTINF:6,\nseg.ts\n".toByteArray())
            }

            assertTrue(
                DownloadIntegrityValidator.validateSingleMediaFile(
                    file = stub,
                    episodeDurationSeconds = 1440,
                ) is DownloadIntegrityResult.Invalid,
            )
            assertTrue(
                DownloadIntegrityValidator.looksLikeHtmlOrPlaylistMagic(html.readBytes()),
            )
            assertTrue(
                DownloadIntegrityValidator.looksLikeHtmlOrPlaylistMagic(playlist.readBytes()),
            )

            // Valid 6 MB MP4 headered file with short-ep duration passes
            val validBytes = ByteArray(6 * 1024 * 1024)
            validBytes[4] = 'f'.code.toByte()
            validBytes[5] = 't'.code.toByte()
            validBytes[6] = 'y'.code.toByte()
            validBytes[7] = 'p'.code.toByte()
            val validMp4 = File(dir, "valid.mp4").apply { writeBytes(validBytes) }

            assertTrue(
                DownloadIntegrityValidator.validateSingleMediaFile(
                    file = validMp4,
                    expectedEstimatedBytes = 6L * 1024L * 1024L,
                    episodeDurationSeconds = 180,
                    durationProbeMs = { 180_000L },
                ) is DownloadIntegrityResult.Valid,
            )

            // Long episode (>10 min) reporting <60s actual media duration is rejected
            assertTrue(
                DownloadIntegrityValidator.validateSingleMediaFile(
                    file = validMp4,
                    expectedEstimatedBytes = 6L * 1024L * 1024L,
                    episodeDurationSeconds = 1440,
                    durationProbeMs = { 12_000L },
                ) is DownloadIntegrityResult.Invalid,
            )
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun splitRangesCoversFileContiguouslyIn16Chunks() {
        val total = 10_485_763L
        val chunks = ParallelMp4Downloader.splitRanges(total, 16)
        assertEquals(16, chunks.size)
        assertEquals(0L, chunks.first().startByte)
        assertEquals(total - 1L, chunks.last().endByte)
        for (i in 0 until chunks.lastIndex) {
            assertEquals(chunks[i].endByte + 1L, chunks[i + 1].startByte)
        }
        assertEquals(total, chunks.sumOf { (it.endByte - it.startByte) + 1L })
    }

    @Test
    fun parallelMp4DownloaderDownloadsAndReassembles16ChunksAccurately() = runTest {
        val sizeBytes = 5_500_000
        val payload = ByteArray(sizeBytes) { (it * 31 % 251).toByte() }
        payload[4] = 'f'.code.toByte()
        payload[5] = 't'.code.toByte()
        payload[6] = 'y'.code.toByte()
        payload[7] = 'p'.code.toByte()

        val rangeCallCount = AtomicInteger(0)
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.method == "HEAD") {
                    return MockResponse()
                        .setResponseCode(200)
                        .addHeader("Accept-Ranges", "bytes")
                        .addHeader("Content-Length", sizeBytes.toString())
                        .addHeader("Content-Type", "video/mp4")
                }
                val range = request.getHeader("Range") ?: ""
                if (range.startsWith("bytes=")) {
                    rangeCallCount.incrementAndGet()
                    val bounds = range.removePrefix("bytes=").split('-')
                    val start = bounds[0].toInt()
                    val end = bounds[1].toIntOrNull()?.coerceAtMost(sizeBytes - 1) ?: (sizeBytes - 1)
                    val slice = payload.copyOfRange(start, end + 1)
                    return MockResponse()
                        .setResponseCode(206)
                        .addHeader("Accept-Ranges", "bytes")
                        .addHeader("Content-Range", "bytes $start-$end/$sizeBytes")
                        .setBody(Buffer().write(slice))
                }
                return MockResponse().setResponseCode(400)
            }
        }
        server.start()

        val workDir = createTempDirectory("mp4_16_work").toFile()
        try {
            val downloader = ParallelMp4Downloader(AnimaHttpClient())
            val outFile = File(workDir, "episode.mp4")
            val resultFile = downloader.download(
                url = server.url("/video/ep1.mp4").toString(),
                headers = mapOf("User-Agent" to "AnimaTest/1.0"),
                workDir = File(workDir, "tmp"),
                outputFile = outFile,
                isUnmeteredWifi = true,
                episodeDurationSeconds = 300,
                onProgress = { _, _ -> },
            )

            assertEquals(16, rangeCallCount.get())
            assertArrayEquals(payload, resultFile.readBytes())
        } finally {
            server.shutdown()
            workDir.deleteRecursively()
        }
    }

    @Test
    fun hlsParallelDownloaderDecryptsAes128AndHandlesDisguisedWebpSegments() = runTest {
        val aesKey = ByteArray(16) { (it + 1).toByte() }
        val plainChunks = List(6) { idx ->
            ByteArray(1_000_000) { pos ->
                if (pos % 188 == 0) 0x47.toByte() else ((pos + idx) % 199).toByte()
            }
        }
        val cipherChunks = plainChunks.mapIndexed { idx, plain ->
            val iv = HlsPlaylistParser.deriveAes128Iv(null, (idx + 1).toLong())
            val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(aesKey, "AES"), IvParameterSpec(iv))
            cipher.doFinal(plain)
        }

        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val p = request.path.orEmpty()
                return when {
                    p == "/master.m3u8" -> {
                        assertEquals("https://ref.test/", request.getHeader("Referer"))
                        MockResponse().setResponseCode(200).setBody(
                            """
                            #EXTM3U
                            #EXT-X-STREAM-INF:BANDWIDTH=3000000,RESOLUTION=1920x1080
                            /child.m3u8
                            """.trimIndent(),
                        )
                    }
                    p == "/child.m3u8" -> MockResponse().setResponseCode(200).setBody(
                        buildString {
                            appendLine("#EXTM3U")
                            appendLine("#EXT-X-MEDIA-SEQUENCE:1")
                            appendLine("""#EXT-X-KEY:METHOD=AES-128,URI="/key.bin"""")
                            cipherChunks.indices.forEach { idx ->
                                appendLine("#EXTINF:10.0,")
                                appendLine("/seg_${idx}.webp")
                            }
                            appendLine("#EXT-X-ENDLIST")
                        },
                    )
                    p == "/key.bin" -> {
                        assertEquals("https://ref.test/", request.getHeader("Referer"))
                        MockResponse().setResponseCode(200).setBody(Buffer().write(aesKey))
                    }
                    p.startsWith("/seg_") -> {
                        val idx = p.substringAfter("/seg_").substringBefore('.').toInt()
                        MockResponse()
                            .setResponseCode(200)
                            .addHeader("Content-Type", "image/webp")
                            .setBody(Buffer().write(cipherChunks[idx]))
                    }
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        server.start()

        val workDir = createTempDirectory("hls_aes_work").toFile()
        try {
            val downloader = HlsParallelDownloader(AnimaHttpClient())
            val result = downloader.download(
                url = server.url("/master.m3u8").toString(),
                inlinePlaylist = null,
                headers = mapOf("Referer" to "https://ref.test/"),
                workDir = workDir,
                outputMp4File = File(workDir, "episode.mp4"),
                preferredQuality = "1080p",
                preferEnglishAudio = false,
                isUnmeteredWifi = true,
                episodeDurationSeconds = 300,
                onProgress = { _, _ -> },
            )

            assertEquals(6_000_000L, result.totalBytes)
            assertTrue(result.playableUri.startsWith("file://"))
            val rawVideo = File(workDir, "raw_video.ts")
            assertTrue(rawVideo.isFile && rawVideo.length() == 6_000_000L)
        } finally {
            server.shutdown()
            workDir.deleteRecursively()
        }
    }

    @Test
    fun streamSelectorRanksDownloadSourcesByFormatHealthAndQualityWithoutHardcoding() {
        val hlsLow = StreamSource(
            url = "https://hls1.test/m.m3u8",
            addonId = "provider_a",
            server = "LowHealth",
            format = StreamFormat.HLS,
            quality = "1080p",
            healthScore = 200,
        )
        val hlsHigh = StreamSource(
            url = "https://hls2.test/m.m3u8",
            addonId = "provider_a",
            server = "HighHealth",
            format = StreamFormat.HLS,
            quality = "1080p",
            healthScore = 900,
        )
        val mp4Direct = StreamSource(
            url = "https://direct.test/ep.mp4",
            addonId = "provider_b",
            server = "DirectMP4",
            format = StreamFormat.MP4,
            quality = "1080p",
            healthScore = 600,
        )

        val downloadOrder = StreamSelector.rankDownloadSources(listOf(hlsLow, hlsHigh, mp4Direct), "1080p")
        assertEquals("DirectMP4", downloadOrder.first().server)
        assertEquals("HighHealth", downloadOrder[1].server)
        assertEquals("LowHealth", downloadOrder.last().server)
    }

    @Test
    fun orderPickerOptionsPinsPreferredEnglishWhilePreservingAllLanguages() {
        val opts = listOf(
            SubtitleOption(id = PlayerTrackDefaults.SUBTITLE_OFF_ID, label = "Off", language = "", isOff = true),
            SubtitleOption(id = "es", label = "Spanish • Full", language = "es", format = SubtitleFormat.VTT),
            SubtitleOption(id = "en_ass", label = "English • Full", language = "en", format = SubtitleFormat.ASS),
            SubtitleOption(id = "ja", label = "Japanese • Full", language = "ja", format = SubtitleFormat.VTT),
        )
        val ordered = SubtitleEngine.orderPickerOptionsPinningPreferred(opts, preferredLanguage = "en")
        assertEquals(listOf(PlayerTrackDefaults.SUBTITLE_OFF_ID, "en_ass", "ja", "es"), ordered.map { it.id })
    }
}
