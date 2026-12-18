package com.anima.app.feature.player.landscape

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBackIosNew
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.ClosedCaptionOff
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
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
import androidx.compose.foundation.layout.widthIn
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anima.app.core.designsystem.theme.AnimaColors
import com.anima.app.core.model.SkipMarker
import com.anima.app.core.playback.PlaybackProgressState
import kotlinx.coroutines.flow.StateFlow
import com.anima.app.feature.player.state.PlayerUiState

internal fun formatPlaybackSpeed(speed: Float): String {
    val rounded = (speed * 100f).toInt()
    return when {
        rounded % 100 == 0 -> "${rounded / 100}x"
        rounded % 10 == 0 -> "${rounded / 100}.${(rounded % 100) / 10}x"
        else -> "${"%.2f".format(speed)}x"
    }
}

internal fun formatActiveSourceLabel(uiState: PlayerUiState): String {
    if (uiState.isOfflinePlayback) return "Offline"
    val addonName = uiState.activeAddonName?.trim()?.takeIf { it.isNotEmpty() }
    if (addonName != null) return addonName
    val addonId = uiState.activeStream?.addonId?.trim()?.takeIf { it.isNotEmpty() }
    return addonId ?: "Server"
}

@Composable
internal fun PlayerTopBarContent(
    uiState: PlayerUiState,
    isLandscape: Boolean,
    isPipSupported: Boolean,
    onBack: () -> Unit,
    onEnterPip: () -> Unit,
    onOpenEpisodes: () -> Unit,
    onOpenAudioSubs: () -> Unit = {},
    onOpenSettings: () -> Unit,
    onToggleLock: () -> Unit = {},
    onCycleAspect: () -> Unit = {},
    onSelectSpeed: (Float) -> Unit = {},
    onToggleAutoNext: () -> Unit = {},
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (isLandscape) {
            BareTopIconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.Rounded.ArrowBackIosNew,
                    contentDescription = "Back",
                    tint = Color.White,
                    modifier = Modifier.size(20.dp),
                )
            }
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = uiState.animeTitle,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = (-0.2).sp,
                    ),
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = epSubtitle,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Normal,
                        ),
                        color = Color.White.copy(alpha = 0.65f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (!qualityBadge.isNullOrBlank()) {
                        Text(
                            text = qualityBadge,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                fontFeatureSettings = "tnum",
                            ),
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
                    .height(48.dp)
                    .clip(CircleShape)
                    .background(Color(0xD9121212))
                    .border(0.75.dp, Color.White.copy(alpha = 0.12f), CircleShape),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BareTopIconButton(onClick = onToggleLock) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = "Lock screen",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp),
                    )
                }
                CapsuleHairlineDivider()
                BareTopIconButton(onClick = onCycleAspect) {
                    Icon(
                        imageVector = Icons.Rounded.AspectRatio,
                        contentDescription = "Aspect ratio",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp),
                    )
                }
                CapsuleHairlineDivider()
                SpeedMenuButton(
                    currentSpeed = uiState.playbackSpeed,
                    onSelectSpeed = onSelectSpeed,
                )
                CapsuleHairlineDivider()
                BareTopIconButton(onClick = onOpenSettings) {
                    Icon(
                        imageVector = Icons.Rounded.Settings,
                        contentDescription = "Player settings",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        } else {
            IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                Icon(
                    imageVector = Icons.Rounded.ArrowBackIosNew,
                    contentDescription = "Back",
                    tint = Color.White,
                    modifier = Modifier.size(20.dp),
                )
            }
            Spacer(Modifier.width(2.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "EP ${uiState.episodeNumber}",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                    maxLines = 1,
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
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
                        Icon(
                            imageVector = Icons.Rounded.PictureInPictureAlt,
                            contentDescription = "Picture in picture",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp),
                        )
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
                    Icon(
                        imageVector = Icons.Rounded.Settings,
                        contentDescription = "Settings",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp),
                    )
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
private fun BareTopIconButton(
    onClick: () -> Unit,
    content: @Composable BoxScope.() -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.90f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "top_icon_scale",
    )
    Box(
        modifier = Modifier
            .size(48.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clickable(interactionSource = interactionSource, indication = null, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
        content = content,
    )
}

@Composable
private fun BareTopTextButton(
    text: String,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.90f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "top_text_scale",
    )
    Box(
        modifier = Modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clickable(interactionSource = interactionSource, indication = null, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium.copy(
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                fontFeatureSettings = "tnum",
            ),
            color = Color.White,
        )
    }
}

@Composable
private fun SpeedMenuButton(
    currentSpeed: Float,
    onSelectSpeed: (Float) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        BareTopTextButton(
            text = formatPlaybackSpeed(currentSpeed),
            onClick = { expanded = true },
        )
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f).forEach { speed ->
                DropdownMenuItem(
                    text = {
                        Text(
                            text = formatPlaybackSpeed(speed) + if (kotlin.math.abs(speed - currentSpeed) < 0.01f) "  ✓" else "",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    },
                    onClick = {
                        expanded = false
                        onSelectSpeed(speed)
                    },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                )
            }
        }
    }
}

