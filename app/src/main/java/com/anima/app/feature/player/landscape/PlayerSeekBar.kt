package com.anima.app.feature.player.landscape

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anima.app.core.designsystem.theme.AnimaColors
import com.anima.app.core.model.SkipKind
import com.anima.app.core.model.SkipMarker
import com.anima.app.core.playback.PlaybackProgressState
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.roundToInt
import kotlin.math.roundToLong

private val SeekBarGold = Color(0xFFE5B84B)
private val ScrubPillBg = Color(0xFF141414)

internal fun formatPlaybackTime(ms: Long): String {
    val totalSeconds = (ms.coerceAtLeast(0L) / 1000L)
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) "%d:%02d:%02d".format(hours, minutes, seconds) else "%02d:%02d".format(minutes, seconds)
}

private fun SkipMarker.segmentTag(): String = when (kind) {
    SkipKind.INTRO, SkipKind.MIXED_INTRO -> "Intro"
    SkipKind.OUTRO, SkipKind.MIXED_OUTRO -> "Outro"
    SkipKind.RECAP -> "Recap"
}

private fun findSkipMarkerAt(ms: Long, skipMarkers: List<SkipMarker>): SkipMarker? =
    skipMarkers.firstOrNull { ms in it.startMs..it.endMs }

@Composable
internal fun PlayerSeekBar(
    progressFlow: StateFlow<PlaybackProgressState>,
    skipMarkers: List<SkipMarker>,
    onScrubActiveChanged: (Boolean, Long) -> Unit,
    onSeekCommit: (Long) -> Unit,
    modifier: Modifier = Modifier,
    showTimestamps: Boolean = true,
    touchZoneHeight: Dp = 44.dp,
    idleTrackHeight: Dp = 2.5.dp,
    activeTrackHeight: Dp = 5.5.dp,
    idleThumbDiameter: Dp = 10.dp,
    activeThumbDiameter: Dp = 15.dp,
    alignTrackToBottom: Boolean = false,
) {
    val progress by progressFlow.collectAsStateWithLifecycle()
    val durationMs = progress.durationMs.coerceAtLeast(0L)
    val currentOnScrubChanged by rememberUpdatedState(onScrubActiveChanged)
    val currentOnSeekCommit by rememberUpdatedState(onSeekCommit)
    val currentSkipMarkers by rememberUpdatedState(skipMarkers)
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current

    var isDragging by remember { mutableStateOf(false) }
    var dragPositionMs by remember { mutableLongStateOf(0L) }
    var lastHoveredMarker by remember { mutableStateOf<SkipMarker?>(null) }
    var barWidthPx by remember { mutableIntStateOf(0) }
    var barHeightPx by remember { mutableIntStateOf(0) }
    var pillWidthPx by remember { mutableIntStateOf(0) }
    var pillHeightPx by remember { mutableIntStateOf(0) }

    val displayedPos = if (isDragging) dragPositionMs else progress.positionMs
    val trackHeightDp by animateDpAsState(
        targetValue = if (isDragging) activeTrackHeight else idleTrackHeight,
        animationSpec = tween(140),
        label = "seekbar_track_height",
    )
    val thumbDiameterDp by animateDpAsState(
        targetValue = if (isDragging) activeThumbDiameter else idleThumbDiameter,
        animationSpec = tween(140),
        label = "seekbar_thumb_diameter",
    )

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(touchZoneHeight)
                .onSizeChanged {
                    barWidthPx = it.width
                    barHeightPx = it.height
                }
                .pointerInput(durationMs) {
                    fun offsetToMs(x: Float): Long {
                        if (durationMs <= 0L || size.width <= 0) return 0L
                        return ((x / size.width.toFloat()).coerceIn(0f, 1f) * durationMs.toFloat()).roundToLong()
                    }
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        if (durationMs <= 0L) return@awaitEachGesture
                        down.consume()
                        isDragging = true
                        val startTarget = offsetToMs(down.position.x)
                        dragPositionMs = startTarget
                        lastHoveredMarker = findSkipMarkerAt(startTarget, currentSkipMarkers)
                        currentOnScrubChanged(true, startTarget)
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Main)
                            val change = event.changes.firstOrNull { it.id == down.id } ?: event.changes.firstOrNull()
                            if (change == null || change.changedToUpIgnoreConsumed() || !change.pressed) {
                                change?.consume()
                                break
                            }
                            change.consume()
                            val target = offsetToMs(change.position.x)
                            dragPositionMs = target
                            val hovered = findSkipMarkerAt(target, currentSkipMarkers)
                            if (hovered != lastHoveredMarker) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                lastHoveredMarker = hovered
                            }
                            currentOnScrubChanged(true, target)
                        }
                        isDragging = false
                        lastHoveredMarker = null
                        currentOnScrubChanged(false, dragPositionMs)
                        currentOnSeekCommit(dragPositionMs)
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            if (isDragging && durationMs > 0L) {
                val activeMarker = findSkipMarkerAt(dragPositionMs, skipMarkers)
                val playedFrac = (dragPositionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                val thumbRadiusPx = with(density) { (thumbDiameterDp / 2f).toPx() }
                val gapPx = with(density) { 14.dp.toPx() }
                val thumbX = (barWidthPx.toFloat() * playedFrac)
                    .coerceIn(thumbRadiusPx, (barWidthPx.toFloat() - thumbRadiusPx).coerceAtLeast(thumbRadiusPx))
                val pillX = (thumbX - pillWidthPx / 2f)
                    .roundToInt()
                    .coerceIn(0, (barWidthPx - pillWidthPx).coerceAtLeast(0))
                val trackCenterY = if (alignTrackToBottom) barHeightPx.toFloat() else barHeightPx / 2f
                val pillY = (trackCenterY - thumbRadiusPx - gapPx - pillHeightPx).roundToInt()

                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .offset { IntOffset(pillX, pillY) }
                        .onSizeChanged {
                            pillWidthPx = it.width
                            pillHeightPx = it.height
                        }
                        .clip(RoundedCornerShape(8.dp))
                        .background(ScrubPillBg)
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = formatPlaybackTime(dragPositionMs),
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFeatureSettings = "tnum",
                        ),
                        color = Color.White,
                    )
                    if (activeMarker != null) {
                        Text(
                            text = activeMarker.segmentTag(),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = SeekBarGold,
                        )
                    }
                }
            }

            Canvas(modifier = Modifier.fillMaxSize()) {
                val trackHeightPx = trackHeightDp.toPx()
                val centerY = if (alignTrackToBottom) size.height else size.height / 2f
                val trackTop = centerY - trackHeightPx / 2f
                val radius = if (alignTrackToBottom) CornerRadius.Zero else CornerRadius(trackHeightPx / 2f, trackHeightPx / 2f)

                drawRoundRect(
                    color = Color.White.copy(alpha = 0.20f),
                    topLeft = Offset(0f, trackTop),
                    size = Size(size.width, trackHeightPx),
                    cornerRadius = radius,
                )

                if (durationMs > 0L) {
                    val durF = durationMs.toFloat()
                    val bufFrac = (progress.bufferedPositionMs.toFloat() / durF).coerceIn(0f, 1f)
                    if (bufFrac > 0f) {
                        drawRoundRect(
                            color = Color.White.copy(alpha = 0.40f),
                            topLeft = Offset(0f, trackTop),
                            size = Size(size.width * bufFrac, trackHeightPx),
                            cornerRadius = radius,
                        )
                    }

                    skipMarkers.forEach { marker ->
                        val startFrac = (marker.startMs.toFloat() / durF).coerceIn(0f, 1f)
                        val endFrac = (marker.endMs.toFloat() / durF).coerceIn(startFrac, 1f)
                        val widthPx = ((endFrac - startFrac) * size.width).coerceAtLeast(3.dp.toPx())
                        drawRoundRect(
                            color = SeekBarGold,
                            topLeft = Offset(startFrac * size.width, trackTop),
                            size = Size(widthPx, trackHeightPx),
                            cornerRadius = radius,
                        )
                    }

                    val playedFrac = (displayedPos.toFloat() / durF).coerceIn(0f, 1f)
                    val playedW = (size.width * playedFrac).coerceAtLeast(0f)
                    if (playedW > 0f) {
                        drawRoundRect(
                            color = Color.White,
                            topLeft = Offset(0f, trackTop),
                            size = Size(playedW, trackHeightPx),
                            cornerRadius = radius,
                        )
                    }

                    val thumbRadius = (thumbDiameterDp / 2f).toPx()
                    val thumbX = playedW.coerceIn(thumbRadius, (size.width - thumbRadius).coerceAtLeast(thumbRadius))
                    if (isDragging) {
                        drawCircle(
                            color = Color.White.copy(alpha = 0.22f),
                            radius = thumbRadius + 5.dp.toPx(),
                            center = Offset(thumbX, centerY),
                        )
                    }
                    drawCircle(color = Color.White, radius = thumbRadius, center = Offset(thumbX, centerY))
                }
            }
        }

        if (showTimestamps) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = formatPlaybackTime(displayedPos),
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum", fontWeight = FontWeight.Medium),
                    color = AnimaColors.TextPrimary,
                )
                Text(
                    text = formatPlaybackTime(durationMs),
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = AnimaColors.TextSecondary,
                )
            }
        }
    }
}

