package com.anima.app.core.download

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadManager
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.media3.exoplayer.offline.DownloadService
import androidx.media3.exoplayer.scheduler.Requirements
import com.anima.app.core.data.DownloadDao
import com.anima.app.core.data.DownloadEntity
import com.anima.app.core.datastore.UserPreferencesStore
import com.anima.app.core.model.AudioCategory
import com.anima.app.core.model.CanonicalIds
import com.anima.app.core.model.DownloadStatus
import com.anima.app.core.model.StreamSource
import com.anima.app.core.network.AnimaHttpClient
import com.anima.app.core.network.StreamHeaderRegistry
import com.anima.app.core.playback.DataUriCodec
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import java.io.File
import java.net.URI
import java.util.concurrent.Executors

/**
 * Owns offline download filesystem layout, Room/header hydration, Wi-Fi requirement observation,
 * offline playback resolution, and lazy legacy Media3 [SimpleCache] / [DownloadManager] storage.
 */
@OptIn(UnstableApi::class)
internal class DownloadStorePersistence(
    private val appContext: Context,
    private val httpClient: AnimaHttpClient,
    private val headerRegistry: StreamHeaderRegistry,
    private val downloadDao: DownloadDao,
    private val preferencesStore: UserPreferencesStore,
    private val applicationScope: CoroutineScope,
    private val json: Json,
) {
    private val downloadsRoot = File(appContext.filesDir, "media_downloads").apply { mkdirs() }
    val episodesDir = File(downloadsRoot, "episodes").apply { mkdirs() }
    private val cacheDir = File(downloadsRoot, "cache").apply { mkdirs() }
    val subsDir = File(downloadsRoot, "subs").apply { mkdirs() }
    private val manifestsDir = File(downloadsRoot, "manifests").apply { mkdirs() }

    @Volatile
    private var latestWifiRequirements = Requirements(Requirements.NETWORK)
    @Volatile
    private var legacyManagerInitialized = false

    // Lazy legacy Media3 SimpleCache & DownloadManager so cold startup stays free of blocking SQLite open.
    private val databaseProvider by lazy { StandaloneDatabaseProvider(appContext) }
    val downloadCache: SimpleCache by lazy { SimpleCache(cacheDir, NoOpCacheEvictor(), databaseProvider) }
    val downloadManager: DownloadManager by lazy {
        legacyManagerInitialized = true
        val upstreamDataSourceFactory: DataSource.Factory = DefaultDataSource.Factory(
            appContext,
            httpClient.wrapWithHeaderRegistry(httpClient.createOkHttpDataSourceFactory(), headerRegistry),
        )
        DownloadManager(
            appContext,
            databaseProvider,
            downloadCache,
            upstreamDataSourceFactory,
            Executors.newFixedThreadPool(2),
        ).apply {
            maxParallelDownloads = 2
            minRetryCount = 2
            requirements = latestWifiRequirements
        }
    }

    fun start() {
        hydratePersistedHeaders()
        observeWifiRequirementPreference()
    }

    fun createOfflineReadOnlyDataSourceFactory(upstreamFallback: DataSource.Factory? = null): DataSource.Factory =
        CacheDataSource.Factory()
            .setCache(downloadCache)
            .setUpstreamDataSourceFactory(upstreamFallback)
            .setCacheWriteDataSinkFactory(null)

    suspend fun resolveCompletedOfflinePlayback(
        canonicalIds: CanonicalIds,
        episodeNumber: Int,
        category: AudioCategory,
    ): ResolvedOfflinePlayback? {
        val candidateIds = buildList {
            if (canonicalIds.primary.isNotBlank()) add(canonicalIds.primary)
            canonicalIds.anilist?.let { add("anilist:$it") }
            canonicalIds.mal?.let { add("mal:$it") }
            canonicalIds.kitsu?.let { add("kitsu:$it") }
        }.distinct()

        var entity: DownloadEntity? = null
        for (id in candidateIds) {
            entity = downloadDao.getCompletedForEpisode(id, episodeNumber, category.name)
            if (entity != null) break
        }
        val found = entity ?: return null

        if (found.streamUrl.startsWith("file:", ignoreCase = true)) {
            val file = runCatching { File(URI(found.streamUrl)) }.getOrNull()
            val fileValid = file != null && file.isFile && file.length() > 0L
            val plan = OfflineDownloadHelper.resolveOfflinePlayback(found, fileValid, json) ?: return null
            val mimeType = if (found.streamUrl.endsWith(".m3u8", ignoreCase = true)) {
                MimeTypes.APPLICATION_M3U8
            } else {
                MimeTypes.VIDEO_MP4
            }
            val request = DownloadRequest.Builder(found.downloadId, found.streamUrl.toUri())
                .setMimeType(mimeType)
                .build()
            return ResolvedOfflinePlayback(plan = plan, downloadRequest = request)
        }

        val download = runCatching { downloadManager.downloadIndex.getDownload(found.downloadId) }.getOrNull()
        val isComplete = download != null && download.state == Download.STATE_COMPLETED
        val plan = OfflineDownloadHelper.resolveOfflinePlayback(found, isComplete, json) ?: return null
        val verifiedDownload = download ?: return null
        return ResolvedOfflinePlayback(plan = plan, downloadRequest = verifiedDownload.request)
    }

    fun prepareEffectiveSourceUri(downloadId: String, source: StreamSource): String {
        val inline = source.inlinePlaylist?.takeIf { it.isNotBlank() }
            ?: DataUriCodec.decodeText(source.url)?.takeIf { it.isNotBlank() }
            ?: return source.url
        val safeId = OfflineDownloadHelper.sanitizePathSegment(downloadId)
        val manifestFile = File(manifestsDir, "$safeId.m3u8")
        manifestFile.writeText(inline)
        return "file://${manifestFile.absolutePath}"
    }

    fun deleteLocalDownloadArtifacts(downloadId: String) {
        val safeId = OfflineDownloadHelper.sanitizePathSegment(downloadId)
        File(episodesDir, safeId).deleteRecursively()
        File(subsDir, safeId).deleteRecursively()
        File(manifestsDir, "$safeId.m3u8").delete()
    }

    fun clearAllLocalArtifacts() {
        episodesDir.deleteRecursively(); episodesDir.mkdirs()
        subsDir.deleteRecursively(); subsDir.mkdirs()
        manifestsDir.deleteRecursively(); manifestsDir.mkdirs()
    }

    fun sendLegacyStop(downloadId: String, stopReason: Int) {
        if (!legacyManagerInitialized) return
        runCatching {
            DownloadService.sendSetStopReason(appContext, AnimaDownloadService::class.java, downloadId, stopReason, false)
        }
    }

    fun sendLegacyRemove(downloadId: String) {
        if (!legacyManagerInitialized) return
        runCatching { DownloadService.sendRemoveDownload(appContext, AnimaDownloadService::class.java, downloadId, false) }
            .onFailure { Handler(Looper.getMainLooper()).post { runCatching { downloadManager.removeDownload(downloadId) } } }
    }

    fun sendLegacyRemoveAll() {
        if (!legacyManagerInitialized) return
        runCatching { DownloadService.sendRemoveAllDownloads(appContext, AnimaDownloadService::class.java, false) }
            .onFailure { Handler(Looper.getMainLooper()).post { runCatching { downloadManager.removeAllDownloads() } } }
    }

    private fun hydratePersistedHeaders() {
        applicationScope.launch(Dispatchers.IO) {
            val all = runCatching { downloadDao.getAllSync() }.getOrDefault(emptyList())
            all.forEach { entity ->
                val headers = OfflineDownloadHelper.parseHeadersJson(entity.headersJson, json)
                if (headers.isNotEmpty()) headerRegistry.register(entity.streamUrl, headers)
                if (DownloadStatus.fromWire(entity.status) == DownloadStatus.DOWNLOADING) {
                    downloadDao.updateTransferState(
                        downloadId = entity.downloadId,
                        status = DownloadStatus.PAUSED.wireValue,
                        progressFraction = entity.progressFraction,
                        bytesDownloaded = entity.bytesDownloaded,
                        contentLengthBytes = entity.contentLengthBytes,
                        errorMessage = "Tap to resume",
                        updatedAtEpochMs = System.currentTimeMillis(),
                    )
                }
            }
        }
    }

    private fun observeWifiRequirementPreference() {
        applicationScope.launch {
            preferencesStore.preferencesFlow
                .map { it.wifiOnlyDownloads }
                .distinctUntilChanged()
                .collectLatest { wifiOnly ->
                    val req = if (wifiOnly) Requirements(Requirements.NETWORK_UNMETERED) else Requirements(Requirements.NETWORK)
                    latestWifiRequirements = req
                    if (legacyManagerInitialized) {
                        Handler(Looper.getMainLooper()).post { downloadManager.requirements = req }
                    }
                }
        }
    }
}
