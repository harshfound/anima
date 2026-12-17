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
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import kotlin.math.roundToInt
import com.anima.app.core.designsystem.theme.AnimaColors
import com.anima.app.core.playback.PlaybackProgressState
import kotlinx.coroutines.flow.StateFlow
import com.anima.app.feature.player.state.PlaybackDrawer
import com.anima.app.feature.player.state.PlayerUiState

private enum class CenterPlaybackState {
    INITIAL_RESOLVING,
    SWITCHING_STREAM,
    BUFFERING,
    READY,
}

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
        Box(modifier = modifier.fillMaxSize()) {
            AnimatedVisibility(
                visible = uiState.showControls,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.align(Alignment.BottomCenter).then(safeInsets).padding(bottom = 24.dp),
            ) {
                Row(
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color(0xE60E0E0E))
                        .border(0.75.dp, Color.White.copy(alpha = 0.24f), RoundedCornerShape(999.dp))
                        .clickable(role = Role.Button, onClick = onToggleLock)
                        .padding(horizontal = 18.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.LockOpen,
                        contentDescription = "Unlock screen",
                        tint = AnimaColors.TextPrimary,
                        modifier = Modifier.size(16.dp),
                    )
                    Text("Tap to Unlock", style = MaterialTheme.typography.labelMedium, color = AnimaColors.TextPrimary)
                }
            }
        }
        return
    }

    val hideHudForDrawer = isLandscape && uiState.activeDrawer != PlaybackDrawer.NONE
    val centerState = when {
        uiState.activeStream == null && (uiState.isLoading || uiState.isResolvingStreams) ->
            CenterPlaybackState.INITIAL_RESOLVING
        uiState.switchingStreamUrl != null && !uiState.isPlaying ->
            CenterPlaybackState.SWITCHING_STREAM
        uiState.activeStream != null && uiState.isBuffering ->
            CenterPlaybackState.BUFFERING
        else ->
            CenterPlaybackState.READY
    }
    val hudSlidePx = with(LocalDensity.current) { 6.dp.toPx().roundToInt() }

    Box(modifier = modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = uiState.showControls && !hideHudForDrawer,
            enter = fadeIn(tween(200, easing = FastOutSlowInEasing)),
            exit = fadeOut(tween(200, easing = FastOutSlowInEasing)),
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.42f)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(96.dp)
                        .align(Alignment.TopCenter)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Black.copy(alpha = 0.65f), Color.Transparent),
                            ),
                        ),
                )

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(144.dp)
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.82f)),
                            ),
                        ),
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
                        onOpenEpisodes = { onOpenDrawer(PlaybackDrawer.EPISODES) },
                        onOpenAudioSubs = { onOpenDrawer(PlaybackDrawer.AUDIO_SUBS) },
                        onOpenSettings = { onOpenDrawer(PlaybackDrawer.SETTINGS) },
                        onToggleLock = onToggleLock,
                        onCycleAspect = onCycleAspect,
                        onCycleSpeed = {
                            val steps = listOf(1.0f, 1.25f, 1.5f, 2.0f, 0.75f)
                            val curIdx = steps.indexOfFirst { kotlin.math.abs(it - uiState.playbackSpeed) < 0.05f }
                            val next = steps[(curIdx + 1) % steps.size]
                            onSelectSpeed(next)
                        },
                        onToggleAutoNext = onToggleAutoNext,
                    )
                }

                if (centerState == CenterPlaybackState.READY || centerState == CenterPlaybackState.BUFFERING) {
                    val seekIconSize = if (isLandscape) 34.dp else 28.dp
                    val seekTouchSize = if (isLandscape) 52.dp else 48.dp
                    val playIconSize = if (isLandscape) 54.dp else 44.dp
                    val playTouchSize = if (isLandscape) 68.dp else 60.dp

                    Row(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .animateEnterExit(
                                enter = scaleIn(tween(200, easing = FastOutSlowInEasing), initialScale = 0.94f),
                                exit = scaleOut(tween(200, easing = FastOutSlowInEasing), targetScale = 0.94f),
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(if (isLandscape) 52.dp else 36.dp),
                    ) {
                        WeightlessTransportButton(
                            touchSize = seekTouchSize,
                            onClick = { onSeekBy(-10_000L) },
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Replay10,
                                contentDescription = "Rewind 10 seconds",
                                tint = Color.White,
                                modifier = Modifier.size(seekIconSize),
                            )
                        }

                        if (centerState == CenterPlaybackState.READY) {
                            WeightlessTransportButton(
                                touchSize = playTouchSize,
                                onClick = onTogglePlayPause,
                            ) {
                                Icon(
                                    imageVector = if (uiState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = if (uiState.isPlaying) "Pause" else "Play",
                                    tint = Color.White,
                                    modifier = Modifier.size(playIconSize),
                                )
                            }
                        } else {
                            Spacer(Modifier.size(playTouchSize))
                        }

                        WeightlessTransportButton(
                            touchSize = seekTouchSize,
                            onClick = { onSeekBy(10_000L) },
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Forward10,
                                contentDescription = "Forward 10 seconds",
                                tint = Color.White,
                                modifier = Modifier.size(seekIconSize),
                            )
                        }
                    }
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
                            .padding(
                                start = 24.dp,
                                end = 24.dp,
                                bottom = 16.dp,
                                top = 18.dp,
                            ),
                        verticalArrangement = Arrangement.spacedBy(0.dp),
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
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.BottomCenter)
                            .zIndex(10f)
                            .animateEnterExit(
                                enter = slideInVertically(tween(200, easing = FastOutSlowInEasing)) { hudSlidePx },
                                exit = slideOutVertically(tween(200, easing = FastOutSlowInEasing)) { hudSlidePx },
                            ),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .align(Alignment.BottomCenter)
                                .padding(start = 12.dp, end = 4.dp, bottom = 14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            LandscapeTimestampLockup(
                                progressFlow = progressFlow,
                                fontSize = 12.sp,
                                secondaryAlpha = 0.62f,
                            )
                            IconButton(onClick = onToggleFullscreen, modifier = Modifier.size(40.dp)) {
                                Icon(
                                    imageVector = Icons.Rounded.Fullscreen,
                                    contentDescription = "Fullscreen",
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }

                        PlayerSeekBar(
                            progressFlow = progressFlow,
                            skipMarkers = uiState.skipMarkers,
                            onScrubActiveChanged = onScrubActiveChanged,
                            onSeekCommit = onSeekTo,
                            showTimestamps = false,
                            touchZoneHeight = 48.dp,
                            idleTrackHeight = 2.5.dp,
                            activeTrackHeight = 4.5.dp,
                            idleThumbDiameter = 10.dp,
                            activeThumbDiameter = 14.dp,
                            alignTrackToBottom = false,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .offset(y = 24.dp)
                                .zIndex(10f),
                        )
                    }
                }
            }
        }

        if (!hideHudForDrawer) {
            when (centerState) {
                CenterPlaybackState.INITIAL_RESOLVING,
                CenterPlaybackState.SWITCHING_STREAM -> {
                    val statusText = if (centerState == CenterPlaybackState.SWITCHING_STREAM) {
                        "Switching stream…"
                    } else {
                        "Finding streams…"
                    }
                    Column(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        CircularProgressIndicator(
                            color = Color.White,
                            strokeWidth = 2.5.dp,
                            modifier = Modifier.size(30.dp),
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Medium,
                            ),
                            color = Color.White.copy(alpha = 0.78f),
                        )
                    }
                }
                CenterPlaybackState.BUFFERING -> {
                    CircularProgressIndicator(
                        color = Color.White,
                        strokeWidth = 2.5.dp,
                        modifier = Modifier.align(Alignment.Center).size(34.dp),
                    )
                }
                CenterPlaybackState.READY -> Unit
            }
        }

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
