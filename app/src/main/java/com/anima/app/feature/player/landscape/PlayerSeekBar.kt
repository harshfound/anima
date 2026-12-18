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
import androidx.compose.ui.graphics.drawscope.DrawScope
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
import com.anima.app.core.common.Formatters
import com.anima.app.core.designsystem.theme.AnimaColors
import com.anima.app.core.model.SkipKind
import com.anima.app.core.model.SkipMarker
import com.anima.app.core.playback.PlaybackProgressState
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.roundToInt
import kotlin.math.roundToLong

private val SeekBarGold = Color(0xFFE5B84B)
private val ScrubPillBg = Color(0xFF141414)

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
    val currentDurationMs by rememberUpdatedState(durationMs)
    val currentOnScrubChanged by rememberUpdatedState(onScrubActiveChanged)
    val currentOnSeekCommit by rememberUpdatedState(onSeekCommit)
    val currentSkipMarkers by rememberUpdatedState(skipMarkers)
    val haptic = LocalHapticFeedback.current

    var isDragging by remember { mutableStateOf(false) }
    var dragPositionMs by remember { mutableLongStateOf(0L) }
    var lastHoveredMarker by remember { mutableStateOf<SkipMarker?>(null) }
    var barWidthPx by remember { mutableIntStateOf(0) }
    var barHeightPx by remember { mutableIntStateOf(0) }

    val displayedPos = if (isDragging) dragPositionMs else progress.positionMs
    val trackHeightDp by animateDpAsState(if (isDragging) activeTrackHeight else idleTrackHeight, tween(140), label = "seek_track_h")
    val thumbDiameterDp by animateDpAsState(if (isDragging) activeThumbDiameter else idleThumbDiameter, tween(140), label = "seek_thumb_d")

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(touchZoneHeight)
                .onSizeChanged { barWidthPx = it.width; barHeightPx = it.height }
                .pointerInput(Unit) {
                    fun offsetToMs(x: Float): Long {
                        val dur = currentDurationMs
                        if (dur <= 0L || size.width <= 0) return 0L
                        return ((x / size.width.toFloat()).coerceIn(0f, 1f) * dur.toFloat()).roundToLong()
                    }
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        if (currentDurationMs <= 0L) return@awaitEachGesture
                        down.consume()
                        isDragging = true
                        var committed = false
                        val startTarget = offsetToMs(down.position.x)
                        dragPositionMs = startTarget
                        lastHoveredMarker = findSkipMarkerAt(startTarget, currentSkipMarkers)
                        currentOnScrubChanged(true, startTarget)
                        try {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Main)
                                val change = event.changes.firstOrNull { it.id == down.id } ?: event.changes.firstOrNull()
                                if (change == null || change.changedToUpIgnoreConsumed() || !change.pressed) {
                                    change?.consume()
                                    committed = true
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
                        } finally {
                            isDragging = false
                            lastHoveredMarker = null
                            currentOnScrubChanged(false, dragPositionMs)
                            if (committed) currentOnSeekCommit(dragPositionMs)
                        }
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            if (isDragging && durationMs > 0L) {
                ScrubPreviewMarkerPill(
                    dragPositionMs = dragPositionMs,
                    durationMs = durationMs,
                    activeMarker = findSkipMarkerAt(dragPositionMs, skipMarkers),
                    barWidthPx = barWidthPx,
                    barHeightPx = barHeightPx,
                    thumbDiameterDp = thumbDiameterDp,
                    alignTrackToBottom = alignTrackToBottom,
                    modifier = Modifier.align(Alignment.TopStart),
                )
            }
            SeekBarTrackCanvas(
                durationMs = durationMs, bufferedPositionMs = progress.bufferedPositionMs, displayedPositionMs = displayedPos,
                skipMarkers = skipMarkers, trackHeightDp = trackHeightDp, thumbDiameterDp = thumbDiameterDp,
                isDragging = isDragging, alignTrackToBottom = alignTrackToBottom,
            )
        }

        if (showTimestamps) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(Formatters.formatPlaybackTime(displayedPos), style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum", fontWeight = FontWeight.Medium), color = AnimaColors.TextPrimary)
                Text(Formatters.formatPlaybackTime(durationMs), style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"), color = AnimaColors.TextSecondary)
            }
        }
    }
}

