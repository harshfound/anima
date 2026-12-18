package com.anima.app.feature.player

import android.content.Intent
import android.content.pm.ActivityInfo
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.zIndex
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.anima.app.core.designsystem.theme.AnimaColors
import com.anima.app.core.playback.ExternalPlayerLauncher
import com.anima.app.core.playback.PipHelper
import com.anima.app.core.playback.PlaybackProgressState
import com.anima.app.core.playback.PlayerLaunchArgs
import com.anima.app.core.playback.findComponentActivity
import kotlinx.coroutines.flow.StateFlow
import org.koin.androidx.compose.koinViewModel
import com.anima.app.feature.player.state.PlaybackDrawer
import com.anima.app.feature.player.portrait.PlayerPortraitFeed
import com.anima.app.feature.player.portrait.PlayerPortraitSheetHost
import com.anima.app.feature.player.landscape.PlayerSideDrawerOverlay
import com.anima.app.feature.player.landscape.PlayerUiActions
import com.anima.app.feature.player.state.PlayerUiState
import com.anima.app.feature.player.landscape.PlayerVideoStageContent
import com.anima.app.feature.player.state.PlayerViewModel

@OptIn(UnstableApi::class)
@Composable
fun PlayerRoute(
    args: PlayerLaunchArgs,
    onBack: () -> Unit,
    onNavigateToExtensions: () -> Unit,
    viewModel: PlayerViewModel = koinViewModel(),
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findComponentActivity() }
    val view = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val containerSize = LocalWindowInfo.current.containerSize
    val isLandscape = containerSize.width > containerSize.height

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val isPipSupported = remember(context) { PipHelper.isPipSupported(context) }

    var isScrubbing by remember { mutableStateOf(false) }
    var brightnessFraction by remember { mutableFloatStateOf(readSystemBrightnessFraction(context)) }
    val pickSubtitleLauncher = rememberLocalSubtitlePicker(context, viewModel::importLocalSubtitle)

    PlayerRouteSideEffects(
        args = args,
        uiState = uiState,
        isLandscape = isLandscape,
        isScrubbing = isScrubbing,
        brightnessFraction = brightnessFraction,
        context = context,
        activity = activity,
        view = view,
        lifecycleOwner = lifecycleOwner,
        viewModel = viewModel,
        onBack = onBack,
    )

    val actions = remember(
        viewModel,
        activity,
        context,
        isLandscape,
        onBack,
        onNavigateToExtensions,
        pickSubtitleLauncher,
    ) {
        PlayerUiActions(
            onBack = {
                if (isLandscape) {
                    activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                } else {
                    viewModel.onPauseOrExit()
                    onBack()
                }
            },
            onToggleFullscreen = {
                activity?.requestedOrientation = if (isLandscape) {
                    ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                } else {
                    ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                }
            },
            onEnterPip = { aspect -> activity?.let { PipHelper.enterPip(it, aspect) } },
            onBrightnessChange = { next -> brightnessFraction = next.coerceIn(0.02f, 1.0f) },
            onAudioLevelChange = viewModel::setPlayerAudioLevel,
            onSingleTap = viewModel::toggleControls,
            onTogglePlayPause = viewModel::togglePlayPause,
            onSeekBy = viewModel::seekBy,
            onSeekTo = viewModel::seekTo,
            onScrubActiveChanged = { scrubbing, _ -> isScrubbing = scrubbing },
            on2xSpeedHold = viewModel::set2xSpeedHold,
            onToggleLock = viewModel::toggleScreenLock,
            onCycleAspect = viewModel::cycleResizeMode,
            onSelectResize = viewModel::setResizeMode,
            onOpenDrawer = viewModel::openDrawer,
            onSelectAudioSubsTab = viewModel::selectAudioSubsTab,
            onSwitchCategory = viewModel::switchCategory,
            onQuickToggleCategory = viewModel::quickToggleCategory,
            onSelectAutoBest = viewModel::selectAutoBestStream,
            onSelectStream = viewModel::selectStream,
            onSelectAudio = viewModel::selectAudioTrack,
            onSelectSubtitle = viewModel::selectSubtitle,
            onSubtitleDelayChange = viewModel::setSubtitleDelayMs,
            onSubtitleStyleChange = viewModel::updateSubtitleStyle,
            onPickLocalSubtitle = { pickSubtitleLauncher.launch(arrayOf("*/*")) },
            onSelectSpeed = viewModel::setPlaybackSpeed,
            onSelectQuality = viewModel::selectQuality,
            onToggleAutoNext = viewModel::toggleAutoPlayNext,
            onSelectEpisode = { ep -> viewModel.playEpisode(ep.number, ep) },
            onSelectRange = viewModel::selectEpisodeRange,
            onPlayNextEpisode = viewModel::playNextEpisode,
            onSkipActive = viewModel::skipActiveSegment,
            onDismissActiveSkip = viewModel::dismissActiveSkip,
            onSkipForward85s = viewModel::skipForward85s,
            onDownloadClick = viewModel::downloadOrManageCurrentEpisode,
            onToggleBookmark = viewModel::toggleBookmark,
            onSwitchRelatedAnime = viewModel::switchToRelatedAnime,
            onOpenExternalPlayer = { state ->
                val stream = state.activeStream
                if (stream != null) {
                    val activeSub = state.subtitles.firstOrNull { it.id == state.activeSubtitleId }?.externalTrack
                    ExternalPlayerLauncher.launch(
                        context = context,
                        stream = stream,
                        title = "${state.animeTitle} - Ep ${state.episodeNumber}",
                        subtitle = activeSub,
                    )
                }
            },
            onShareClick = { state ->
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, "Watching ${state.animeTitle} Episode ${state.episodeNumber} on Anima")
                }
                context.startActivity(Intent.createChooser(shareIntent, "Share Episode"))
            },
            onRetry = viewModel::retry,
            onCancelAutoNext = viewModel::cancelAutoNext,
            onBannerAction = viewModel::onBannerAction,
            onNavigateToExtensions = onNavigateToExtensions,
        )
    }

    PlayerScreen(
        uiState = uiState,
        progressFlow = viewModel.progressState,
        exoPlayer = viewModel.exoPlayer,
        isLandscape = isLandscape,
        isPipSupported = isPipSupported,
        brightnessFraction = brightnessFraction,
        actions = actions,
    )
}