@Composable
internal fun LandscapeTimestampLockup(
    progressFlow: StateFlow<PlaybackProgressState>,
    fontSize: TextUnit = 13.sp,
    secondaryAlpha: Float = 0.55f,
) {
    val progress by progressFlow.collectAsStateWithLifecycle()
    val currentText = formatPlaybackTime(progress.positionMs)
    val totalText = formatPlaybackTime(progress.durationMs)
    Text(
        text = buildAnnotatedString {
            withStyle(SpanStyle(color = Color.White, fontWeight = FontWeight.SemiBold)) {
                append(currentText)
            }
            withStyle(SpanStyle(color = Color.White.copy(alpha = secondaryAlpha), fontWeight = FontWeight.Normal)) {
                append(" / $totalText")
            }
        },
        style = MaterialTheme.typography.labelMedium.copy(
            fontSize = fontSize,
            fontFeatureSettings = "tnum",
        ),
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
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            LandscapeTimestampLockup(progressFlow = progressFlow)

            Row(
                modifier = Modifier
                    .height(48.dp)
                    .clip(CircleShape)
                    .background(Color(0xE0141414))
                    .border(0.75.dp, Color.White.copy(alpha = 0.12f), CircleShape)
                    .clickable(role = Role.Button, onClick = onOpenServers)
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF34D399)),
                )
                Text(
                    text = sourceLabel,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                    ),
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

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier
                    .height(48.dp)
                    .clip(CircleShape)
                    .background(Color(0xE0141414))
                    .border(0.75.dp, Color.White.copy(alpha = 0.12f), CircleShape)
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                BottomControlButton(
                    icon = Icons.Rounded.VideoLibrary,
                    label = "Episodes",
                    onClick = onOpenEpisodes,
                )
                Box(
                    modifier = Modifier
                        .width(0.75.dp)
                        .height(16.dp)
                        .background(Color.White.copy(alpha = 0.12f)),
                )
                BottomControlButton(
                    icon = Icons.Rounded.ClosedCaption,
                    label = "Audio & Subs",
                    onClick = onOpenAudioSubs,
                )
            }

            val nextAlpha = if (hasNextEpisode) 1f else 0.35f
            Row(
                modifier = Modifier
                    .height(48.dp)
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
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                    color = Color.White.copy(alpha = nextAlpha),
                    maxLines = 1,
                )
            }
        }
    }
}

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
    onCancelAutoNext: () -> Unit = {},
) {
    val haptic = LocalHapticFeedback.current
    val pillHeight = 48.dp
    val progress by progressFlow.collectAsStateWithLifecycle()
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
            val isAutoSkip = when (activeSkip.kind) {
                com.anima.app.core.model.SkipKind.INTRO,
                com.anima.app.core.model.SkipKind.MIXED_INTRO ->
                    uiState.autoSkipIntro && uiState.episodeNumber > 1
                com.anima.app.core.model.SkipKind.OUTRO,
                com.anima.app.core.model.SkipKind.MIXED_OUTRO -> uiState.autoSkipOutro
                else -> false
            }
            val countdownProgress = remember(activeSkip) { Animatable(0f) }
            LaunchedEffect(activeSkip, isAutoSkip) {
                if (isAutoSkip) {
                    countdownProgress.snapTo(0f)
                    countdownProgress.animateTo(1f, animationSpec = tween(2_500, easing = LinearEasing))
                }
            }

            Box(
                modifier = Modifier
                    .height(pillHeight)
                    .graphicsLayer { scaleX = pressScale; scaleY = pressScale }
                    .shadow(6.dp, CircleShape, clip = false)
                    .clip(CircleShape)
                    .background(Color(0xEB141414))
                    .border(1.dp, Color.White.copy(alpha = 0.26f), CircleShape)
                    .clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        role = Role.Button,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSkipActive()
                        },
                    ),
            ) {
                if (isAutoSkip) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(countdownProgress.value)
                            .background(Color.White.copy(alpha = 0.18f)),
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxHeight()
                        .padding(horizontal = if (isLandscape) 14.dp else 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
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
                    if (isAutoSkip) {
                        Text(
                            text = "Cancel",
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontSize = labelSize,
                                fontWeight = FontWeight.Bold,
                            ),
                            color = Color.White.copy(alpha = 0.85f),
                            modifier = Modifier
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .clickable(role = Role.Button, onClick = onDismissActiveSkip)
                                .padding(horizontal = 6.dp, vertical = 14.dp),
                        )
                    }
                }
            }
            Spacer(Modifier.width(8.dp))
        } else if (showFallback85s && uiState.skipMarkers.isEmpty() && uiState.activeStream != null && progress.positionMs < 120_000L) {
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
            autoPlayEnabled = uiState.autoPlayNext && !uiState.autoNextCancelled,
            onPlayNext = onPlayNextEpisode,
            onCancelAutoNext = onCancelAutoNext,
        )
    }
}