@Composable
internal fun PortraitAmbientProgressLine(
    progressFlow: StateFlow<PlaybackProgressState>,
    skipMarkers: List<SkipMarker>,
    modifier: Modifier = Modifier,
) {
    val progress by progressFlow.collectAsStateWithLifecycle()
    val durationMs = progress.durationMs.coerceAtLeast(0L)

    Canvas(modifier = modifier.fillMaxWidth().height(2.dp)) {
        drawRect(
            color = Color.White.copy(alpha = 0.18f),
            size = size,
        )
        if (durationMs > 0L) {
            val durF = durationMs.toFloat()
            skipMarkers.forEach { marker ->
                val startFrac = (marker.startMs.toFloat() / durF).coerceIn(0f, 1f)
                val endFrac = (marker.endMs.toFloat() / durF).coerceIn(startFrac, 1f)
                val widthPx = ((endFrac - startFrac) * size.width).coerceAtLeast(2.dp.toPx())
                drawRect(
                    color = SeekBarGold,
                    topLeft = Offset(startFrac * size.width, 0f),
                    size = Size(widthPx, size.height),
                )
            }
            val playedFrac = (progress.positionMs.toFloat() / durF).coerceIn(0f, 1f)
            val playedW = (size.width * playedFrac).coerceAtLeast(0f)
            if (playedW > 0f) {
                drawRect(
                    color = Color.White.copy(alpha = 0.80f),
                    size = Size(playedW, size.height),
                )
            }
        }
    }
}
