package com.anima.app.feature.player.landscape

import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.compose.PlayerSurface
import androidx.media3.ui.compose.SURFACE_TYPE_SURFACE_VIEW
import com.anima.app.core.designsystem.theme.AnimaColors
import com.anima.app.core.model.MergedEpisode
import com.anima.app.core.model.PlayCategory
import com.anima.app.core.model.StreamSource
import com.anima.app.core.model.SubtitleStyleConfig
import com.anima.app.core.playback.AudioTrackOption
import com.anima.app.core.playback.PlaybackProgressState
import com.anima.app.core.playback.SubtitleOption
import com.anima.app.core.playback.VideoQualityOption
import com.anima.app.core.subtitle.SubtitleOverlay
import com.anima.app.feature.player.state.AudioSubsTab
import com.anima.app.feature.player.state.PlaybackDrawer
import com.anima.app.feature.player.state.PlayerUiState
import com.anima.app.feature.player.state.VideoResizeMode
import kotlinx.coroutines.flow.StateFlow

internal class PlayerUiActions(
    val onBack: () -> Unit,
    val onToggleFullscreen: () -> Unit,
    val onEnterPip: () -> Unit,
    val onBrightnessChange: (Float) -> Unit,
    val onAudioLevelChange: (Float) -> Unit,
    val onSingleTap: () -> Unit,
    val onTogglePlayPause: () -> Unit,
    val onSeekBy: (Long) -> Unit,
    val onSeekTo: (Long) -> Unit,
    val onScrubActiveChanged: (Boolean, Long) -> Unit,
    val on2xSpeedHold: (Boolean) -> Unit,
    val onToggleLock: () -> Unit,
    val onCycleAspect: () -> Unit,
    val onSelectResize: (VideoResizeMode) -> Unit,
    val onOpenDrawer: (PlaybackDrawer) -> Unit,
    val onSelectAudioSubsTab: (AudioSubsTab) -> Unit,
    val onSwitchCategory: (PlayCategory) -> Unit,
    val onQuickToggleCategory: () -> Unit,
    val onSelectAutoBest: () -> Unit,
    val onSelectStream: (StreamSource) -> Unit,
    val onSelectAudio: (AudioTrackOption) -> Unit,
    val onSelectSubtitle: (SubtitleOption) -> Unit,
    val onSubtitleDelayChange: (Long) -> Unit,
    val onSubtitleStyleChange: (SubtitleStyleConfig) -> Unit,
    val onPickLocalSubtitle: () -> Unit,
    val onSelectSpeed: (Float) -> Unit,
    val onSelectQuality: (VideoQualityOption) -> Unit,
    val onToggleAutoNext: () -> Unit,
    val onSelectEpisode: (MergedEpisode) -> Unit,
    val onSelectRange: (Int) -> Unit,
    val onPlayNextEpisode: () -> Unit,
    val onSkipActive: () -> Unit,
    val onDismissActiveSkip: () -> Unit,
    val onSkipForward85s: () -> Unit,
    val onDownloadClick: () -> Unit,
    val onToggleBookmark: () -> Unit,
    val onSwitchRelatedAnime: (String) -> Unit,
    val onOpenExternalPlayer: () -> Unit,
    val onShareClick: () -> Unit,
    val onRetry: () -> Unit,
    val onNavigateToExtensions: () -> Unit,
)

