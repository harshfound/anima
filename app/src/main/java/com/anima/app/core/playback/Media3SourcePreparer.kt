package com.anima.app.core.playback

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.anima.app.core.download.AnimaDownloadStore
import com.anima.app.core.download.ResolvedOfflinePlayback
import com.anima.app.core.engine.LoopbackHlsServer
import com.anima.app.core.model.AudioCategory
import com.anima.app.core.model.StreamFormat
import com.anima.app.core.model.StreamSource
import com.anima.app.core.model.SubtitleStyleConfig
import com.anima.app.core.model.SubtitleTrack
import com.anima.app.core.subtitle.PlayerSubtitleController
import com.anima.app.core.subtitle.SubtitleEngine
import io.github.peerless2012.ass.media.AssHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Handles online/offline [MediaItem] preparation, loopback HLS playlist registration,
 * progressive subtitle attachment, and manual stream switching.
 */
@OptIn(UnstableApi::class)
internal class Media3SourcePreparer(
    private val exoPlayer: ExoPlayer,
    private val assHandler: AssHandler,
    private val loopbackHlsServer: LoopbackHlsServer,
    private val downloadStore: AnimaDownloadStore?,
    private val dataSourceRouter: PlayerDataSourceRouter,
    private val subtitleController: PlayerSubtitleController,
    private val trackController: PlayerTrackController,
    private val failoverCoordinator: PlayerFailoverCoordinator,
    private val snapshot: MutableStateFlow<Media3PlaybackSnapshot>,
    private val events: MutableSharedFlow<PlayerManagerEvent>,
    private val managerScope: CoroutineScope,
    private val isReleased: () -> Boolean,
    private val getCurrentPositionMs: () -> Long,
    private val isMeteredConnection: () -> Boolean = { false },
) {
    private var currentTitle: String = ""
    private var activeLoopbackStreamId: String? = null

    fun loadSources(
        sources: List<StreamSource>,
        subtitles: List<SubtitleTrack>,
        title: String,
        startPositionMs: Long,
        isDubMode: Boolean,
        preferLibass: Boolean,
        preferredSubLang: String,
        subtitlesDisabledByUser: Boolean,
        subtitleStyle: SubtitleStyleConfig,
    ) {
        if (isReleased()) return
        resetSessionForNewMedia(
            subtitles = subtitles,
            title = title,
            startPositionMs = startPositionMs,
            isDubMode = isDubMode,
            preferLibass = preferLibass,
            preferredSubLang = preferredSubLang,
            subtitlesDisabledByUser = subtitlesDisabledByUser,
            subtitleStyle = subtitleStyle,
        )
        failoverCoordinator.rankedCandidates = sources

        val first = StreamSelector.selectNextFailoverSource(sources, failoverCoordinator.failedKeys)
        if (first == null) {
            if (sources.any { StreamSelector.isExpired(it) }) {
                managerScope.launch { events.emit(PlayerManagerEvent.StreamsExpired) }
            } else {
                val msg = "No playable streams available."
                snapshot.update { it.copy(isPlaying = false, isBuffering = false, errorMessage = msg) }
                managerScope.launch { events.emit(PlayerManagerEvent.AllSourcesFailed(msg)) }
            }
            return
        }
        prepareSource(source = first, startPositionMs = failoverCoordinator.lastKnownValidPositionMs)
    }

    fun loadOfflineDownload(
        resolved: ResolvedOfflinePlayback,
        title: String,
        startPositionMs: Long,
        isDubMode: Boolean,
        preferLibass: Boolean,
        preferredSubLang: String,
        subtitlesDisabledByUser: Boolean,
        subtitleStyle: SubtitleStyleConfig,
    ): StreamSource {
        clearActiveLoopbackPlaylist()
        failoverCoordinator.firstFrameRendered = false
        resetSessionForNewMedia(
            subtitles = resolved.plan.localSubtitles,
            title = title,
            startPositionMs = startPositionMs,
            isDubMode = isDubMode,
            preferLibass = preferLibass,
            preferredSubLang = preferredSubLang,
            subtitlesDisabledByUser = subtitlesDisabledByUser,
            subtitleStyle = subtitleStyle,
        )

        val entity = resolved.plan.download
        val syntheticSource = StreamSource(
            addonId = entity.addonId ?: "offline",
            server = entity.serverName ?: "Offline Download",
            streamId = entity.downloadId,
            url = entity.streamUrl,
            category = if (entity.category.equals("DUB", ignoreCase = true)) AudioCategory.DUB else AudioCategory.SUB,
            format = runCatching { StreamFormat.valueOf(entity.streamFormat) }.getOrDefault(StreamFormat.HLS),
            headers = emptyMap(),
        )
        failoverCoordinator.rankedCandidates = listOf(syntheticSource)
        dataSourceRouter.activeStreamFactory = if (entity.streamUrl.startsWith("file:", ignoreCase = true)) {
            dataSourceRouter.localFileFactory
        } else {
            downloadStore?.createOfflineReadOnlyDataSourceFactory(dataSourceRouter.localFileFactory)
                ?: dataSourceRouter.localFileFactory
        }

        if (downloadStore != null) {
            managerScope.launch {
                downloadStore.loadOfflineFonts(entity.downloadId) { fileName, bytes -> assHandler.addFont(fileName, bytes) }
            }
        }

        val (subtitleConfigs, disableText) = subtitleController.buildSubtitleConfigurations(syntheticSource, resolved.plan.localSubtitles)
        val mediaItem = resolved.downloadRequest.toMediaItem().buildUpon()
            .setMediaMetadata(MediaMetadata.Builder().setTitle(currentTitle).build())
            .setSubtitleConfigurations(subtitleConfigs)
            .build()
        prepareConfiguredMediaItem(syntheticSource, mediaItem, disableText, failoverCoordinator.lastKnownValidPositionMs, applyMeteredCap = false)
        return syntheticSource
    }

    fun appendSubtitles(additionalSubtitles: List<SubtitleTrack>) {
        if (isReleased() || additionalSubtitles.isEmpty()) return
        val activeStream = snapshot.value.activeStream
        val merged = SubtitleEngine.rankAndDeduplicate(
            tracks = subtitleController.externalSubtitles + additionalSubtitles,
            preferredLanguage = subtitleController.activePreferredSubLang,
            activeStreamId = activeStream?.streamId?.takeIf { it.isNotBlank() },
            isDubMode = subtitleController.activeIsDubMode,
            preferLibass = subtitleController.effectiveLibassEnabled(),
            activeAddonId = activeStream?.addonId,
        )
        subtitleController.externalSubtitles = merged
        subtitleController.rankedExternalSubtitles = merged
        dataSourceRouter.prefetchSubtitleFonts(managerScope, merged.take(4)) { n, b -> assHandler.addFont(n, b) }

        if (exoPlayer.playbackState != Player.STATE_IDLE) {
            trackController.rebuildTrackOptions(exoPlayer, exoPlayer.currentTracks, failoverCoordinator.rankedCandidates)
        }
        if (activeStream != null &&
            subtitleController.currentPreparedSubConfigsCount == 0 &&
            !subtitleController.userExplicitlyDisabledSubtitles &&
            !SubtitleEngine.shouldAutoDisableSoftSubtitles(activeStream, subtitleController.activePreferredSubLang) &&
            merged.any { SubtitleEngine.languagesMatch(it.language, subtitleController.activePreferredSubLang) }
        ) {
            subtitleController.hasSelectedInitialSubtitle = false
            prepareSource(source = activeStream, startPositionMs = getCurrentPositionMs())
        }
    }

    fun switchToSource(source: StreamSource, isDubMode: Boolean, preservePosition: Boolean) {
        if (isReleased()) return
        subtitleController.activeIsDubMode = isDubMode
        subtitleController.selectedExternalSubtitleOverride = null
        val resumeMs = if (preservePosition) getCurrentPositionMs() else 0L
        failoverCoordinator.beginManualSwitch()
        failoverCoordinator.failedKeys.remove(StreamSelector.streamIdentityKey(source))
        failoverCoordinator.sameServerRefreshAttemptedKeys.remove(StreamSelector.streamIdentityKey(source))
        subtitleController.hasSelectedInitialSubtitle = false
        prepareSource(source = source, startPositionMs = resumeMs)
    }

    fun prepareSource(source: StreamSource, startPositionMs: Long) {
        clearActiveLoopbackPlaylist()
        subtitleController.cancelVerification()
        failoverCoordinator.firstFrameRendered = false

        val inlinePayload = source.inlinePlaylist?.takeIf { it.isNotBlank() }
        val effectiveUri = if (inlinePayload != null) {
            val key = source.streamId.ifBlank { "${source.addonId}_${source.server}".replace(' ', '_') }
            activeLoopbackStreamId = key
            loopbackHlsServer.registerPlaylist(key, inlinePayload)
        } else {
            source.url
        }

        dataSourceRouter.activeStreamFactory = dataSourceRouter.buildStrictNetworkDataSourceFactory(source.headers, source.url)
        val (subtitleConfigs, disableText) = subtitleController.buildSubtitleConfigurations(source, subtitleController.externalSubtitles)
        val mimeType = when {
            inlinePayload != null -> MimeTypes.APPLICATION_M3U8
            source.format == StreamFormat.HLS -> MimeTypes.APPLICATION_M3U8
            source.format == StreamFormat.DASH -> MimeTypes.APPLICATION_MPD
            else -> MimeTypes.VIDEO_MP4
        }

        val mediaItem = MediaItem.Builder()
            .setUri(effectiveUri)
            .setMimeType(mimeType)
            .setMediaMetadata(MediaMetadata.Builder().setTitle(currentTitle).build())
            .setSubtitleConfigurations(subtitleConfigs)
            .build()
        prepareConfiguredMediaItem(source, mediaItem, disableText, startPositionMs)
    }

    fun clearActiveLoopbackPlaylist() {
        activeLoopbackStreamId?.let { oldId ->
            loopbackHlsServer.clear(oldId)
            activeLoopbackStreamId = null
        }
    }

    private fun resetSessionForNewMedia(
        subtitles: List<SubtitleTrack>,
        title: String,
        startPositionMs: Long,
        isDubMode: Boolean,
        preferLibass: Boolean,
        preferredSubLang: String,
        subtitlesDisabledByUser: Boolean,
        subtitleStyle: SubtitleStyleConfig,
    ) {
        subtitleController.resetStateForNewMedia(subtitles, preferLibass, preferredSubLang, isDubMode, subtitlesDisabledByUser, subtitleStyle)
        failoverCoordinator.failedKeys.clear()
        failoverCoordinator.sameServerRefreshAttemptedKeys.clear()
        failoverCoordinator.beginNewMediaSession()
        currentTitle = title
        failoverCoordinator.lastKnownValidPositionMs = startPositionMs.coerceAtLeast(0L)
    }

    private fun prepareConfiguredMediaItem(
        source: StreamSource,
        mediaItem: MediaItem,
        disableText: Boolean,
        startPositionMs: Long,
        applyMeteredCap: Boolean = true,
    ) {
        if (disableText) subtitleController.hasSelectedInitialSubtitle = true
        failoverCoordinator.resetStallTracker()
        snapshot.update {
            it.copy(
                activeStream = source,
                isBuffering = true,
                errorMessage = null,
                activeCues = emptyList(),
                activeSubtitleId = if (disableText) PlayerTrackDefaults.SUBTITLE_OFF_ID else it.activeSubtitleId,
                isLibassActive = if (disableText) false else it.isLibassActive,
            )
        }

        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
            .buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
            .clearOverridesOfType(C.TRACK_TYPE_VIDEO)
            .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
            .setPreferredAudioLanguage(if (subtitleController.activeIsDubMode) "en" else "ja")
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, disableText)
            .apply {
                // Balanced quality on metered data: never ABR to 4K on mobile
                // data. An explicit manual quality pick clears this cap.
                if (applyMeteredCap && isMeteredConnection()) {
                    setMaxVideoSize(METERED_MAX_WIDTH, METERED_MAX_HEIGHT)
                    setMaxVideoBitrate(METERED_MAX_BITRATE_BPS)
                } else {
                    setMaxVideoSize(Int.MAX_VALUE, Int.MAX_VALUE)
                    setMaxVideoBitrate(Int.MAX_VALUE)
                }
            }
            .build()

        exoPlayer.setMediaItem(mediaItem, startPositionMs.coerceAtLeast(0L))
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
    }
}

private const val METERED_MAX_WIDTH = 1280
private const val METERED_MAX_HEIGHT = 720
private const val METERED_MAX_BITRATE_BPS = 2_500_000
