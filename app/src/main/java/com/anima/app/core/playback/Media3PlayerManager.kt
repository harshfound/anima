package com.anima.app.core.playback

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.upstream.DefaultBandwidthMeter
import com.anima.app.core.datastore.PlaybackBandwidthStore
import com.anima.app.core.download.AnimaDownloadStore
import com.anima.app.core.download.ResolvedOfflinePlayback
import com.anima.app.core.engine.LoopbackHlsServer
import com.anima.app.core.model.StreamSource
import com.anima.app.core.model.SubtitleStyleConfig
import com.anima.app.core.model.SubtitleTrack
import com.anima.app.core.network.AnimaCronetProvider
import com.anima.app.core.network.AnimaHttpClient
import com.anima.app.core.subtitle.PlayerSubtitleController
import io.github.peerless2012.ass.media.AssHandler
import io.github.peerless2012.ass.media.AssHandlerConfig
import io.github.peerless2012.ass.media.type.AssRenderType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Facade coordinating [ExoPlayer], [AssHandler], [Media3SourcePreparer], [Media3PlayerCallbacks],
 * [PlayerSubtitleController], [PlayerFailoverCoordinator], and [PlayerTrackController].
 */
@OptIn(UnstableApi::class)
class Media3PlayerManager(
    context: Context,
    httpClient: AnimaHttpClient,
    loopbackHlsServer: LoopbackHlsServer,
    cronetProvider: AnimaCronetProvider? = null,
    downloadStore: AnimaDownloadStore? = null,
) {
    private val managerScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _snapshot = MutableStateFlow(Media3PlaybackSnapshot())
    val snapshot: StateFlow<Media3PlaybackSnapshot> = _snapshot.asStateFlow()

    private val _progress = MutableStateFlow(PlaybackProgressState())
    val progress: StateFlow<PlaybackProgressState> = _progress.asStateFlow()

    private val _events = MutableSharedFlow<PlayerManagerEvent>(extraBufferCapacity = 16)
    val events: SharedFlow<PlayerManagerEvent> = _events.asSharedFlow()

    @Volatile
    private var released: Boolean = false

    val assHandler: AssHandler = AssHandler(
        renderType = AssRenderType.EFFECTS_OPEN_GL,
        config = AssHandlerConfig(maxRenderPixels = MAX_ASS_RENDER_PIXELS),
    )

    private val bandwidthStore = PlaybackBandwidthStore(context)
    private val bandwidthMeter: DefaultBandwidthMeter = DefaultBandwidthMeter.Builder(context)
        .setInitialBitrateEstimate(bandwidthStore.readInitialBitrateEstimate())
        .build()
    private val dataSourceRouter = PlayerDataSourceRouter(context, httpClient, cronetProvider)

    private val subtitleController: PlayerSubtitleController = PlayerSubtitleController(
        dataSourceRouter = dataSourceRouter,
        assHandler = assHandler,
        snapshot = _snapshot,
        managerScope = managerScope,
        isReleased = { released },
        getCurrentPositionMs = ::currentPlaybackPositionMs,
        onRequestPrepareSource = { src, pos -> sourcePreparer.prepareSource(src, pos) },
    )

    private val trackController = PlayerTrackController(
        assHandler = assHandler,
        subtitleController = subtitleController,
        snapshot = _snapshot,
        isReleased = { released },
    )

    private val failoverCoordinator: PlayerFailoverCoordinator = PlayerFailoverCoordinator(
        context = context,
        bandwidthStore = bandwidthStore,
        snapshot = _snapshot,
        events = _events,
        managerScope = managerScope,
        isReleased = { released },
        onNetworkRecovered = {
            exoPlayer.prepare()
            exoPlayer.playWhenReady = true
        },
        onFallbackComposeCues = { stream, resumePos ->
            subtitleController.forceDisableGlAssFallback = true
            runCatching { exoPlayer.setVideoEffects(emptyList()) }
            _snapshot.update { it.copy(isLibassActive = false) }
            sourcePreparer.prepareSource(source = stream, startPositionMs = resumePos)
        },
        onSwitchToNextSource = { next, resumePos ->
            subtitleController.hasSelectedInitialSubtitle = false
            subtitleController.selectedExternalSubtitleOverride = null
            sourcePreparer.prepareSource(source = next, startPositionMs = resumePos)
        },
    )

    val exoPlayer: ExoPlayer = Media3ExoPlayerFactory.create(
        context = context,
        dataSourceRouter = dataSourceRouter,
        bandwidthStore = bandwidthStore,
        bandwidthMeter = bandwidthMeter,
        assHandler = assHandler,
        subtitleController = subtitleController,
        failoverCoordinator = failoverCoordinator,
    )

    private val sourcePreparer: Media3SourcePreparer = Media3SourcePreparer(
        exoPlayer = exoPlayer,
        assHandler = assHandler,
        loopbackHlsServer = loopbackHlsServer,
        downloadStore = downloadStore,
        dataSourceRouter = dataSourceRouter,
        subtitleController = subtitleController,
        trackController = trackController,
        failoverCoordinator = failoverCoordinator,
        snapshot = _snapshot,
        events = _events,
        managerScope = managerScope,
        isReleased = { released },
        getCurrentPositionMs = ::currentPlaybackPositionMs,
        isMeteredConnection = { !bandwidthStore.isCurrentlyUnmeteredWifi() },
    )

    private val playerCallbacks = Media3PlayerCallbacks(
        snapshot = _snapshot,
        progress = _progress,
        events = _events,
        bandwidthStore = bandwidthStore,
        bandwidthMeter = bandwidthMeter,
        failoverCoordinator = failoverCoordinator,
        trackController = trackController,
        subtitleController = subtitleController,
        managerScope = managerScope,
        isReleased = { released },
    )

    init {
        dataSourceRouter.preloadBundledFallbackFonts(managerScope, isReleased = { released }) { name, bytes ->
            assHandler.addFont(name, bytes)
        }
        trackController.attachLoudnessEnhancer(exoPlayer.audioSessionId)
        failoverCoordinator.registerNetworkCallbackSafe()
        playerCallbacks.attach(exoPlayer)
    }

    fun updateAddonMetadata(namesById: Map<String, String>) {
        if (namesById.isNotEmpty()) trackController.addonNamesById = namesById
    }

    fun updatePreferences(
        preferLibass: Boolean,
        preferredSubLang: String,
        subtitleStyle: SubtitleStyleConfig = subtitleController.activeSubtitleStyle,
    ) = subtitleController.updatePreferences(preferLibass, preferredSubLang, subtitleStyle)

    fun updateSubtitleStyle(style: SubtitleStyleConfig, reloadAssIfActive: Boolean = true) =
        subtitleController.updateSubtitleStyle(style, reloadAssIfActive)

    fun attachLocalSubtitle(uriString: String, displayName: String?) =
        subtitleController.attachLocalSubtitle(uriString, displayName)

    fun setSubtitleScale(scale: Float) = subtitleController.setSubtitleScale(scale)
    fun setSubtitleDelayMs(delayMs: Long) = subtitleController.setSubtitleDelayMs(delayMs)

    fun loadSources(
        sources: List<StreamSource>,
        subtitles: List<SubtitleTrack>,
        title: String,
        startPositionMs: Long = 0L,
        isDubMode: Boolean = false,
        preferLibass: Boolean = true,
        preferredSubLang: String = "en",
        subtitlesDisabledByUser: Boolean = false,
        subtitleStyle: SubtitleStyleConfig = subtitleController.activeSubtitleStyle,
    ) = sourcePreparer.loadSources(
        sources, subtitles, title, startPositionMs, isDubMode,
        preferLibass, preferredSubLang, subtitlesDisabledByUser, subtitleStyle,
    )

    fun loadOfflineDownload(
        resolved: ResolvedOfflinePlayback,
        title: String,
        startPositionMs: Long = 0L,
        isDubMode: Boolean = false,
        preferLibass: Boolean = true,
        preferredSubLang: String = "en",
        subtitlesDisabledByUser: Boolean = false,
        subtitleStyle: SubtitleStyleConfig = subtitleController.activeSubtitleStyle,
    ): StreamSource = sourcePreparer.loadOfflineDownload(
        resolved, title, startPositionMs, isDubMode,
        preferLibass, preferredSubLang, subtitlesDisabledByUser, subtitleStyle,
    )

    fun updateRankedCandidates(rankedSources: List<StreamSource>) {
        if (!released && rankedSources.isNotEmpty()) failoverCoordinator.rankedCandidates = rankedSources
    }

    fun appendSubtitles(additionalSubtitles: List<SubtitleTrack>) =
        sourcePreparer.appendSubtitles(additionalSubtitles)

    fun switchToSource(
        source: StreamSource,
        isDubMode: Boolean = subtitleController.activeIsDubMode,
        preservePosition: Boolean = true,
    ) = sourcePreparer.switchToSource(source, isDubMode, preservePosition)

    fun setExplicitSubtitlesOff(disabled: Boolean) {
        subtitleController.userExplicitlyDisabledSubtitles = disabled
    }

    fun play() { if (!released) exoPlayer.play() }
    fun pause() { if (!released) exoPlayer.pause() }
    fun togglePlayPause() { if (!released) if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play() }

    fun seekTo(positionMs: Long) {
        if (released) return
        val clamped = positionMs.coerceAtLeast(0L).let { target ->
            val dur = exoPlayer.duration
            if (dur != C.TIME_UNSET && dur > 0L) target.coerceAtMost(dur) else target
        }
        failoverCoordinator.lastKnownValidPositionMs = clamped
        exoPlayer.seekTo(clamped)
        _progress.update { it.copy(positionMs = clamped) }
    }

    fun seekBy(deltaMs: Long) = seekTo(currentPlaybackPositionMs() + deltaMs)

    fun setPlaybackSpeed(speed: Float) {
        if (released) return
        val clamped = speed.coerceIn(0.5f, 2.0f)
        exoPlayer.playbackParameters = PlaybackParameters(clamped)
        _snapshot.update { it.copy(playbackSpeed = clamped) }
    }

    fun setPlayerAudioLevel(level: Float) = trackController.setPlayerAudioLevel(exoPlayer, level)
    fun selectQuality(option: VideoQualityOption) = trackController.selectQuality(exoPlayer, option)
    fun selectAudioTrack(option: AudioTrackOption) = trackController.selectAudioTrack(exoPlayer, option)
    fun switchDualAudioTrack(targetDub: Boolean): Boolean = trackController.switchDualAudioTrack(exoPlayer, targetDub)
    fun selectSubtitle(option: SubtitleOption) = subtitleController.selectSubtitle(exoPlayer, option)

    fun currentPlaybackPositionMs(): Long {
        if (released) return failoverCoordinator.lastKnownValidPositionMs
        val pos = exoPlayer.currentPosition
        if (pos >= 0L && exoPlayer.playbackState != Player.STATE_IDLE) {
            failoverCoordinator.lastKnownValidPositionMs = pos
        }
        return failoverCoordinator.lastKnownValidPositionMs
    }

    fun stopAndClear() {
        if (released) return
        sourcePreparer.clearActiveLoopbackPlaylist()
        exoPlayer.stop()
        exoPlayer.clearMediaItems()
    }

    fun release() {
        if (released) return
        released = true
        bandwidthStore.saveBitrateEstimate(bandwidthMeter.bitrateEstimate)
        failoverCoordinator.unregisterNetworkCallbackSafe()
        sourcePreparer.clearActiveLoopbackPlaylist()
        subtitleController.cancelVerification()
        playerCallbacks.detach(exoPlayer)
        managerScope.cancel()
        trackController.releaseAudioEffects()
        runCatching { assHandler.release() }
        exoPlayer.release()
    }

    companion object {
        const val STARTUP_STALL_TIMEOUT_MS = 5_000L
        const val MID_PLAYBACK_STALL_TIMEOUT_MS = 8_000L
        const val SWITCH_COOLDOWN_MS = 15_000L
        /** Hard budget from first candidate prepare to first frame, across all auto candidates. */
        const val STARTUP_DEADLINE_MS = 15_000L
        /** Total auto-tried candidates (including the first) before the error card. */
        const val MAX_AUTO_CANDIDATES = 4
        /** How long an unvalidated-network flag may suppress failover before we try anyway. */
        const val NETWORK_SUPPRESSION_CAP_MS = 15_000L
        const val MAX_ASS_RENDER_PIXELS = 1920 * 1080
    }
}
