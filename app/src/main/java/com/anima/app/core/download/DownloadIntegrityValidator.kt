package com.anima.app.core.download

import android.media.MediaMetadataRetriever
import java.io.File

sealed interface DownloadIntegrityResult {
    data class Valid(val sizeBytes: Long) : DownloadIntegrityResult
    data class Invalid(val reason: String) : DownloadIntegrityResult
}

/**
 * Post-download anti-fake verification gate ensuring no `90 KB – 2 MB` stub, HTML error page,
 * raw un-muxed playlist text, or init-only fragment is ever marked `COMPLETED`.
 */
object DownloadIntegrityValidator {

    const val MIN_VALID_SHORT_EPISODE_BYTES = 5L * 1024L * 1024L
    const val MIN_VALID_STANDARD_EPISODE_BYTES = 10L * 1024L * 1024L
    private const val LONG_EPISODE_THRESHOLD_SECONDS = 600
    private const val MIN_EXPECTED_SIZE_RATIO = 0.25

    fun looksLikeHtmlOrPlaylistMagic(prefix: ByteArray): Boolean {
        if (prefix.isEmpty()) return true
        val sample = prefix.decodeToString(0, minOf(prefix.size, 512)).trimStart()
        return sample.startsWith("<!DOCTYPE", ignoreCase = true) ||
            sample.startsWith("<html", ignoreCase = true) ||
            sample.startsWith("<head", ignoreCase = true) ||
            sample.startsWith("#EXTM3U", ignoreCase = true) ||
            sample.startsWith("{\"error", ignoreCase = true)
    }

    fun isValidMediaHeaderPrefix(prefix: ByteArray): Boolean {
        if (prefix.size < 4 || looksLikeHtmlOrPlaylistMagic(prefix)) return false
        // Check MPEG-TS sync byte 0x47, ISO BMFF `ftyp`, EBML Matroska `0x1A45DFA3`, or valid binary
        val isMpegTs = prefix[0] == 0x47.toByte()
        val isMp4Box = prefix.size >= 8 &&
            prefix[4] == 'f'.code.toByte() &&
            prefix[5] == 't'.code.toByte() &&
            prefix[6] == 'y'.code.toByte() &&
            prefix[7] == 'p'.code.toByte()
        val isMatroska = prefix[0] == 0x1A.toByte() &&
            prefix[1] == 0x45.toByte() &&
            prefix[2] == 0xDF.toByte() &&
            prefix[3] == 0xA3.toByte()
        return isMpegTs || isMp4Box || isMatroska || !looksLikeAsciiText(prefix)
    }

    fun validateSingleMediaFile(
        file: File,
        expectedEstimatedBytes: Long? = null,
        episodeDurationSeconds: Int? = null,
        durationProbeMs: (File) -> Long? = ::probeMediaDurationMs,
    ): DownloadIntegrityResult {
        if (!file.isFile || !file.exists()) {
            return DownloadIntegrityResult.Invalid("Downloaded file is missing")
        }
        val actualBytes = file.length()
        val minSizeBytes = if ((episodeDurationSeconds ?: 0) >= LONG_EPISODE_THRESHOLD_SECONDS) {
            MIN_VALID_STANDARD_EPISODE_BYTES
        } else {
            MIN_VALID_SHORT_EPISODE_BYTES
        }
        if (actualBytes < minSizeBytes) {
            return DownloadIntegrityResult.Invalid(
                "Downloaded file too small (${OfflineDownloadHelper.formatBytes(actualBytes)}); likely stub/error",
            )
        }

        if (expectedEstimatedBytes != null && expectedEstimatedBytes >= 20L * 1024L * 1024L) {
            val minAllowed = (expectedEstimatedBytes * MIN_EXPECTED_SIZE_RATIO).toLong()
            if (actualBytes < minAllowed) {
                return DownloadIntegrityResult.Invalid(
                    "Incomplete download (${OfflineDownloadHelper.formatBytes(actualBytes)} vs expected ~${OfflineDownloadHelper.formatBytes(expectedEstimatedBytes)})",
                )
            }
        }

        val prefix = runCatching {
            file.inputStream().use { input ->
                val buf = ByteArray(512)
                val read = input.read(buf)
                if (read <= 0) ByteArray(0) else buf.copyOf(read)
            }
        }.getOrDefault(ByteArray(0))

        if (looksLikeHtmlOrPlaylistMagic(prefix)) {
            return DownloadIntegrityResult.Invalid("Server returned HTML/playlist instead of media video")
        }

        if ((episodeDurationSeconds ?: 0) >= LONG_EPISODE_THRESHOLD_SECONDS) {
            val durationMs = durationProbeMs(file)
            if (durationMs != null && durationMs > 0L && durationMs < 60_000L) {
                return DownloadIntegrityResult.Invalid(
                    "Video duration ${durationMs / 1000}s failed full-episode check",
                )
            }
        }

        return DownloadIntegrityResult.Valid(actualBytes)
    }

    fun validateTotalDownloadedBytes(
        totalBytes: Long,
        expectedEstimatedBytes: Long? = null,
        episodeDurationSeconds: Int? = null,
    ): DownloadIntegrityResult {
        val minSizeBytes = if ((episodeDurationSeconds ?: 0) >= LONG_EPISODE_THRESHOLD_SECONDS) {
            MIN_VALID_STANDARD_EPISODE_BYTES
        } else {
            MIN_VALID_SHORT_EPISODE_BYTES
        }
        if (totalBytes < minSizeBytes) {
            return DownloadIntegrityResult.Invalid(
                "Downloaded media too small (${OfflineDownloadHelper.formatBytes(totalBytes)}); aborted fake download",
            )
        }
        if (expectedEstimatedBytes != null && expectedEstimatedBytes >= 20L * 1024L * 1024L) {
            val minAllowed = (expectedEstimatedBytes * MIN_EXPECTED_SIZE_RATIO).toLong()
            if (totalBytes < minAllowed) {
                return DownloadIntegrityResult.Invalid(
                    "Downloaded ${OfflineDownloadHelper.formatBytes(totalBytes)} is below 25% of expected ~${OfflineDownloadHelper.formatBytes(expectedEstimatedBytes)}",
                )
            }
        }
        return DownloadIntegrityResult.Valid(totalBytes)
    }

    private fun looksLikeAsciiText(bytes: ByteArray): Boolean {
        val len = minOf(bytes.size, 64)
        var nonPrintable = 0
        for (i in 0 until len) {
            val b = bytes[i].toInt() and 0xFF
            if (b < 0x09 || (b in 0x0E..0x1F) || b > 0x7E) nonPrintable++
        }
        return nonPrintable == 0
    }

    private fun probeMediaDurationMs(file: File): Long? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }
}