@OptIn(UnstableApi::class)
@Composable
internal fun PlayerScreen(
    uiState: PlayerUiState,
    progressFlow: StateFlow<PlaybackProgressState>,
    exoPlayer: ExoPlayer,
    isLandscape: Boolean,
    isPipSupported: Boolean,
    brightnessFraction: Float,
    actions: PlayerUiActions,
) {
    // Keep one stable SurfaceView container across Portrait, Landscape, and PiP transitions.
    val isFullViewport = isLandscape || uiState.isInPipMode
    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        Column(modifier = Modifier.fillMaxSize().background(Color.Black)) {
            if (!isFullViewport) {
                Spacer(modifier = Modifier.fillMaxWidth().statusBarsPadding())
            }
            Box(
                modifier = if (isFullViewport) {
                    Modifier.fillMaxSize()
                } else {
                    Modifier
                        .fillMaxWidth()
                        .zIndex(1f)
                        .background(Color.Black)
                        .aspectRatio(16f / 9f)
                },
                contentAlignment = Alignment.Center,
            ) {
                PlayerVideoStageContent(
                    uiState = uiState,
                    progressFlow = progressFlow,
                    exoPlayer = exoPlayer,
                    isLandscape = isFullViewport,
                    isPipSupported = isPipSupported,
                    brightnessFraction = brightnessFraction,
                    subtitleClearanceDp = 0,
                    actions = actions,
                )
            }
            if (!isFullViewport) {
                PlayerPortraitFeed(
                    uiState = uiState,
                    onOpenServers = { actions.onOpenDrawer(PlaybackDrawer.SERVERS) },
                    onQuickToggleCategory = actions.onQuickToggleCategory,
                    onOpenAudioSubs = { actions.onOpenDrawer(PlaybackDrawer.AUDIO_SUBS) },
                    onDownloadClick = actions.onDownloadClick,
                    onToggleBookmark = actions.onToggleBookmark,
                    onOpenExternalPlayer = { actions.onOpenExternalPlayer(uiState) },
                    onShareClick = { actions.onShareClick(uiState) },
                    onToggleAutoNext = actions.onToggleAutoNext,
                    onSelectRange = actions.onSelectRange,
                    onSelectEpisode = actions.onSelectEpisode,
                    onSwitchRelatedAnime = actions.onSwitchRelatedAnime,
                    onNavigateToExtensions = actions.onNavigateToExtensions,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        if (isLandscape && !uiState.isInPipMode) {
            PlayerSideDrawerOverlay(
                uiState = uiState,
                isPipSupported = isPipSupported,
                onDismiss = { actions.onOpenDrawer(PlaybackDrawer.NONE) },
                onSelectAudioSubsTab = actions.onSelectAudioSubsTab,
                onSwitchCategory = actions.onSwitchCategory,
                onSelectAutoBest = actions.onSelectAutoBest,
                onSelectStream = actions.onSelectStream,
                onSelectAudio = actions.onSelectAudio,
                onSelectSubtitle = actions.onSelectSubtitle,
                onSubtitleDelayChange = actions.onSubtitleDelayChange,
                onSubtitleStyleChange = actions.onSubtitleStyleChange,
                onPickLocalSubtitle = actions.onPickLocalSubtitle,
                onSelectSpeed = actions.onSelectSpeed,
                onSelectQuality = actions.onSelectQuality,
                onSelectResize = actions.onSelectResize,
                onToggleAutoNext = actions.onToggleAutoNext,
                onEnterPip = { actions.onEnterPip(uiState.videoAspectRatio) },
                onOpenExternalPlayer = { actions.onOpenExternalPlayer(uiState) },
                onSelectEpisode = actions.onSelectEpisode,
                onSelectRange = actions.onSelectRange,
            )
        } else if (!isLandscape && !uiState.isInPipMode) {
            PlayerPortraitSheetHost(
                uiState = uiState,
                isPipSupported = isPipSupported,
                onDismiss = { actions.onOpenDrawer(PlaybackDrawer.NONE) },
                onSelectAudioSubsTab = actions.onSelectAudioSubsTab,
                onSwitchCategory = actions.onSwitchCategory,
                onSelectAutoBest = actions.onSelectAutoBest,
                onSelectStream = actions.onSelectStream,
                onSelectAudio = actions.onSelectAudio,
                onSelectSubtitle = actions.onSelectSubtitle,
                onSubtitleDelayChange = actions.onSubtitleDelayChange,
                onSubtitleStyleChange = actions.onSubtitleStyleChange,
                onPickLocalSubtitle = actions.onPickLocalSubtitle,
                onSelectSpeed = actions.onSelectSpeed,
                onSelectQuality = actions.onSelectQuality,
                onSelectResize = actions.onSelectResize,
                onToggleAutoNext = actions.onToggleAutoNext,
                onEnterPip = { actions.onEnterPip(uiState.videoAspectRatio) },
                onOpenExternalPlayer = { actions.onOpenExternalPlayer(uiState) },
                onSelectEpisode = actions.onSelectEpisode,
                onSelectRange = actions.onSelectRange,
            )
        }
    }
}
