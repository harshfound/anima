package com.anima.app.feature.player.landscape

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.anima.app.core.playback.PlaybackProgressState
import com.anima.app.feature.player.state.PlaybackDrawer
import com.anima.app.feature.player.state.PlayerUiState
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.abs
import kotlin.math.roundToInt

private val QuickSpeedSteps = listOf(1.0f, 1.25f, 1.5f, 2.0f, 0.75f)

@Composable
internal fun PlayerControlsOverlay(
    uiState: PlayerUiState,
    progressFlow: StateFlow<PlaybackProgressState>,
    isLandscape: Boolean,
    isPipSupported: Boolean,
    onBack: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekBy: (Long) -> Unit,
    onSeekTo: (Long) -> Unit,
    onScrubActiveChanged: (Boolean, Long) -> Unit,
    onToggleLock: () -> Unit,
    onCycleAspect: () -> Unit,
    onSelectSpeed: (Float) -> Unit,
    onToggleAutoNext: () -> Unit,
    onToggleFullscreen: () -> Unit,
    onEnterPip: () -> Unit,
    onOpenDrawer: (PlaybackDrawer) -> Unit,
    onPlayNextEpisode: () -> Unit,
    onSkipActive: () -> Unit,
    onDismissActiveSkip: () -> Unit,
    onSkipForward85s: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (uiState.isInPipMode) return

    val safeInsets = if (isLandscape) {
        Modifier.windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
    } else {
        Modifier
    }

    if (uiState.isScreenLocked) {
        LockedOverlayPill(
            visible = uiState.showControls,
            safeInsets = safeInsets,
            onToggleLock = onToggleLock,
            modifier = modifier,
        )
        return
    }

    val hideHudForDrawer = isLandscape && uiState.activeDrawer != PlaybackDrawer.NONE
    val centerState = when {
        uiState.activeStream == null && (uiState.isLoading || uiState.isResolvingStreams) -> CenterPlaybackState.INITIAL_RESOLVING
        uiState.switchingStreamUrl != null && !uiState.isPlaying -> CenterPlaybackState.SWITCHING_STREAM
        uiState.activeStream != null && uiState.isBuffering -> CenterPlaybackState.BUFFERING
        else -> CenterPlaybackState.READY
    }
    val hudSlidePx = with(LocalDensity.current) { 6.dp.toPx().roundToInt() }

    Box(modifier = modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = uiState.showControls && !hideHudForDrawer,
            enter = fadeIn(tween(200, easing = FastOutSlowInEasing)),
            exit = fadeOut(tween(200, easing = FastOutSlowInEasing)),
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.42f))) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(96.dp)
                        .align(Alignment.TopCenter)
                        .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.65f), Color.Transparent))),
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(144.dp)
                        .align(Alignment.BottomCenter)
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.82f)))),
                )

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .animateEnterExit(
                            enter = slideInVertically(tween(200, easing = FastOutSlowInEasing)) { -hudSlidePx },
                            exit = slideOutVertically(tween(200, easing = FastOutSlowInEasing)) { -hudSlidePx },
                        )
                        .then(safeInsets)
                        .padding(
                            start = if (isLandscape) 24.dp else 8.dp,
                            end = if (isLandscape) 24.dp else 8.dp,
                            top = if (isLandscape) 16.dp else 4.dp,
                            bottom = 4.dp,
                        ),
                ) {
                    PlayerTopBarContent(
                        uiState = uiState,
                        isLandscape = isLandscape,
                        isPipSupported = isPipSupported,
                        onBack = onBack,
                        onEnterPip = onEnterPip,
                        onOpenAudioSubs = { onOpenDrawer(PlaybackDrawer.AUDIO_SUBS) },
                        onOpenSettings = { onOpenDrawer(PlaybackDrawer.SETTINGS) },
                        onToggleLock = onToggleLock,
                        onCycleAspect = onCycleAspect,
                        onCycleSpeed = {
                            val curIdx = QuickSpeedSteps.indexOfFirst { abs(it - uiState.playbackSpeed) < 0.05f }
                            onSelectSpeed(QuickSpeedSteps[(curIdx + 1) % QuickSpeedSteps.size])
                        },
                        onToggleAutoNext = onToggleAutoNext,
                    )
                }

                if (centerState == CenterPlaybackState.READY || centerState == CenterPlaybackState.BUFFERING) {
                    CenterTransportControls(
                        isLandscape = isLandscape,
                        isPlaying = uiState.isPlaying,
                        showPlayPause = centerState == CenterPlaybackState.READY,
                        onSeekBy = onSeekBy,
                        onTogglePlayPause = onTogglePlayPause,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .animateEnterExit(
                                enter = scaleIn(tween(200, easing = FastOutSlowInEasing), initialScale = 0.94f),
                                exit = scaleOut(tween(200, easing = FastOutSlowInEasing), targetScale = 0.94f),
                            ),
                    )
                }

                if (isLandscape) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.BottomCenter)
                            .animateEnterExit(
                                enter = slideInVertically(tween(200, easing = FastOutSlowInEasing)) { hudSlidePx },
                                exit = slideOutVertically(tween(200, easing = FastOutSlowInEasing)) { hudSlidePx },
                            )
                            .then(safeInsets)
                            .padding(start = 24.dp, end = 24.dp, bottom = 16.dp, top = 18.dp),
                    ) {
                        PlayerSeekBar(
                            progressFlow = progressFlow,
                            skipMarkers = uiState.skipMarkers,
                            onScrubActiveChanged = onScrubActiveChanged,
                            onSeekCommit = onSeekTo,
                            showTimestamps = false,
                            touchZoneHeight = 44.dp,
                            idleTrackHeight = 3.dp,
                            activeTrackHeight = 6.dp,
                            idleThumbDiameter = 11.dp,
                            activeThumbDiameter = 16.dp,
                        )
                        Spacer(Modifier.height(12.dp))
                        LandscapeBottomActionRow(
                            progressFlow = progressFlow,
                            sourceLabel = formatActiveSourceLabel(uiState),
                            hasNextEpisode = uiState.hasNextEpisode,
                            onOpenServers = { onOpenDrawer(PlaybackDrawer.SERVERS) },
                            onOpenEpisodes = { onOpenDrawer(PlaybackDrawer.EPISODES) },
                            onOpenAudioSubs = { onOpenDrawer(PlaybackDrawer.AUDIO_SUBS) },
                            onPlayNextEpisode = onPlayNextEpisode,
                        )
                    }
                } else {
                    PortraitBottomStageBar(
                        progressFlow = progressFlow,
                        skipMarkers = uiState.skipMarkers,
                        onScrubActiveChanged = onScrubActiveChanged,
                        onSeekCommit = onSeekTo,
                        onToggleFullscreen = onToggleFullscreen,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .animateEnterExit(
                                enter = slideInVertically(tween(200, easing = FastOutSlowInEasing)) { hudSlidePx },
                                exit = slideOutVertically(tween(200, easing = FastOutSlowInEasing)) { hudSlidePx },
                            ),
                    )
                }
            }
        }

        if (!hideHudForDrawer) CenterLoadingIndicator(centerState = centerState)

        if (!isLandscape && !uiState.showControls) {
            PortraitAmbientProgressLine(
                progressFlow = progressFlow,
                skipMarkers = uiState.skipMarkers,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }

        val skipBottomPadding by animateDpAsState(
            targetValue = when {
                isLandscape && uiState.showControls -> 88.dp
                isLandscape -> 24.dp
                uiState.showControls -> 46.dp
                else -> 14.dp
            },
            animationSpec = tween(200),
            label = "skip_pill_bottom",
        )
        AnimatedVisibility(
            visible = !hideHudForDrawer && (uiState.activeSkip != null || uiState.hasNextEpisode || (uiState.showControls && uiState.skipMarkers.isEmpty() && uiState.activeStream != null)),
            enter = fadeIn(tween(200)) + slideInHorizontally(tween(200)) { it / 3 },
            exit = fadeOut(tween(200)) + slideOutHorizontally(tween(200)) { it / 3 },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .then(safeInsets)
                .padding(end = if (isLandscape) 24.dp else 12.dp, bottom = skipBottomPadding),
        ) {
            FloatingSkipAndUpNextRow(
                uiState = uiState,
                progressFlow = progressFlow,
                isLandscape = isLandscape,
                showFallback85s = uiState.showControls,
                onSkipActive = onSkipActive,
                onDismissActiveSkip = onDismissActiveSkip,
                onSkipForward85s = onSkipForward85s,
                onPlayNextEpisode = onPlayNextEpisode,
            )
        }
    }
}