@Composable
private fun ScrubPreviewMarkerPill(
    dragPositionMs: Long,
    durationMs: Long,
    activeMarker: SkipMarker?,
    barWidthPx: Int,
    barHeightPx: Int,
    thumbDiameterDp: Dp,
    alignTrackToBottom: Boolean,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    var pillWidthPx by remember { mutableIntStateOf(0) }
    var pillHeightPx by remember { mutableIntStateOf(0) }
    val playedFrac = (dragPositionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    val thumbRadiusPx = with(density) { (thumbDiameterDp / 2f).toPx() }
    val thumbX = (barWidthPx.toFloat() * playedFrac).coerceIn(thumbRadiusPx, (barWidthPx.toFloat() - thumbRadiusPx).coerceAtLeast(thumbRadiusPx))
    val pillX = (thumbX - pillWidthPx / 2f).roundToInt().coerceIn(0, (barWidthPx - pillWidthPx).coerceAtLeast(0))
    val trackCenterY = if (alignTrackToBottom) barHeightPx.toFloat() else barHeightPx / 2f
    val pillY = (trackCenterY - thumbRadiusPx - with(density) { 14.dp.toPx() } - pillHeightPx).roundToInt()

    Row(
        modifier = modifier
            .offset { IntOffset(pillX, pillY) }
            .onSizeChanged { pillWidthPx = it.width; pillHeightPx = it.height }
            .clip(RoundedCornerShape(8.dp))
            .background(ScrubPillBg)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(Formatters.formatPlaybackTime(dragPositionMs), style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum"), color = Color.White)
        if (activeMarker != null) {
            Text(activeMarker.segmentTag(), style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold), color = SeekBarGold)
        }
    }
}

@Composable
private fun SeekBarTrackCanvas(
    durationMs: Long,
    bufferedPositionMs: Long,
    displayedPositionMs: Long,
    skipMarkers: List<SkipMarker>,
    trackHeightDp: Dp,
    thumbDiameterDp: Dp,
    isDragging: Boolean,
    alignTrackToBottom: Boolean,
) {
    Canvas(modifier = Modifier.fillMaxSize()) {
        val trackH = trackHeightDp.toPx()
        val centerY = if (alignTrackToBottom) size.height else size.height / 2f
        val trackTop = centerY - trackH / 2f
        val radius = if (alignTrackToBottom) CornerRadius.Zero else CornerRadius(trackH / 2f, trackH / 2f)

        drawRoundRect(Color.White.copy(alpha = 0.20f), Offset(0f, trackTop), Size(size.width, trackH), radius)
        if (durationMs <= 0L) return@Canvas

        val durF = durationMs.toFloat()
        val bufFrac = (bufferedPositionMs.toFloat() / durF).coerceIn(0f, 1f)
        if (bufFrac > 0f) {
            drawRoundRect(Color.White.copy(alpha = 0.40f), Offset(0f, trackTop), Size(size.width * bufFrac, trackH), radius)
        }
        drawSkipSegments(skipMarkers, durF, trackTop, trackH, radius, minWidthPx = 3.dp.toPx())
        val playedW = (size.width * (displayedPositionMs.toFloat() / durF).coerceIn(0f, 1f)).coerceAtLeast(0f)
        if (playedW > 0f) {
            drawRoundRect(Color.White, Offset(0f, trackTop), Size(playedW, trackH), radius)
        }
        val thumbRadius = (thumbDiameterDp / 2f).toPx()
        val thumbX = playedW.coerceIn(thumbRadius, (size.width - thumbRadius).coerceAtLeast(thumbRadius))
        if (isDragging) {
            drawCircle(Color.White.copy(alpha = 0.22f), thumbRadius + 5.dp.toPx(), Offset(thumbX, centerY))
        }
        drawCircle(Color.White, thumbRadius, Offset(thumbX, centerY))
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
        drawRect(color = Color.White.copy(alpha = 0.18f), size = size)
        if (durationMs <= 0L) return@Canvas
        val durF = durationMs.toFloat()
        drawSkipSegments(skipMarkers, durF, topY = 0f, heightPx = size.height, radius = CornerRadius.Zero, minWidthPx = 2.dp.toPx())
        val playedW = (size.width * (progress.positionMs.toFloat() / durF).coerceIn(0f, 1f)).coerceAtLeast(0f)
        if (playedW > 0f) drawRect(Color.White.copy(alpha = 0.80f), size = Size(playedW, size.height))
    }
}

private fun DrawScope.drawSkipSegments(
    skipMarkers: List<SkipMarker>,
    durF: Float,
    topY: Float,
    heightPx: Float,
    radius: CornerRadius,
    minWidthPx: Float,
) {
    skipMarkers.forEach { marker ->
        val startFrac = (marker.startMs.toFloat() / durF).coerceIn(0f, 1f)
        val endFrac = (marker.endMs.toFloat() / durF).coerceIn(startFrac, 1f)
        val widthPx = ((endFrac - startFrac) * size.width).coerceAtLeast(minWidthPx)
        drawRoundRect(SeekBarGold, Offset(startFrac * size.width, topY), Size(widthPx, heightPx), radius)
    }
}
