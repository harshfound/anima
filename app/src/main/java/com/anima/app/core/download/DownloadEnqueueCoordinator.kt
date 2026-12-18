package com.anima.app.core.download

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import co.touchlab.kermit.Logger
import com.anima.app.core.common.suspendRunCatching
import com.anima.app.core.data.DownloadDao
import com.anima.app.core.data.DownloadEntity
import com.anima.app.core.datastore.UserPreferencesStore
import com.anima.app.core.model.AudioCategory
import com.anima.app.core.model.CanonicalIds
import com.anima.app.core.model.DownloadStatus
import com.anima.app.core.model.StreamFormat
import com.anima.app.core.model.StreamSource
import com.anima.app.core.model.SubtitleTrack
import com.anima.app.core.network.StreamHeaderRegistry
import com.anima.app.core.playback.DataUriCodec
import com.anima.app.core.playback.StreamFormatting
import com.anima.app.core.subtitle.SubtitleEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Estimates stream byte sizes, persists initial Room download rows,
 * and dispatches single episode download jobs to [ParallelDownloadCoordinator].
 */
@OptIn(UnstableApi::class)
internal class DownloadEnqueueCoordinator(
    private val headerRegistry: StreamHeaderRegistry,
    private val downloadDao: DownloadDao,
    private val preferencesStore: UserPreferencesStore,
    private val persistence: DownloadStorePersistence,
    private val offlineSubtitleFetcher: OfflineSubtitleFetcher,
    private val coordinator: ParallelDownloadCoordinator,
    private val applicationScope: CoroutineScope,
    private val json: Json,
) {
    private val log = Logger.withTag("DownloadEnqueue")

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
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val downloadId = OfflineDownloadHelper.buildDownloadId(animePrimaryId, episodeNumber, category.name)
            if (source.headers.isNotEmpty()) headerRegistry.register(source.url, source.headers)

            val effectiveUriString = persistence.prepareEffectiveSourceUri(downloadId, source)
            val safeId = OfflineDownloadHelper.sanitizePathSegment(downloadId)
            val nowMs = System.currentTimeMillis()
            val estimatedBytes = suspendRunCatching {
                withTimeoutOrNull(4_500L) { probeStreamSizeBytes(source, episodeDurationSeconds) }
            }.getOrNull() ?: 0L

            val entity = DownloadEntity(
                downloadId = downloadId,
                animePrimaryId = animePrimaryId,
                anilistId = canonicalIds.anilist,
                malId = canonicalIds.mal,
                animeTitle = animeTitle,
                posterUrl = posterUrl,
                episodeNumber = episodeNumber,
                episodeId = episodeId,
                episodeTitle = episodeTitle,
                thumbnailUrl = thumbnailUrl,
                category = category.name,
                serverName = StreamFormatting.formatStreamTitle(source),
                addonId = source.addonId,
                streamUrl = effectiveUriString,
                streamFormat = source.format.name,
                headersJson = json.encodeToString(source.headers),
                subtitlesJson = "[]",
                status = DownloadStatus.QUEUED.wireValue,
                progressFraction = 0f,
                bytesDownloaded = 0L,
                contentLengthBytes = estimatedBytes,
                errorMessage = null,
                createdAtEpochMs = nowMs,
                updatedAtEpochMs = nowMs,
            )
            downloadDao.upsert(entity)

            val rankedSubs = SubtitleEngine.rankAndDeduplicate(
                tracks = externalSubtitles,
                preferredLanguage = preferencesStore.current().preferredSubtitleLang,
                activeStreamId = source.streamId.takeIf { it.isNotBlank() },
                isDubMode = category == AudioCategory.DUB,
                preferLibass = true,
                activeAddonId = source.addonId,
            ).take(6)

            val subtitleAssetsJob = if (rankedSubs.isNotEmpty()) {
                applicationScope.async(Dispatchers.IO) {
                    offlineSubtitleFetcher.downloadSubtitlesAndFonts(safeId, rankedSubs, source.headers)
                }
            } else {
                null
            }

            coordinator.launchDownloadJob(
                entity = entity,
                inlinePlaylist = source.inlinePlaylist,
                preferredQuality = preferredQuality,
                episodeDurationSeconds = episodeDurationSeconds,
                subtitleAssetsJob = subtitleAssetsJob,
            )

            Result.success(downloadId)
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            log.w(t) { "Failed to enqueue download ep=$episodeNumber" }
            Result.failure(t)
        }
    }

    suspend fun probeStreamSizeBytes(
        source: StreamSource,
        durationSeconds: Int? = null,
    ): Long? = withContext(Dispatchers.IO) {
        suspendRunCatching {
            val resolvedInline = source.inlinePlaylist?.takeIf { it.isNotBlank() }
                ?: DataUriCodec.decodeText(source.url)?.takeIf { it.isNotBlank() }
            val isHls = source.format == StreamFormat.HLS ||
                source.url.contains(".m3u8", ignoreCase = true) ||
                !resolvedInline.isNullOrBlank() ||
                DataUriCodec.isDataUri(source.url)

            if (!isHls && source.format == StreamFormat.MP4) {
                val mp4Probe = coordinator.parallelMp4Downloader.probeMp4(source.url, source.headers)
                if (mp4Probe != null && mp4Probe.totalBytes >= 5L * 1024L * 1024L) return@suspendRunCatching mp4Probe.totalBytes
            } else if (isHls) {
                val prefs = suspendRunCatching { preferencesStore.current() }.getOrNull()
                val hlsEstimate = coordinator.hlsParallelDownloader.probeHlsEstimatedBytes(
                    url = source.url,
                    inlinePlaylist = resolvedInline,
                    headers = source.headers,
                    preferredQuality = prefs?.preferredQuality,
                    preferEnglishAudio = source.category == AudioCategory.DUB,
                )
                if (hlsEstimate != null && hlsEstimate > 0L) return@suspendRunCatching hlsEstimate
            }
            val bitrate = source.bitrate?.takeIf { it > 0 }
            val dur = durationSeconds?.takeIf { it > 0 }
            if (bitrate != null && dur != null) (bitrate.toLong() * dur.toLong()) / 8L else null
        }.getOrNull()
    }
}