@OptIn(UnstableApi::class)
@Composable
internal fun PlayerVideoStageContent(
    uiState: PlayerUiState,
    progressFlow: StateFlow<PlaybackProgressState>,
    exoPlayer: ExoPlayer,
    isLandscape: Boolean,
    isPipSupported: Boolean,
    brightnessFraction: Float,
    subtitleClearanceDp: Int,
    actions: PlayerUiActions,
) {
    val currentFallbackAspect by rememberUpdatedState(uiState.videoAspectRatio)
    var liveVideoAspectRatio by remember(exoPlayer) {
        mutableFloatStateOf(computeVideoAspectRatio(exoPlayer.videoSize, uiState.videoAspectRatio))
    }
    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) {
                    liveVideoAspectRatio = computeVideoAspectRatio(videoSize, currentFallbackAspect)
                }
            }
        }
        exoPlayer.addListener(listener)
        onDispose { exoPlayer.removeListener(listener) }
    }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .clipToBounds(),
            contentAlignment = Alignment.Center,
        ) {
            val boxW = maxWidth
            val boxH = maxHeight
            val boxAspect = if (boxH > 0.dp) boxW / boxH else (16f / 9f)
            val videoAspect = liveVideoAspectRatio.coerceIn(0.4f, 3.5f)
            val effectiveMode = if (isLandscape) uiState.resizeMode else VideoResizeMode.FIT

            val (targetW, targetH) = when (effectiveMode) {
                VideoResizeMode.FIT -> {
                    if (videoAspect > boxAspect) boxW to (boxW / videoAspect) else (boxH * videoAspect) to boxH
                }
                VideoResizeMode.ZOOM -> {
                    if (videoAspect > boxAspect) (boxH * videoAspect) to boxH else boxW to (boxW / videoAspect)
                }
                VideoResizeMode.FILL -> boxW to boxH
            }

            PlayerSurface(
                player = exoPlayer,
                surfaceType = SURFACE_TYPE_SURFACE_VIEW,
                modifier = Modifier
                    .size(width = targetW, height = targetH)
                    .align(Alignment.Center),
            )
        }
        if (!uiState.isLibassActive && uiState.activeCues.isNotEmpty()) {
            SubtitleOverlay(
                cues = uiState.activeCues,
                fontSizeSp = uiState.subtitleFontSizeSp,
                styleConfig = uiState.subtitleStyle,
                minBottomClearanceDp = subtitleClearanceDp,
                modifier = Modifier.fillMaxSize(),
            )
        }
        if (!uiState.isInPipMode) {
            PlayerGestureOverlay(
                isLandscape = isLandscape,
                isScreenLocked = uiState.isScreenLocked,
                progressFlow = progressFlow,
                brightnessFraction = brightnessFraction,
                audioLevel = uiState.playerAudioLevel,
                is2xSpeedActive = uiState.is2xSpeedActive,
                statusBanner = uiState.statusBanner,
                onSingleTap = actions.onSingleTap,
                onTogglePlayPause = actions.onTogglePlayPause,
                onSeekBy = actions.onSeekBy,
                onSeekTo = actions.onSeekTo,
                on2xSpeedHold = actions.on2xSpeedHold,
                onBrightnessChange = actions.onBrightnessChange,
                onAudioLevelChange = actions.onAudioLevelChange,
                modifier = Modifier.fillMaxSize(),
            )
            PlayerControlsOverlay(
                uiState = uiState,
                progressFlow = progressFlow,
                isLandscape = isLandscape,
                isPipSupported = isPipSupported,
                onBack = actions.onBack,
                onTogglePlayPause = actions.onTogglePlayPause,
                onSeekBy = actions.onSeekBy,
                onSeekTo = actions.onSeekTo,
                onScrubActiveChanged = actions.onScrubActiveChanged,
                onToggleLock = actions.onToggleLock,
                onCycleAspect = actions.onCycleAspect,
                onSelectSpeed = actions.onSelectSpeed,
                onToggleAutoNext = actions.onToggleAutoNext,
                onToggleFullscreen = actions.onToggleFullscreen,
                onEnterPip = actions.onEnterPip,
                onOpenDrawer = actions.onOpenDrawer,
                onPlayNextEpisode = actions.onPlayNextEpisode,
                onSkipActive = actions.onSkipActive,
                onDismissActiveSkip = actions.onDismissActiveSkip,
                onSkipForward85s = actions.onSkipForward85s,
                modifier = Modifier.fillMaxSize(),
            )
        }
        val errMsg = uiState.errorMessage
        val isResolvingOrSwitching = (uiState.activeStream == null && (uiState.isLoading || uiState.isResolvingStreams)) ||
            (uiState.switchingStreamUrl != null && !uiState.isPlaying)
        if (errMsg != null && !isResolvingOrSwitching && !uiState.isPlaying) {
            PlayerErrorCard(
                message = errMsg,
                onRetry = actions.onRetry,
                modifier = Modifier.align(Alignment.Center),
            )
        }
    }
}

@Composable
private fun PlayerErrorCard(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xD9121216))
            .padding(horizontal = 20.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = AnimaColors.TextPrimary,
            textAlign = TextAlign.Center,
        )
        Box(
            modifier = Modifier
                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(AnimaColors.PrimaryAccent)
                .clickable(role = Role.Button, onClick = onRetry)
                .padding(horizontal = 20.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "Retry",
                style = MaterialTheme.typography.labelLarge,
                color = AnimaColors.OnPrimary,
            )
        }
    }
}

private fun computeVideoAspectRatio(videoSize: VideoSize, fallback: Float): Float {
    if (videoSize.width <= 0 || videoSize.height <= 0) {
        return fallback.takeIf { it.isFinite() && it > 0f } ?: (16f / 9f)
    }
    val ratio = (videoSize.width.toFloat() * videoSize.pixelWidthHeightRatio) / videoSize.height.toFloat()
    return if (ratio.isFinite() && ratio > 0f) ratio else (16f / 9f)
}
