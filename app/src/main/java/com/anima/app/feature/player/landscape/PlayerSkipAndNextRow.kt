package com.anima.app.feature.player.landscape

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anima.app.core.designsystem.theme.AnimaColors
import com.anima.app.core.model.SkipKind
import com.anima.app.core.model.SkipMarker
import com.anima.app.core.playback.PlaybackProgressState
import com.anima.app.feature.player.state.PlayerUiState
import kotlinx.coroutines.flow.StateFlow

@Composable
internal fun FloatingSkipAndUpNextRow(
    uiState: PlayerUiState,
    progressFlow: StateFlow<PlaybackProgressState>,
    isLandscape: Boolean = true,
    showFallback85s: Boolean = true,
    onSkipActive: () -> Unit,
    onDismissActiveSkip: () -> Unit,
    onSkipForward85s: () -> Unit,
    onPlayNextEpisode: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val pillHeight = if (isLandscape) 38.dp else 32.dp
    val labelSize = if (isLandscape) 13.sp else 12.sp

    Row(
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val activeSkip: SkipMarker? = uiState.activeSkip
        if (activeSkip != null) {
            val interactionSource = remember { MutableInteractionSource() }
            val isPressed by interactionSource.collectIsPressedAsState()
            val pressScale by animateFloatAsState(
                targetValue = if (isPressed) 0.92f else 1f,
                animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
                label = "skip_press",
            )
            val isAutoSkip = (activeSkip.kind == SkipKind.INTRO && uiState.autoSkipIntro) ||
                (activeSkip.kind == SkipKind.OUTRO && uiState.autoSkipOutro)
            val countdownProgress = remember(activeSkip) { Animatable(0f) }
            LaunchedEffect(activeSkip, isAutoSkip) {
                if (isAutoSkip) {
                    countdownProgress.snapTo(0f)
                    countdownProgress.animateTo(1f, animationSpec = tween(2_500, easing = LinearEasing))
                }
            }

            Row(
                modifier = Modifier
                    .height(pillHeight)
                    .graphicsLayer { scaleX = pressScale; scaleY = pressScale }
                    .shadow(6.dp, CircleShape, clip = false)
                    .clip(CircleShape)
                    .background(Color(0xEB141414))
                    .drawBehind {
                        // Read Animatable.value inside draw phase so animation frames do not recompose the pill.
                        if (isAutoSkip && countdownProgress.value > 0f) {
                            drawRect(
                                color = Color.White.copy(alpha = 0.18f),
                                size = Size(size.width * countdownProgress.value.coerceIn(0f, 1f), size.height),
                            )
                        }
                    }
                    .border(1.dp, Color.White.copy(alpha = 0.26f), CircleShape),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxHeight()
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            role = Role.Button,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSkipActive()
                            },
                        )
                        .padding(start = if (isLandscape) 14.dp else 11.dp, end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Text(
                        text = activeSkip.label,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontSize = labelSize,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = Color.White,
                    )
                    Icon(
                        imageVector = Icons.Rounded.SkipNext,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(if (isLandscape) 18.dp else 16.dp),
                    )
                }
                Box(
                    modifier = Modifier
                        .width(0.75.dp)
                        .height(14.dp)
                        .background(Color.White.copy(alpha = 0.18f)),
                )
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .clickable(role = Role.Button, onClick = onDismissActiveSkip)
                        .padding(horizontal = 9.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Dismiss skip prompt",
                        tint = Color.White.copy(alpha = 0.72f),
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
        } else if (showFallback85s && uiState.skipMarkers.isEmpty() && uiState.activeStream != null) {
            Row(
                modifier = Modifier
                    .height(pillHeight)
                    .clip(CircleShape)
                    .background(Color(0xE6141414))
                    .border(1.dp, Color.White.copy(alpha = 0.22f), CircleShape)
                    .clickable(role = Role.Button) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSkipForward85s()
                    }
                    .padding(horizontal = if (isLandscape) 12.dp else 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.FastForward,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(15.dp),
                )
                Text(
                    text = "+85s",
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontSize = labelSize,
                        fontFeatureSettings = "tnum",
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = Color.White,
                )
            }
            Spacer(Modifier.width(8.dp))
        }

        UpNextCountdownPill(
            progressFlow = progressFlow,
            hasNextEpisode = uiState.hasNextEpisode,
            nextEpisodeNumber = uiState.episodeNumber + 1,
            onPlayNext = onPlayNextEpisode,
        )
    }
}

@Composable
internal fun UpNextCountdownPill(
    progressFlow: StateFlow<PlaybackProgressState>,
    hasNextEpisode: Boolean,
    nextEpisodeNumber: Int,
    onPlayNext: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!hasNextEpisode) return
    val progress by progressFlow.collectAsStateWithLifecycle()
    val durationMs = progress.durationMs
    val remainingMs = durationMs - progress.positionMs
    if (durationMs <= 45_000L || remainingMs !in 1_000L..16_000L) return

    val sec = (remainingMs / 1000L).coerceIn(1L, 15L)
    Row(
        modifier = modifier
            .defaultMinSize(minHeight = 40.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(Color(0xE6141418))
            .border(0.75.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(999.dp))
            .clickable(role = Role.Button, onClick = onPlayNext)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "Ep $nextEpisodeNumber in ${sec}s",
            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum", fontWeight = FontWeight.SemiBold),
            color = AnimaColors.TextPrimary,
        )
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(AnimaColors.PrimaryAccent)
                .padding(horizontal = 9.dp, vertical = 3.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    tint = AnimaColors.OnPrimary,
                    modifier = Modifier.size(13.dp),
                )
                Text("Play", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = AnimaColors.OnPrimary)
            }
        }
    }
}
