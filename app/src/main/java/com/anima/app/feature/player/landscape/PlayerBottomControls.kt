package com.anima.app.feature.player.landscape

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anima.app.core.common.Formatters
import com.anima.app.core.model.SkipMarker
import com.anima.app.core.playback.PlaybackProgressState
import com.anima.app.feature.player.state.PlayerUiState
import kotlinx.coroutines.flow.StateFlow

internal fun formatActiveSourceLabel(uiState: PlayerUiState): String {
    if (uiState.isOfflinePlayback) return "Offline"
    val addonName = uiState.activeAddonName?.trim()?.takeIf { it.isNotEmpty() }
    if (addonName != null) return addonName
    val addonId = uiState.activeStream?.addonId?.trim()?.takeIf { it.isNotEmpty() }
    return addonId ?: "Server"
}

@Composable
internal fun TimestampLockup(
    progressFlow: StateFlow<PlaybackProgressState>,
    fontSize: TextUnit = 13.sp,
    secondaryAlpha: Float = 0.55f,
) {
    val progress by progressFlow.collectAsStateWithLifecycle()
    val currentText = Formatters.formatPlaybackTime(progress.positionMs)
    val totalText = Formatters.formatPlaybackTime(progress.durationMs)
    Text(
        text = buildAnnotatedString {
            withStyle(SpanStyle(color = Color.White, fontWeight = FontWeight.SemiBold)) { append(currentText) }
            withStyle(SpanStyle(color = Color.White.copy(alpha = secondaryAlpha))) { append(" / $totalText") }
        },
        style = MaterialTheme.typography.labelMedium.copy(fontSize = fontSize, fontFeatureSettings = "tnum"),
        maxLines = 1,
    )
}

@Composable
internal fun LandscapeBottomActionRow(
    progressFlow: StateFlow<PlaybackProgressState>,
    sourceLabel: String,
    hasNextEpisode: Boolean,
    onOpenServers: () -> Unit,
    onOpenEpisodes: () -> Unit,
    onOpenAudioSubs: () -> Unit,
    onPlayNextEpisode: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TimestampLockup(progressFlow = progressFlow)
            Row(
                modifier = Modifier
                    .height(36.dp)
                    .clip(CircleShape)
                    .background(Color(0xE0141414))
                    .border(0.75.dp, Color.White.copy(alpha = 0.12f), CircleShape)
                    .clickable(role = Role.Button, onClick = onOpenServers)
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(Color(0xFF34D399)))
                Text(
                    text = sourceLabel,
                    style = MaterialTheme.typography.labelMedium.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium),
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 120.dp),
                )
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.65f),
                    modifier = Modifier.size(15.dp),
                )
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier
                    .height(36.dp)
                    .clip(CircleShape)
                    .background(Color(0xE0141414))
                    .border(0.75.dp, Color.White.copy(alpha = 0.12f), CircleShape)
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                BottomControlButton(icon = Icons.Rounded.VideoLibrary, label = "Episodes", onClick = onOpenEpisodes)
                Box(modifier = Modifier.width(0.75.dp).height(16.dp).background(Color.White.copy(alpha = 0.12f)))
                BottomControlButton(icon = Icons.Rounded.ClosedCaption, label = "Audio & Subs", onClick = onOpenAudioSubs)
            }

            val nextAlpha = if (hasNextEpisode) 1f else 0.35f
            Row(
                modifier = Modifier
                    .height(36.dp)
                    .clip(CircleShape)
                    .background(Color(0xE0141414))
                    .border(0.75.dp, Color.White.copy(alpha = if (hasNextEpisode) 0.12f else 0.06f), CircleShape)
                    .clickable(enabled = hasNextEpisode, role = Role.Button, onClick = onPlayNextEpisode)
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.SkipNext,
                    contentDescription = "Next Episode",
                    tint = Color.White.copy(alpha = nextAlpha),
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = "Next",
                    style = MaterialTheme.typography.labelMedium.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium),
                    color = Color.White.copy(alpha = nextAlpha),
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
internal fun PortraitBottomStageBar(
    progressFlow: StateFlow<PlaybackProgressState>,
    skipMarkers: List<SkipMarker>,
    onScrubActiveChanged: (Boolean, Long) -> Unit,
    onSeekCommit: (Long) -> Unit,
    onToggleFullscreen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.fillMaxWidth().zIndex(10f)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .padding(start = 12.dp, end = 4.dp, bottom = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TimestampLockup(progressFlow = progressFlow, fontSize = 12.sp, secondaryAlpha = 0.62f)
            IconButton(onClick = onToggleFullscreen, modifier = Modifier.size(48.dp)) {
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
            skipMarkers = skipMarkers,
            onScrubActiveChanged = onScrubActiveChanged,
            onSeekCommit = onSeekCommit,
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

@Composable
internal fun WeightlessTransportButton(
    touchSize: Dp,
    onClick: () -> Unit,
    content: @Composable BoxScope.() -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.88f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "transport_press_scale",
    )

    Box(
        modifier = Modifier
            .size(touchSize)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clickable(interactionSource = interactionSource, indication = null, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
        content = content,
    )
}

@Composable
private fun BottomControlButton(
    icon: ImageVector,
    label: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val alpha = if (enabled) 1f else 0.36f
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed && enabled) 0.92f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "bottom_action_scale",
    )
    Row(
        modifier = Modifier
            .fillMaxHeight()
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(imageVector = icon, contentDescription = label, tint = Color.White.copy(alpha = alpha), modifier = Modifier.size(18.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium),
            color = Color.White.copy(alpha = alpha),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
