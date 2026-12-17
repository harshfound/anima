package com.anima.app.core.download

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.offline.DownloadManager
import androidx.media3.exoplayer.offline.DownloadRequest
import com.anima.app.core.data.DownloadDao
import com.anima.app.core.data.DownloadEntity
import com.anima.app.core.datastore.PlaybackBandwidthStore
import com.anima.app.core.datastore.UserPreferencesStore
import com.anima.app.core.engine.AddonRepository
import com.anima.app.core.model.AnimeMeta
import com.anima.app.core.model.AudioCategory
import com.anima.app.core.model.CanonicalIds
import com.anima.app.core.model.DownloadStatus
import com.anima.app.core.model.StreamSource
import com.anima.app.core.model.SubtitleTrack
import com.anima.app.core.network.AnimaHttpClient
import com.anima.app.core.network.StreamHeaderRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

@OptIn(UnstableApi::class)
data class ResolvedOfflinePlayback(
    val plan: OfflinePlaybackPlan,
    val downloadRequest: DownloadRequest,
)

/**
 * Offline episode download repository delegating enqueue/probe to [DownloadEnqueueCoordinator],
 * parallel transfers to [ParallelDownloadCoordinator], and storage/cache to [DownloadStorePersistence].
 */
@OptIn(UnstableApi::class)
class AnimaDownloadStore(
    context: Context,
    httpClient: AnimaHttpClient,
    headerRegistry: StreamHeaderRegistry,
    private val downloadDao: DownloadDao,
    addonRepository: AddonRepository,
    private val preferencesStore: UserPreferencesStore,
    private val applicationScope: CoroutineScope,
    json: Json = UserPreferencesStore.DefaultJson,
) {
    private val appContext = context.applicationContext
    private val bandwidthStore = PlaybackBandwidthStore(appContext)
    private val notificationHelper = DownloadNotificationHelper(appContext)
    private val persistence = DownloadStorePersistence(
        appContext = appContext,
        httpClient = httpClient,
        headerRegistry = headerRegistry,
        downloadDao = downloadDao,
        preferencesStore = preferencesStore,
        applicationScope = applicationScope,
        json = json,
    )
    private val offlineSubtitleFetcher = OfflineSubtitleFetcher(appContext, httpClient, persistence.subsDir)
    private val coordinator = ParallelDownloadCoordinator(
        httpClient = httpClient,
        downloadDao = downloadDao,
        preferencesStore = preferencesStore,
        bandwidthStore = bandwidthStore,
        notificationHelper = notificationHelper,
        episodesDir = persistence.episodesDir,
        applicationScope = applicationScope,
        json = json,
    )
    private val enqueueCoordinator = DownloadEnqueueCoordinator(
        headerRegistry = headerRegistry,
        downloadDao = downloadDao,
        addonRepository = addonRepository,
        preferencesStore = preferencesStore,
        persistence = persistence,
        offlineSubtitleFetcher = offlineSubtitleFetcher,
        coordinator = coordinator,
        applicationScope = applicationScope,
        json = json,
    )

    val downloadCache: SimpleCache get() = persistence.downloadCache
    val downloadManager: DownloadManager get() = persistence.downloadManager

    init {
        notificationHelper.createChannel()
        persistence.start()
    }

    fun observeAll(): Flow<List<DownloadEntity>> = downloadDao.observeAll()

    fun observeForAnime(animePrimaryId: String): Flow<List<DownloadEntity>> =
        downloadDao.observeByAnime(animePrimaryId)

    fun observeTotalBytes(): Flow<Long> = downloadDao.observeTotalBytes()

    fun createOfflineReadOnlyDataSourceFactory(upstreamFallback: DataSource.Factory? = null): DataSource.Factory =
        persistence.createOfflineReadOnlyDataSourceFactory(upstreamFallback)

    suspend fun getCompletedOfflinePlayback(
        canonicalIds: CanonicalIds,
        episodeNumber: Int,
        category: AudioCategory,
    ): ResolvedOfflinePlayback? = withContext(Dispatchers.IO) {
        persistence.resolveCompletedOfflinePlayback(canonicalIds, episodeNumber, category)
    }

    suspend fun loadOfflineFonts(downloadId: String, onFont: (String, ByteArray) -> Unit) = withContext(Dispatchers.IO) {
        offlineSubtitleFetcher.loadOfflineFonts(downloadId, onFont)
    }

    suspend fun enqueueEpisodeFromAddons(
        detail: AnimeMeta,
        canonicalIds: CanonicalIds,
        episodeNumber: Int,
        episodeId: String?,
        episodeTitle: String?,
        thumbnailUrl: String?,
        category: AudioCategory,
        preferredQuality: String,
    ): Result<String> = enqueueCoordinator.enqueueEpisodeFromAddons(
        detail, canonicalIds, episodeNumber, episodeId, episodeTitle, thumbnailUrl, category, preferredQuality,
    )

    suspend fun enqueueEpisodeWithSource(
        animePrimaryId: String,
        canonicalIds: CanonicalIds,
        animeTitle: String,
        posterUrl: String?,
        episodeNumber: Int,
        episodeId: String?,
        episodeTitle: String?,
        thumbnailUrl: String?,
        category: AudioCategory,
        source: StreamSource,
        externalSubtitles: List<SubtitleTrack>,
        preferredQuality: String,
        episodeDurationSeconds: Int? = null,
    ): Result<String> = enqueueCoordinator.enqueueEpisodeWithSource(
        animePrimaryId, canonicalIds, animeTitle, posterUrl, episodeNumber, episodeId, episodeTitle,
        thumbnailUrl, category, source, externalSubtitles, preferredQuality, episodeDurationSeconds,
    )

    fun enqueueBatchEpisodes(
        detail: AnimeMeta,
        canonicalIds: CanonicalIds,
        episodes: List<Pair<Int, Pair<String?, String?>>>,
        thumbnailsByEp: Map<Int, String?>,
        category: AudioCategory,
        preferredQuality: String,
    ) = enqueueCoordinator.enqueueBatchEpisodes(detail, canonicalIds, episodes, thumbnailsByEp, category, preferredQuality)

    suspend fun probeStreamSizeBytes(
        source: StreamSource,
        durationSeconds: Int? = null,
    ): Long? = enqueueCoordinator.probeStreamSizeBytes(source, durationSeconds)

    fun pauseDownload(downloadId: String) {
        coordinator.cancelJob(downloadId)
        applicationScope.launch(Dispatchers.IO) {
            persistence.sendLegacyStop(downloadId, STOP_REASON_USER_PAUSED)
            val current = downloadDao.getById(downloadId) ?: return@launch
            downloadDao.updateTransferState(
                downloadId = downloadId,
                status = DownloadStatus.PAUSED.wireValue,
                progressFraction = current.progressFraction,
                bytesDownloaded = current.bytesDownloaded,
                contentLengthBytes = current.contentLengthBytes,
                errorMessage = null,
                updatedAtEpochMs = System.currentTimeMillis(),
            )
            coordinator.refreshActiveNotifications()
        }
    }

    fun resumeDownload(downloadId: String) {
        applicationScope.launch(Dispatchers.IO) {
            val existing = downloadDao.getById(downloadId) ?: return@launch
            if (existing.streamUrl.startsWith("file:", ignoreCase = true) && !existing.streamUrl.contains("/manifests/")) {
                downloadDao.updateTransferState(
                    downloadId = downloadId,
                    status = DownloadStatus.COMPLETED.wireValue,
                    progressFraction = 1f,
                    bytesDownloaded = existing.bytesDownloaded,
                    contentLengthBytes = existing.contentLengthBytes,
                    errorMessage = null,
                    updatedAtEpochMs = System.currentTimeMillis(),
                )
                return@launch
            }
            downloadDao.updateTransferState(
                downloadId = downloadId,
                status = DownloadStatus.QUEUED.wireValue,
                progressFraction = existing.progressFraction,
                bytesDownloaded = existing.bytesDownloaded,
                contentLengthBytes = existing.contentLengthBytes,
                errorMessage = null,
                updatedAtEpochMs = System.currentTimeMillis(),
            )
            coordinator.launchDownloadJob(
                entity = existing,
                inlinePlaylist = null,
                preferredQuality = preferencesStore.current().preferredQuality,
                episodeDurationSeconds = null,
            )
        }
    }

    fun retryDownload(downloadId: String) = resumeDownload(downloadId)

    fun pauseAllDownloads() {
        applicationScope.launch(Dispatchers.IO) {
            val active = downloadDao.getAllSync().filter {
                val st = DownloadStatus.fromWire(it.status)
                st == DownloadStatus.DOWNLOADING || st == DownloadStatus.QUEUED
            }
            active.forEach { entity ->
                coordinator.cancelJob(entity.downloadId)
                persistence.sendLegacyStop(entity.downloadId, STOP_REASON_USER_PAUSED)
                downloadDao.updateTransferState(
                    downloadId = entity.downloadId,
                    status = DownloadStatus.PAUSED.wireValue,
                    progressFraction = entity.progressFraction,
                    bytesDownloaded = entity.bytesDownloaded,
                    contentLengthBytes = entity.contentLengthBytes,
                    errorMessage = null,
                    updatedAtEpochMs = System.currentTimeMillis(),
                )
            }
            coordinator.refreshActiveNotifications()
        }
    }

    fun resumeAllDownloads() {
        applicationScope.launch(Dispatchers.IO) {
            val pausedOrFailed = downloadDao.getAllSync().filter {
                val st = DownloadStatus.fromWire(it.status)
                st == DownloadStatus.PAUSED || st == DownloadStatus.FAILED
            }
            pausedOrFailed.forEach { entity ->
                resumeDownload(entity.downloadId)
            }
        }
    }

    fun cancelAndDeleteDownload(downloadId: String) {
        coordinator.cancelJob(downloadId)
        applicationScope.launch(Dispatchers.IO) {
            persistence.sendLegacyRemove(downloadId)
            persistence.deleteLocalDownloadArtifacts(downloadId)
            downloadDao.deleteById(downloadId)
            coordinator.refreshActiveNotifications()
        }
    }

    fun deleteAnimeDownloads(animePrimaryId: String) {
        applicationScope.launch(Dispatchers.IO) {
            val matching = downloadDao.getAllSync().filter { it.animePrimaryId == animePrimaryId }
            matching.forEach { entity ->
                coordinator.cancelJob(entity.downloadId)
                persistence.sendLegacyRemove(entity.downloadId)
                persistence.deleteLocalDownloadArtifacts(entity.downloadId)
            }
            downloadDao.deleteByAnime(animePrimaryId)
            coordinator.refreshActiveNotifications()
        }
    }

    suspend fun clearAllDownloads() = withContext(Dispatchers.IO) {
        coordinator.cancelAllJobs()
        persistence.sendLegacyRemoveAll()
        persistence.clearAllLocalArtifacts()
        downloadDao.clearAll()
        notificationHelper.cancelAllNotifications()
    }

    companion object {
        const val STOP_REASON_USER_PAUSED = 1
    }
}
