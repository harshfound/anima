package com.anima.app.core.download

import android.os.SystemClock
import co.touchlab.kermit.Logger
import com.anima.app.core.common.Formatters
import com.anima.app.core.common.suspendRunCatching
import com.anima.app.core.data.DownloadDao
import com.anima.app.core.data.DownloadEntity
import com.anima.app.core.datastore.PlaybackBandwidthStore
import com.anima.app.core.datastore.UserPreferencesStore
import com.anima.app.core.model.DownloadStatus
import com.anima.app.core.model.LocalSubtitleAsset
import com.anima.app.core.model.StreamFormat
import com.anima.app.core.network.AnimaHttpClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.net.URI
import java.util.concurrent.ConcurrentHashMap
import com.anima.app.core.playback.DataUriCodec

/**
 * Coordinates parallel MP4 / HLS episode download jobs, Wi-Fi waiting gates, throttled SQLite
 * progress persistence, and in-memory notification progress tracking.
 */
internal class ParallelDownloadCoordinator(
    httpClient: AnimaHttpClient,
    private val downloadDao: DownloadDao,
    private val preferencesStore: UserPreferencesStore,
    private val bandwidthStore: PlaybackBandwidthStore,
    private val notificationHelper: DownloadNotificationHelper,
    private val episodesDir: File,
    private val applicationScope: CoroutineScope,
    private val json: Json,
) {
    private val log = Logger.withTag("ParallelDownloadCoordinator")
    val parallelMp4Downloader = ParallelMp4Downloader(httpClient = httpClient, json = json)
    val hlsParallelDownloader = HlsParallelDownloader(httpClient = httpClient)

    private val downloadJobs = ConcurrentHashMap<String, Job>()
    private val activeTransfers = ConcurrentHashMap<String, ActiveTransferSnapshot>()
    private val episodeConcurrencyGate = Semaphore(2)
    private val lastProgressSyncAtMs = ConcurrentHashMap<String, Long>()
    private val speedSamplesById = ConcurrentHashMap<String, Pair<Long, Long>>()

    fun launchDownloadJob(
        entity: DownloadEntity,
        inlinePlaylist: String?,
        preferredQuality: String,
        episodeDurationSeconds: Int?,
        subtitleAssetsJob: Deferred<List<LocalSubtitleAsset>>? = null,
    ) {
        val downloadId = entity.downloadId
        downloadJobs.remove(downloadId)?.cancel()
        activeTransfers[downloadId] = ActiveTransferSnapshot(entity.episodeNumber, entity.progressFraction)

        val job = applicationScope.launch(Dispatchers.IO) {
            episodeConcurrencyGate.withPermit {
                val safeId = OfflineDownloadHelper.sanitizePathSegment(downloadId)
                val episodeWorkDir = File(episodesDir, safeId).apply { mkdirs() }
                val finalMp4File = File(episodeWorkDir, "episode.mp4")

                try {
                    waitForWifiIfRequired(entity)
                    downloadDao.updateTransferState(
                        downloadId = downloadId,
                        status = DownloadStatus.DOWNLOADING.wireValue,
                        progressFraction = entity.progressFraction,
                        bytesDownloaded = entity.bytesDownloaded,
                        contentLengthBytes = entity.contentLengthBytes,
                        errorMessage = null,
                        updatedAtEpochMs = System.currentTimeMillis(),
                    )
                    notificationHelper.updateNotification(activeTransfers.values)

                    val headers = OfflineDownloadHelper.parseHeadersJson(entity.headersJson, json)
                    val isWifi = bandwidthStore.isCurrentlyUnmeteredWifi()
                    val inlineFromManifestFile = resolveInlineManifest(entity, inlinePlaylist)
                    val isHls = entity.streamFormat.equals(StreamFormat.HLS.name, ignoreCase = true) ||
                        entity.streamUrl.contains(".m3u8", ignoreCase = true) ||
                        !inlineFromManifestFile.isNullOrBlank() ||
                        DataUriCodec.isDataUri(entity.streamUrl)
                    val isMp4 = (!isHls && entity.streamFormat.equals(StreamFormat.MP4.name, ignoreCase = true)) ||
                        (!isHls && DataUriCodec.isHttpUrl(entity.streamUrl) && !entity.streamUrl.contains(".m3u8", ignoreCase = true))

                    val progressHandler: (Long, Long) -> Unit = { bytesDone, totalBytes ->
                        syncParallelProgress(
                            downloadId = downloadId,
                            animeTitle = entity.animeTitle,
                            epNum = entity.episodeNumber,
                            bytesDownloaded = bytesDone,
                            totalBytes = totalBytes,
                        )
                    }

                    val finalPlayableUri: String
                    val finalFormatName: String
                    val finalBytes: Long

                    if (isMp4) {
                        val savedMp4 = parallelMp4Downloader.download(
                            url = entity.streamUrl,
                            headers = headers,
                            workDir = episodeWorkDir,
                            outputFile = finalMp4File,
                            isUnmeteredWifi = isWifi,
                            episodeDurationSeconds = episodeDurationSeconds,
                            onProgress = progressHandler,
                        )
                        finalPlayableUri = "file://${savedMp4.absolutePath}"
                        finalFormatName = StreamFormat.MP4.name
                        finalBytes = savedMp4.length()
                    } else {
                        val hlsResult = hlsParallelDownloader.download(
                            url = entity.streamUrl,
                            inlinePlaylist = inlineFromManifestFile,
                            headers = headers,
                            workDir = episodeWorkDir,
                            outputMp4File = finalMp4File,
                            preferredQuality = preferredQuality,
                            preferEnglishAudio = entity.category.equals("DUB", ignoreCase = true),
                            isUnmeteredWifi = isWifi,
                            episodeDurationSeconds = episodeDurationSeconds,
                            onProgress = progressHandler,
                        )
                        finalPlayableUri = hlsResult.playableUri
                        finalFormatName = if (hlsResult.isSingleMp4File) StreamFormat.MP4.name else StreamFormat.HLS.name
                        finalBytes = hlsResult.totalBytes
                    }

                    val savedSubs = suspendRunCatching { subtitleAssetsJob?.await() }.getOrNull().orEmpty()
                    val latestEntity = downloadDao.getById(downloadId) ?: entity
                    val subtitlesJson = if (savedSubs.isNotEmpty()) {
                        json.encodeToString(savedSubs)
                    } else {
                        latestEntity.subtitlesJson
                    }
                    downloadDao.upsert(
                        latestEntity.copy(
                            streamUrl = finalPlayableUri,
                            streamFormat = finalFormatName,
                            subtitlesJson = subtitlesJson,
                            status = DownloadStatus.COMPLETED.wireValue,
                            progressFraction = 1f,
                            bytesDownloaded = finalBytes,
                            contentLengthBytes = finalBytes,
                            errorMessage = null,
                            updatedAtEpochMs = System.currentTimeMillis(),
                        ),
                    )
                    activeTransfers.remove(downloadId)
                    notificationHelper.updateNotification(
                        activeTransfers = activeTransfers.values,
                        completedTitle = "${entity.animeTitle} · Ep ${entity.episodeNumber}",
                    )
                } catch (ce: CancellationException) {
                    activeTransfers.remove(downloadId)
                    throw ce
                } catch (t: Throwable) {
                    log.w(t) { "Parallel download failed for $downloadId" }
                    activeTransfers.remove(downloadId)
                    val cur = downloadDao.getById(downloadId)
                    if (cur != null && DownloadStatus.fromWire(cur.status) != DownloadStatus.PAUSED) {
                        downloadDao.updateTransferState(
                            downloadId = downloadId,
                            status = DownloadStatus.FAILED.wireValue,
                            progressFraction = cur.progressFraction,
                            bytesDownloaded = cur.bytesDownloaded,
                            contentLengthBytes = cur.contentLengthBytes,
                            errorMessage = t.message ?: "Download failed",
                            updatedAtEpochMs = System.currentTimeMillis(),
                        )
                        notificationHelper.updateNotification(activeTransfers.values)
                    }
                } finally {
                    downloadJobs.remove(downloadId)
                    activeTransfers.remove(downloadId)
                    speedSamplesById.remove(downloadId)
                    lastProgressSyncAtMs.remove(downloadId)
                }
            }
        }
        downloadJobs[downloadId] = job
    }

    fun cancelJob(downloadId: String) {
        downloadJobs.remove(downloadId)?.cancel()
        activeTransfers.remove(downloadId)
        speedSamplesById.remove(downloadId)
        lastProgressSyncAtMs.remove(downloadId)
    }

    fun cancelAllJobs() {
        downloadJobs.values.forEach { it.cancel() }
        downloadJobs.clear()
        activeTransfers.clear()
        speedSamplesById.clear()
        lastProgressSyncAtMs.clear()
    }

    fun refreshActiveNotifications() {
        notificationHelper.updateNotification(activeTransfers.values)
    }

    private suspend fun waitForWifiIfRequired(entity: DownloadEntity) {
        val prefs = preferencesStore.current()
        if (!prefs.wifiOnlyDownloads || bandwidthStore.isCurrentlyUnmeteredWifi()) return
        downloadDao.updateTransferState(
            downloadId = entity.downloadId,
            status = DownloadStatus.QUEUED.wireValue,
            progressFraction = entity.progressFraction,
            bytesDownloaded = entity.bytesDownloaded,
            contentLengthBytes = entity.contentLengthBytes,
            errorMessage = "Waiting for Wi-Fi",
            updatedAtEpochMs = System.currentTimeMillis(),
        )
        notificationHelper.updateNotification(activeTransfers.values)
        while (preferencesStore.current().wifiOnlyDownloads && !bandwidthStore.isCurrentlyUnmeteredWifi()) {
            delay(2_500L)
        }
    }

    private fun resolveInlineManifest(entity: DownloadEntity, inlinePlaylist: String?): String? = when {
        !inlinePlaylist.isNullOrBlank() -> inlinePlaylist
        DataUriCodec.isDataUri(entity.streamUrl) -> DataUriCodec.decodeText(entity.streamUrl)
        entity.streamUrl.startsWith("file:", ignoreCase = true) &&
            entity.streamUrl.contains("/manifests/") -> {
            runCatching { File(URI(entity.streamUrl)).readText() }.getOrNull()
        }
        else -> null
    }

    private fun syncParallelProgress(
        downloadId: String,
        animeTitle: String,
        epNum: Int,
        bytesDownloaded: Long,
        totalBytes: Long,
    ) {
        val nowElapsed = SystemClock.elapsedRealtime()
        val prevSync = lastProgressSyncAtMs[downloadId] ?: 0L
        if (nowElapsed - prevSync < 450L) return
        lastProgressSyncAtMs[downloadId] = nowElapsed

        val prevSample = speedSamplesById[downloadId]
        val speedLabel = if (prevSample != null && nowElapsed > prevSample.first) {
            val deltaMs = (nowElapsed - prevSample.first).coerceAtLeast(1L)
            val deltaBytes = (bytesDownloaded - prevSample.second).coerceAtLeast(0L)
            val bps = (deltaBytes * 1000.0) / deltaMs
            if (bps >= 1024.0) "${Formatters.formatBytes(bps.toLong())}/s" else null
        } else {
            null
        }
        speedSamplesById[downloadId] = nowElapsed to bytesDownloaded

        val safeTotal = totalBytes.coerceAtLeast(bytesDownloaded).coerceAtLeast(1L)
        val fraction = if (totalBytes > 0L) {
            (bytesDownloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 0.99f)
        } else {
            0.05f
        }
        activeTransfers[downloadId] = ActiveTransferSnapshot(epNum, fraction)

        applicationScope.launch(Dispatchers.IO) {
            downloadDao.updateTransferState(
                downloadId = downloadId,
                status = DownloadStatus.DOWNLOADING.wireValue,
                progressFraction = fraction,
                bytesDownloaded = bytesDownloaded,
                contentLengthBytes = safeTotal,
                errorMessage = speedLabel,
                updatedAtEpochMs = System.currentTimeMillis(),
            )
            notificationHelper.updateNotification(
                activeTransfers = activeTransfers.values,
                activeOverrideText = "$animeTitle Ep $epNum · ${(fraction * 100).toInt()}%${speedLabel?.let { " · $it" }.orEmpty()}",
            )
        }
    }
}