@Composable
internal fun UpNextCountdownPill(
    progressFlow: StateFlow<PlaybackProgressState>,
    hasNextEpisode: Boolean,
    nextEpisodeNumber: Int,
    autoPlayEnabled: Boolean = true,
    onPlayNext: () -> Unit,
    onCancelAutoNext: () -> Unit = {},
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
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(Color(0xE6141418))
            .border(0.75.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(999.dp))
            .padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = if (autoPlayEnabled) "Ep $nextEpisodeNumber in ${sec}s" else "Next: Ep $nextEpisodeNumber",
            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum", fontWeight = FontWeight.SemiBold),
            color = AnimaColors.TextPrimary,
        )
        Box(
            modifier = Modifier
                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(AnimaColors.PrimaryAccent)
                .clickable(role = Role.Button, onClick = onPlayNext)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center,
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
        if (autoPlayEnabled) {
            Text(
                text = "Cancel",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = Color.White.copy(alpha = 0.85f),
                modifier = Modifier
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .clickable(role = Role.Button, onClick = onCancelAutoNext)
                    .padding(horizontal = 8.dp, vertical = 14.dp),
            )
        }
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
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "transport_press_scale",
    )

    Box(
        modifier = Modifier
            .size(touchSize)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
        content = content,
    )
}

@Composable
private fun BottomControlButton(
    icon: ImageVector,
    label: String,
    enabled: Boolean = true,
    maxLabelWidth: Dp = Dp.Unspecified,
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
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = Color.White.copy(alpha = alpha),
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
            ),
            color = Color.White.copy(alpha = alpha),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = if (maxLabelWidth != Dp.Unspecified) Modifier.widthIn(max = maxLabelWidth) else Modifier,
        )
    }
}
