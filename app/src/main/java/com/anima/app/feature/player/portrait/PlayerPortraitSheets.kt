package com.anima.app.feature.player.portrait

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.anima.app.core.model.MergedEpisode
import com.anima.app.core.model.PlayCategory
import com.anima.app.core.model.StreamSource
import com.anima.app.core.model.SubtitleStyleConfig
import com.anima.app.core.playback.AudioTrackOption
import com.anima.app.core.playback.SubtitleOption
import com.anima.app.core.playback.VideoQualityOption
import com.anima.app.core.designsystem.theme.AnimaColors
import com.anima.app.feature.player.sheets.AudioSubsPanelContent
import com.anima.app.feature.player.state.AudioSubsTab
import com.anima.app.feature.player.sheets.EpisodeDrawerList
import com.anima.app.feature.player.state.PlaybackDrawer
import com.anima.app.feature.player.sheets.PlayerSettingsPanelContent
import com.anima.app.feature.player.state.PlayerUiState
import com.anima.app.feature.player.sheets.ServerPickerContent
import com.anima.app.feature.player.state.VideoResizeMode

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PlayerPortraitSheetHost(
    uiState: PlayerUiState,
    isPipSupported: Boolean,
    onDismiss: () -> Unit,
    onSelectAudioSubsTab: (AudioSubsTab) -> Unit,
    onSwitchCategory: (PlayCategory) -> Unit,
    onSelectAutoBest: () -> Unit,
    onSelectStream: (StreamSource) -> Unit,
    onSelectAudio: (AudioTrackOption) -> Unit,
    onSelectSubtitle: (SubtitleOption) -> Unit,
    onSubtitleDelayChange: (Long) -> Unit,
    onSubtitleStyleChange: (SubtitleStyleConfig) -> Unit,
    onPickLocalSubtitle: () -> Unit,
    onSelectSpeed: (Float) -> Unit,
    onSelectQuality: (VideoQualityOption) -> Unit,
    onSelectResize: (VideoResizeMode) -> Unit,
    onToggleAutoNext: () -> Unit,
    onEnterPip: () -> Unit,
    onOpenExternalPlayer: () -> Unit,
    onSelectEpisode: (MergedEpisode) -> Unit,
    onSelectRange: (Int) -> Unit,
) {
    if (uiState.activeDrawer == PlaybackDrawer.NONE || uiState.isInPipMode) return

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val density = LocalDensity.current
    val containerSize = LocalWindowInfo.current.containerSize
    val maxHeightDp = with(density) { (containerSize.height * 0.68f).toDp() }
    val isStreamsDrawer = uiState.activeDrawer == PlaybackDrawer.SERVERS || uiState.activeDrawer == PlaybackDrawer.SUB_DUB
    val title = when (uiState.activeDrawer) {
        PlaybackDrawer.SERVERS, PlaybackDrawer.SUB_DUB -> "Streams"
        PlaybackDrawer.AUDIO_SUBS -> "Audio & Subtitles"
        PlaybackDrawer.SETTINGS -> "Player Settings"
        PlaybackDrawer.EPISODES -> "Episodes"
        PlaybackDrawer.NONE -> ""
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color(0xFF0D0D0D),
        contentColor = Color.White,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = maxHeightDp)
                .navigationBarsPadding()
                .padding(horizontal = if (isStreamsDrawer) 0.dp else 16.dp, vertical = 6.dp),
        ) {
            if (!isStreamsDrawer) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = AnimaColors.TextPrimary,
                )
                Spacer(Modifier.height(12.dp))
            }

            when (uiState.activeDrawer) {
                PlaybackDrawer.SERVERS, PlaybackDrawer.SUB_DUB -> {
                    ServerPickerContent(
                        uiState = uiState,
                        onSwitchCategory = onSwitchCategory,
                        onSelectAutoBest = onSelectAutoBest,
                        onSelectStream = onSelectStream,
                    )
                }
                PlaybackDrawer.AUDIO_SUBS -> {
                    AudioSubsPanelContent(
                        uiState = uiState,
                        onSelectTab = onSelectAudioSubsTab,
                        onSelectAudio = onSelectAudio,
                        onSelectSubtitle = onSelectSubtitle,
                        onSubtitleDelayChange = onSubtitleDelayChange,
                        onSubtitleStyleChange = onSubtitleStyleChange,
                        onPickLocalSubtitle = onPickLocalSubtitle,
                    )
                }
                PlaybackDrawer.SETTINGS -> {
                    PlayerSettingsPanelContent(
                        uiState = uiState,
                        isPipSupported = isPipSupported,
                        onSelectSpeed = onSelectSpeed,
                        onSelectQuality = onSelectQuality,
                        onSelectResize = onSelectResize,
                        onToggleAutoNext = onToggleAutoNext,
                        onEnterPip = onEnterPip,
                        onOpenExternalPlayer = onOpenExternalPlayer,
                    )
                }
                PlaybackDrawer.EPISODES -> {
                    EpisodeDrawerList(
                        uiState = uiState,
                        onSelectEpisode = onSelectEpisode,
                        onSelectRange = onSelectRange,
                    )
                }
                PlaybackDrawer.NONE -> Unit
            }
        }
    }
}
