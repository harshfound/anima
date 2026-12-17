package com.anima.app.core.playback

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.text.CueGroup
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.upstream.DefaultBandwidthMeter
import com.anima.app.core.datastore.PlaybackBandwidthStore
import com.anima.app.core.subtitle.PlayerSubtitleController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Owns Media3 [Player.Listener] state transitions and the 250ms playback/stall ticker.
 */
@OptIn(UnstableApi::class)
internal class Media3PlayerCallbacks(
    private val snapshot: MutableStateFlow<Media3PlaybackSnapshot>,
    private val progress: MutableStateFlow<PlaybackProgressState>,
    private val events: MutableSharedFlow<PlayerManagerEvent>,
    private val bandwidthStore: PlaybackBandwidthStore,
    private val bandwidthMeter: DefaultBandwidthMeter,
    private val failoverCoordinator: PlayerFailoverCoordinator,
    private val trackController: PlayerTrackController,
    private val subtitleController: PlayerSubtitleController,
    private val managerScope: CoroutineScope,
    private val isReleased: () -> Boolean,
) : Player.Listener {

    private var attachedPlayer: ExoPlayer? = null
    private var positionTickerJob: Job? = null

    fun attach(player: ExoPlayer) {
        attachedPlayer = player
        player.addListener(this)
        startPositionTicker(player)
    }

    fun detach(player: ExoPlayer) {
        positionTickerJob?.cancel()
        positionTickerJob = null
        player.removeListener(this)
        if (attachedPlayer === player) attachedPlayer = null
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        snapshot.update { it.copy(isPlaying = isPlaying) }
    }

    override fun onPlaybackStateChanged(playbackState: Int) {
        val buffering = playbackState == Player.STATE_BUFFERING
        failoverCoordinator.resetStallTracker(startNow = buffering)
        if (playbackState == Player.STATE_READY) {
            snapshot.update { it.copy(isBuffering = false, waitingForNetwork = false, errorMessage = null) }
            bandwidthStore.saveBitrateEstimate(bandwidthMeter.bitrateEstimate)
        } else {
            snapshot.update { it.copy(isBuffering = buffering) }
        }
        if (playbackState == Player.STATE_ENDED) {
            bandwidthStore.saveBitrateEstimate(bandwidthMeter.bitrateEstimate)
            managerScope.launch { events.emit(PlayerManagerEvent.EpisodeEnded) }
        }
    }

    override fun onAudioSessionIdChanged(audioSessionId: Int) {
        trackController.attachLoudnessEnhancer(audioSessionId)
    }

    override fun onRenderedFirstFrame() {
        failoverCoordinator.firstFrameRendered = true
        snapshot.update { it.copy(waitingForNetwork = false, errorMessage = null) }
    }

    override fun onVideoSizeChanged(videoSize: VideoSize) {
        if (videoSize.width > 0 && videoSize.height > 0) {
            val ratio = (videoSize.width.toFloat() * videoSize.pixelWidthHeightRatio) / videoSize.height.toFloat()
            if (ratio in 0.4f..3.5f) snapshot.update { it.copy(videoAspectRatio = ratio) }
        }
    }

    override fun onTracksChanged(tracks: Tracks) {
        val player = attachedPlayer ?: return
        trackController.rebuildTrackOptions(player, tracks, failoverCoordinator.rankedCandidates)
    }

    override fun onCues(cueGroup: CueGroup) {
        val state = snapshot.value
        val suppress = state.isLibassActive || state.activeSubtitleId == PlayerTrackDefaults.SUBTITLE_OFF_ID
        snapshot.update { it.copy(activeCues = if (suppress) emptyList() else cueGroup.cues) }
    }

    override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
        snapshot.update { it.copy(playbackSpeed = playbackParameters.speed) }
    }

    override fun onPlayerError(error: PlaybackException) {
        failoverCoordinator.handlePlaybackFailure(
            error = error,
            canDisableGlAss = !subtitleController.forceDisableGlAssFallback,
        )
    }

    private fun startPositionTicker(player: ExoPlayer) {
        positionTickerJob?.cancel()
        positionTickerJob = managerScope.launch {
            while (isActive) {
                if (!isReleased() && player.playbackState != Player.STATE_IDLE) {
                    val pos = player.currentPosition.coerceAtLeast(0L)
                    val dur = player.duration.let { if (it == C.TIME_UNSET || it < 0L) 0L else it }
                    val buf = player.bufferedPosition.coerceAtLeast(0L)
                    if (pos > 0L) failoverCoordinator.lastKnownValidPositionMs = pos
                    failoverCoordinator.evaluateBufferingStall(
                        posMs = pos,
                        bufMs = buf,
                        isBufferingAndPlaying = player.playbackState == Player.STATE_BUFFERING && player.playWhenReady,
                    )
                    progress.value = PlaybackProgressState(pos, dur, buf)
                }
                delay(250L)
            }
        }
    }
}
