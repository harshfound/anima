package com.anima.app.feature.player.landscape

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.anima.app.core.data.MergedEpisode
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

/**
 * Landscape-only translucent Right-Side Drawer (~39% width) leaving left ~60% of the video
 * live so users can preview subtitle styling or switch servers without losing visual context.
 */
@Composable
internal fun PlayerSideDrawerOverlay(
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
    modifier: Modifier = Modifier,
) {
    val visible = uiState.activeDrawer != PlaybackDrawer.NONE && !uiState.isInPipMode

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val drawerWidth = (maxWidth * 0.44f).coerceIn(360.dp, 460.dp).coerceAtMost(maxWidth * 0.56f)

        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.40f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss,
                    ),
            )
        }

        AnimatedVisibility(
            visible = visible,
            enter = slideInHorizontally(
                initialOffsetX = { it },
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow,
                ),
            ) + fadeIn(),
            exit = slideOutHorizontally(
                targetOffsetX = { it },
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMedium,
                ),
            ) + fadeOut(),
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight(),
        ) {
            val isStreamsDrawer = uiState.activeDrawer == PlaybackDrawer.SERVERS || uiState.activeDrawer == PlaybackDrawer.SUB_DUB
            val drawerTitle = when (uiState.activeDrawer) {
                PlaybackDrawer.SERVERS, PlaybackDrawer.SUB_DUB -> "Streams"
                PlaybackDrawer.EPISODES -> "Episodes"
                PlaybackDrawer.AUDIO_SUBS -> "Audio & Subtitles"
                PlaybackDrawer.SETTINGS -> "Player Settings"
                PlaybackDrawer.NONE -> ""
            }

            val drawerShape = RoundedCornerShape(topStart = 20.dp, bottomStart = 20.dp)
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(drawerWidth)
                    .clip(drawerShape)
                    .background(Color(0xFF0D0D0D))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    ),
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .fillMaxHeight()
                        .width(0.75.dp)
                        .background(Color.White.copy(alpha = 0.10f)),
                )
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.End))
                        .padding(
                            top = 16.dp,
                            bottom = 16.dp,
                            start = if (isStreamsDrawer) 0.dp else 16.dp,
                            end = if (isStreamsDrawer) 0.dp else 16.dp,
                        ),
                ) {
                    if (!isStreamsDrawer) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = drawerTitle,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                            )
                            IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Close",
                                    tint = Color.White.copy(alpha = 0.65f),
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                    }

                    Box(modifier = Modifier.weight(1f)) {
                        when (uiState.activeDrawer) {
                            PlaybackDrawer.SERVERS, PlaybackDrawer.SUB_DUB -> {
                                ServerPickerContent(
                                    uiState = uiState,
                                    onSwitchCategory = onSwitchCategory,
                                    onSelectAutoBest = onSelectAutoBest,
                                    onSelectStream = onSelectStream,
                                    onDismiss = onDismiss,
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
                            PlaybackDrawer.EPISODES -> {
                                EpisodeDrawerList(
                                    uiState = uiState,
                                    onSelectEpisode = onSelectEpisode,
                                    onSelectRange = onSelectRange,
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
                            PlaybackDrawer.NONE -> Unit
                        }
                    }
                }
            }
        }
    }
}
