package com.anima.app.feature.player.landscape

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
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
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBackIosNew
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.ClosedCaptionOff
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anima.app.feature.player.state.PlayerUiState
import java.util.Locale

internal fun formatPlaybackSpeed(speed: Float): String {
    val rounded = (speed * 100f).toInt()
    return when {
        rounded % 100 == 0 -> "${rounded / 100}x"
        rounded % 10 == 0 -> "${rounded / 100}.${(rounded % 100) / 10}x"
        else -> String.format(Locale.US, "%.2fx", speed)
    }
}

@Composable
internal fun PlayerTopBarContent(
    uiState: PlayerUiState,
    isLandscape: Boolean,
    isPipSupported: Boolean,
    onBack: () -> Unit,
    onEnterPip: () -> Unit,
    onOpenAudioSubs: () -> Unit,
    onOpenSettings: () -> Unit,
    onToggleLock: () -> Unit,
    onCycleAspect: () -> Unit,
    onCycleSpeed: () -> Unit,
    onToggleAutoNext: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (isLandscape) {
            CapsuleTopButton(onClick = onBack) {
                Icon(Icons.Rounded.ArrowBackIosNew, contentDescription = "Back", tint = Color.White, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = uiState.animeTitle,
                    style = MaterialTheme.typography.titleSmall.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp),
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val epSubtitle = buildString {
                    append("E${uiState.episodeNumber}")
                    if (!uiState.episodeTitle.isNullOrBlank()) append(" · ").append(uiState.episodeTitle)
                }
                val qualityBadge = uiState.qualities.firstOrNull { it.id == uiState.activeQualityId }
                    ?.takeUnless { it.isAuto }?.label
                    ?: uiState.activeStream?.quality?.takeIf { it.isNotBlank() }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = epSubtitle,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 12.5.sp),
                        color = Color.White.copy(alpha = 0.65f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (!qualityBadge.isNullOrBlank()) {
                        Text(
                            text = qualityBadge,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum"),
                            color = Color.White.copy(alpha = 0.75f),
                            maxLines = 1,
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(Color.White.copy(alpha = 0.12f))
                                .padding(horizontal = 5.dp, vertical = 1.dp),
                        )
                    }
                }
            }
            Spacer(Modifier.width(12.dp))
            Row(
                modifier = Modifier
                    .height(44.dp)
                    .clip(CircleShape)
                    .background(Color(0xD9121212))
                    .border(0.75.dp, Color.White.copy(alpha = 0.12f), CircleShape),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CapsuleTopButton(onClick = onToggleLock) {
                    Icon(Icons.Rounded.Lock, contentDescription = "Lock screen", tint = Color.White, modifier = Modifier.size(18.dp))
                }
                CapsuleHairlineDivider()
                CapsuleTopButton(onClick = onCycleAspect) {
                    Icon(Icons.Rounded.AspectRatio, contentDescription = "Aspect ratio", tint = Color.White, modifier = Modifier.size(18.dp))
                }
                CapsuleHairlineDivider()
                CapsuleTopButton(onClick = onCycleSpeed) {
                    Text(
                        text = formatPlaybackSpeed(uiState.playbackSpeed),
                        style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum"),
                        color = Color.White,
                    )
                }
                CapsuleHairlineDivider()
                CapsuleTopButton(onClick = onOpenSettings) {
                    Icon(Icons.Rounded.Settings, contentDescription = "Player settings", tint = Color.White, modifier = Modifier.size(18.dp))
                }
            }
        } else {
            IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Rounded.ArrowBackIosNew, contentDescription = "Back", tint = Color.White, modifier = Modifier.size(20.dp))
            }
            Text(
                text = "EP ${uiState.episodeNumber}",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
                maxLines = 1,
                modifier = Modifier.weight(1f),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                val haptic = LocalHapticFeedback.current
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.Switch,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onToggleAutoNext()
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    PortraitAutoNextToggle(checked = uiState.autoPlayNext)
                }
                if (isPipSupported) {
                    IconButton(onClick = onEnterPip, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Rounded.PictureInPictureAlt, contentDescription = "Picture in picture", tint = Color.White, modifier = Modifier.size(20.dp))
                    }
                }
                val subsActive = uiState.activeSubtitleId != PlayerUiState.SUBTITLE_OFF_ID
                IconButton(onClick = onOpenAudioSubs, modifier = Modifier.size(48.dp)) {
                    Icon(
                        imageVector = if (subsActive) Icons.Rounded.ClosedCaption else Icons.Rounded.ClosedCaptionOff,
                        contentDescription = "Subtitles",
                        tint = if (subsActive) Color.White else Color.White.copy(alpha = 0.72f),
                        modifier = Modifier.size(21.dp),
                    )
                }
                IconButton(onClick = onOpenSettings, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Rounded.Settings, contentDescription = "Settings", tint = Color.White, modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}

@Composable
private fun PortraitAutoNextToggle(checked: Boolean) {
    val trackColor by animateColorAsState(
        targetValue = if (checked) Color.White.copy(alpha = 0.42f) else Color.White.copy(alpha = 0.22f),
        animationSpec = tween(180),
        label = "portrait_autonext_track",
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 18.dp else 0.dp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "portrait_autonext_offset",
    )
    Box(
        modifier = Modifier
            .width(36.dp)
            .height(18.dp)
            .clip(CircleShape)
            .background(trackColor),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            modifier = Modifier
                .offset(x = thumbOffset)
                .size(18.dp)
                .clip(CircleShape)
                .background(Color.White),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = if (checked) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                contentDescription = null,
                tint = Color.Black,
                modifier = Modifier.size(11.dp),
            )
        }
    }
}

@Composable
private fun CapsuleHairlineDivider() {
    Box(
        modifier = Modifier
            .width(0.75.dp)
            .height(16.dp)
            .background(Color.White.copy(alpha = 0.12f)),
    )
}

@Composable
private fun CapsuleTopButton(
    onClick: () -> Unit,
    content: @Composable BoxScope.() -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.90f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "top_capsule_scale",
    )
    Box(
        modifier = Modifier
            .defaultMinSize(minWidth = 44.dp, minHeight = 44.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clickable(interactionSource = interactionSource, indication = null, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
        content = content,
    )
}
