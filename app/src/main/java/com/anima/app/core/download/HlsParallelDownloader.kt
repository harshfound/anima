package com.anima.app.core.download

import co.touchlab.kermit.Logger
import com.anima.app.core.network.AnimaHttpClient
import com.anima.app.core.playback.PlayerHeaders
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

data class HlsDownloadResult(
    val playableUri: String,
    val totalBytes: Long,
    val isSingleMp4File: Boolean,
)

/**
 * Adaptive multi-worker HLS downloader supporting `hls-ts`, `hls-aes128`, `#EXT-X-MAP`,
 * and separate demuxed audio renditions with lossless MP4 remuxing and local HLS fallback.
 */
internal class HlsParallelDownloader(
    private val httpClient: AnimaHttpClient,
) {
    private val log = Logger.withTag("HlsParallelDownloader")
    private val sizeProber = HlsSizeProber(httpClient)
    private val segmentWorker = HlsSegmentWorker(httpClient)

    suspend fun probeHlsEstimatedBytes(
        url: String,
        inlinePlaylist: String?,
        headers: Map<String, String>,
        preferredQuality: String?,
        preferEnglishAudio: Boolean = false,
    ): Long? = withContext(Dispatchers.IO) {
        sizeProber.probeHlsEstimatedBytes(
            url = url,
            inlinePlaylist = inlinePlaylist,
            headers = headers,
            preferredQuality = preferredQuality,
            preferEnglishAudio = preferEnglishAudio,
        )
    }

    suspend fun download(
        url: String,
        inlinePlaylist: String?,
        headers: Map<String, String>,
        workDir: File,
        outputMp4File: File,
        preferredQuality: String?,
        preferEnglishAudio: Boolean,
        isUnmeteredWifi: Boolean,
        episodeDurationSeconds: Int?,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit,
    ): HlsDownloadResult = withContext(Dispatchers.IO) {
        workDir.mkdirs()
        outputMp4File.parentFile?.mkdirs()

        val exactHeaders = PlayerHeaders.splitExactHeaders(headers, uri = url, cookieJar = httpClient.cookieJar).allHeaders
        val rootText = inlinePlaylist?.takeIf { it.isNotBlank() }
            ?: sizeProber.fetchTextWithTimeout(url, exactHeaders)
            ?: throw IOException("Failed to load HLS playlist from $url")

        val videoUrl: String
        val videoText: String
        var audioUrl: String? = null
        var variantBandwidth = 0L

        if (HlsPlaylistParser.isMasterPlaylist(rootText)) {
            val master = HlsPlaylistParser.parseMasterPlaylist(url, rootText)
            val chosenVariant = HlsPlaylistParser.pickBestVariant(master.variants, preferredQuality)
                ?: throw IOException("Master HLS playlist contained zero playable variants")
            variantBandwidth = chosenVariant.bandwidth
            videoUrl = chosenVariant.url
            videoText = sizeProber.fetchTextWithTimeout(videoUrl, exactHeaders)
                ?: throw IOException("Failed to fetch HLS child video playlist")
            audioUrl = HlsPlaylistParser.pickAudioRendition(
                renditions = master.audioRenditions,
                audioGroupId = chosenVariant.audioGroupId,
                preferEnglish = preferEnglishAudio,
            )?.uri
        } else {
            videoUrl = url
            videoText = rootText
        }

        val videoPlaylist = HlsPlaylistParser.parseMediaPlaylist(videoUrl, videoText)
        if (videoPlaylist.segments.isEmpty()) throw IOException("HLS child playlist has 0 media segments")

        val audioPlaylist = audioUrl?.let { aUrl ->
            sizeProber.fetchTextWithTimeout(aUrl, exactHeaders)
                ?.let { HlsPlaylistParser.parseMediaPlaylist(aUrl, it) }
                ?.takeIf { it.segments.isNotEmpty() }
        }

        val estimatedTotalBytes = HlsPlaylistParser.estimateBytesFromBandwidth(
            totalDurationSec = videoPlaylist.totalDurationSec,
            bandwidthBps = variantBandwidth,
        ) ?: 0L

        val videoSegsDir = File(workDir, "video_segs").apply { mkdirs() }
        val audioSegsDir = File(workDir, "audio_segs").apply { mkdirs() }
        val keysCache = ConcurrentHashMap<String, ByteArray>()
        val mapsCache = ConcurrentHashMap<String, ByteArray>()

        val allSegments = videoPlaylist.segments + audioPlaylist?.segments.orEmpty()
        allSegments.mapNotNull { it.key?.uri }.distinct().forEach { keyUri ->
            keysCache[keyUri] = segmentWorker.fetchBinaryRequired(keyUri, exactHeaders, byteRange = null)
        }
        allSegments.mapNotNull { it.map }.distinctBy { it.uri to it.byteRange }.forEach { mapSpec ->
            mapsCache[HlsMediaRemuxer.mapKey(mapSpec)] =
                segmentWorker.fetchBinaryRequired(mapSpec.uri, exactHeaders, mapSpec.byteRange)
        }

        val totalSegmentCount = videoPlaylist.segments.size + (audioPlaylist?.segments?.size ?: 0)
        val initialWorkers = if (isUnmeteredWifi) 10 else 6
        val throttleWorkers = AtomicInteger(initialWorkers)
        val completedSegments = AtomicInteger(0)
        val downloadedBytes = AtomicLong(0L)
        val lastNotifyAt = AtomicLong(0L)

        segmentWorker.preCountCheckpointedSegments(videoPlaylist, videoSegsDir, completedSegments, downloadedBytes)
        if (audioPlaylist != null) {
            segmentWorker.preCountCheckpointedSegments(audioPlaylist, audioSegsDir, completedSegments, downloadedBytes)
        }

        fun reportProgress() {
            val now = System.currentTimeMillis()
            val prev = lastNotifyAt.get()
            if (now - prev >= 350L && lastNotifyAt.compareAndSet(prev, now)) {
                val doneSegs = completedSegments.get().coerceAtLeast(1)
                val bytesSoFar = downloadedBytes.get()
                val projectedTotal = maxOf(
                    estimatedTotalBytes,
                    ((bytesSoFar.toDouble() / doneSegs) * totalSegmentCount).toLong(),
                )
                onProgress(bytesSoFar, projectedTotal)
            }
        }

        segmentWorker.downloadTrackSegments(
            playlist = videoPlaylist,
            targetDir = videoSegsDir,
            initialWorkers = initialWorkers,
            throttleWorkers = throttleWorkers,
            exactHeaders = exactHeaders,
            keysCache = keysCache,
            completedSegments = completedSegments,
            downloadedBytes = downloadedBytes,
            onSegmentFinished = ::reportProgress,
        )
        if (audioPlaylist != null) {
            segmentWorker.downloadTrackSegments(
                playlist = audioPlaylist,
                targetDir = audioSegsDir,
                initialWorkers = initialWorkers,
                throttleWorkers = throttleWorkers,
                exactHeaders = exactHeaders,
                keysCache = keysCache,
                completedSegments = completedSegments,
                downloadedBytes = downloadedBytes,
                onSegmentFinished = ::reportProgress,
            )
        }

        val sizeCheck = DownloadIntegrityValidator.validateTotalDownloadedBytes(
            totalBytes = downloadedBytes.get(),
            expectedEstimatedBytes = estimatedTotalBytes.takeIf { it > 0L },
            episodeDurationSeconds = episodeDurationSeconds,
        )
        if (sizeCheck is DownloadIntegrityResult.Invalid) throw IOException(sizeCheck.reason)

        finalizeHlsOutput(
            workDir = workDir,
            outputMp4File = outputMp4File,
            videoPlaylist = videoPlaylist,
            audioPlaylist = audioPlaylist,
            videoSegsDir = videoSegsDir,
            audioSegsDir = audioSegsDir,
            mapsCache = mapsCache,
            estimatedTotalBytes = estimatedTotalBytes,
            episodeDurationSeconds = episodeDurationSeconds,
            onProgress = onProgress,
        )
    }

    private fun finalizeHlsOutput(
        workDir: File,
        outputMp4File: File,
        videoPlaylist: HlsMediaPlaylist,
        audioPlaylist: HlsMediaPlaylist?,
        videoSegsDir: File,
        audioSegsDir: File,
        mapsCache: Map<String, ByteArray>,
        estimatedTotalBytes: Long,
        episodeDurationSeconds: Int?,
        onProgress: (Long, Long) -> Unit,
    ): HlsDownloadResult {
        val isVideoFmp4 = videoPlaylist.segments.any { it.map != null }
        val videoRawFile = File(workDir, if (isVideoFmp4) "raw_video.mp4" else "raw_video.ts")
        HlsMediaRemuxer.concatenateTrackFiles(videoPlaylist.segments, videoSegsDir, mapsCache, videoRawFile)

        val audioRawFile = audioPlaylist?.let { aList ->
            val isAudioFmp4 = aList.segments.any { it.map != null }
            File(workDir, if (isAudioFmp4) "raw_audio.mp4" else "raw_audio.ts").also { out ->
                HlsMediaRemuxer.concatenateTrackFiles(aList.segments, audioSegsDir, mapsCache, out)
            }
        }

        val muxedOk = runCatching {
            HlsMediaRemuxer.remuxToMp4Lossless(videoRawFile, audioRawFile, outputMp4File)
        }.onFailure { err ->
            log.w(err) { "MediaMuxer lossless remux fallback to local unencrypted HLS" }
            outputMp4File.delete()
        }.getOrDefault(false)

        if (muxedOk) {
            val check = DownloadIntegrityValidator.validateSingleMediaFile(
                file = outputMp4File,
                expectedEstimatedBytes = estimatedTotalBytes.takeIf { it > 0L },
                episodeDurationSeconds = episodeDurationSeconds,
            )
            if (check is DownloadIntegrityResult.Valid) {
                videoRawFile.delete()
                audioRawFile?.delete()
                videoSegsDir.deleteRecursively()
                audioSegsDir.deleteRecursively()
                onProgress(check.sizeBytes, check.sizeBytes)
                return HlsDownloadResult("file://${outputMp4File.absolutePath}", check.sizeBytes, true)
            }
            if (check is DownloadIntegrityResult.Invalid) {
                log.w { "Muxed MP4 failed validation (${check.reason}); using local HLS fallback" }
                outputMp4File.delete()
            }
        }

        videoSegsDir.deleteRecursively()
        audioSegsDir.deleteRecursively()
        val masterM3u8 = HlsMediaRemuxer.writeLocalUnencryptedHlsManifest(
            workDir = workDir,
            videoFile = videoRawFile,
            videoDurationSec = videoPlaylist.totalDurationSec,
            audioFile = audioRawFile,
            audioDurationSec = audioPlaylist?.totalDurationSec ?: videoPlaylist.totalDurationSec,
        )
        val totalOutBytes = videoRawFile.length() + (audioRawFile?.length() ?: 0L)
        onProgress(totalOutBytes, totalOutBytes)
        return HlsDownloadResult("file://${masterM3u8.absolutePath}", totalOutBytes, false)
    }
}
