package com.anima.app.core.download

import com.anima.app.core.common.Formatters
import com.anima.app.core.data.DownloadEntity
import com.anima.app.core.model.DownloadStatus
import com.anima.app.core.model.LocalSubtitleAsset
import com.anima.app.core.model.SubtitleFormat
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class OfflineDownloadHelperTest {

    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    @Test
    fun buildDownloadIdAndSanitizeProduceDeterministicSafeIds() {
        val id = OfflineDownloadHelper.buildDownloadId("anilist:21", 12, "sub")
        assertEquals("anilist:21::ep_12::SUB", id)

        val safe = OfflineDownloadHelper.sanitizePathSegment(id)
        assertTrue(safe.none { it == ':' || it == '/' || it == ' ' })
        assertTrue(safe.contains("ep_12"))
    }

    @Test
    fun mapMedia3StateCoversAllDownloadLifecycleTransitions() {
        assertEquals(DownloadStatus.QUEUED, OfflineDownloadHelper.mapMedia3State(0, 0))
        assertEquals(DownloadStatus.PAUSED, OfflineDownloadHelper.mapMedia3State(1, 1))
        assertEquals(DownloadStatus.DOWNLOADING, OfflineDownloadHelper.mapMedia3State(2, 0))
        assertEquals(DownloadStatus.COMPLETED, OfflineDownloadHelper.mapMedia3State(3, 0))
        assertEquals(DownloadStatus.FAILED, OfflineDownloadHelper.mapMedia3State(4, 0))
        assertEquals(DownloadStatus.PAUSED, OfflineDownloadHelper.mapMedia3State(5, 0))
        assertEquals(DownloadStatus.DOWNLOADING, OfflineDownloadHelper.mapMedia3State(7, 0))
    }

    @Test
    fun resolveOfflinePlaybackRequiresCompletedMediaAndFiltersMissingSubtitleFiles() {
        val tempDir = Files.createTempDirectory("anima_dl_test").toFile()
        try {
            val assFile = File(tempDir, "ep1.ass").apply { writeText("[Script Info]\nTitle: Test") }
            val missingFile = File(tempDir, "deleted.vtt")

            val subsJson = json.encodeToString(
                listOf(
                    LocalSubtitleAsset(
                        label = "English",
                        language = "en",
                        format = "ASS",
                        localPath = assFile.absolutePath,
                    ),
                    LocalSubtitleAsset(
                        label = "Spanish",
                        language = "es",
                        format = "VTT",
                        localPath = missingFile.absolutePath,
                    ),
                ),
            )

            val entity = DownloadEntity(
                downloadId = "anilist:1::ep_1::SUB",
                animePrimaryId = "anilist:1",
                animeTitle = "Cowboy Bebop",
                episodeNumber = 1,
                streamUrl = "https://cdn.example/master.m3u8",
                subtitlesJson = subsJson,
                status = DownloadStatus.COMPLETED.wireValue,
                progressFraction = 1f,
                bytesDownloaded = 150_000_000L,
                contentLengthBytes = 150_000_000L,
                createdAtEpochMs = 1000L,
                updatedAtEpochMs = 2000L,
            )

            assertNull(OfflineDownloadHelper.resolveOfflinePlayback(entity, isMediaCachedComplete = false, json = json))
            assertNull(
                OfflineDownloadHelper.resolveOfflinePlayback(
                    entity.copy(status = DownloadStatus.PAUSED.wireValue),
                    isMediaCachedComplete = true,
                    json = json,
                ),
            )

            val resolved = OfflineDownloadHelper.resolveOfflinePlayback(entity, isMediaCachedComplete = true, json = json)
            assertNotNull(resolved)
            assertEquals(1, resolved!!.localSubtitles.size)
            assertEquals(SubtitleFormat.ASS, resolved.localSubtitles.first().format)
            assertTrue(resolved.localSubtitles.first().url.startsWith("file:"))
            assertTrue(resolved.localSubtitles.first().label.contains("Offline"))
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun formatBytesFormatsReadableUnits() {
        assertEquals("512 B", Formatters.formatBytes(512L))
        assertEquals("2.0 KB", Formatters.formatBytes(2048L))
        assertEquals("1.5 MB", Formatters.formatBytes(1572864L))
    }
}
