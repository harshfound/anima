package com.anima.app.feature.player.landscape

import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Brightness6
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.anima.app.core.playback.PlaybackProgressState
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong

private enum class DragAxis { NONE, HORIZONTAL, BRIGHTNESS, VOLUME }

@Composable
internal fun PlayerGestureOverlay(
    isLandscape: Boolean,
    isScreenLocked: Boolean,
    progressFlow: StateFlow<PlaybackProgressState>,
    brightnessFraction: Float,
    audioLevel: Float,
    is2xSpeedActive: Boolean,
    statusBanner: String?,
    statusBannerActionLabel: String? = null,
    onBannerAction: () -> Unit = {},
    onSingleTap: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekBy: (Long) -> Unit,
    onSeekTo: (Long) -> Unit,
    on2xSpeedHold: (Boolean) -> Unit,
    onBrightnessChange: (Float) -> Unit,
    onAudioLevelChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val edgeDeadZonePx = with(density) { 24.dp.toPx() }
    val verticalDeadZonePx = with(density) { if (isLandscape) 28.dp.toPx() else 12.dp.toPx() }

    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    var doubleTapAccumSec by remember { mutableIntStateOf(0) }
    var doubleTapSide by remember { mutableIntStateOf(0) }
    var doubleTapResetJob by remember { mutableStateOf<Job?>(null) }

    var hudBrightnessVisible by remember { mutableStateOf(false) }
    var hudBrightnessValue by remember { mutableFloatStateOf(brightnessFraction) }
    var hudVolumeVisible by remember { mutableStateOf(false) }
    var hudVolumeValue by remember { mutableFloatStateOf(audioLevel) }
    var hudScrubVisible by remember { mutableStateOf(false) }
    var hudScrubTargetMs by remember { mutableLongStateOf(0L) }
    var hudScrubDeltaMs by remember { mutableLongStateOf(0L) }

    LaunchedEffect(brightnessFraction) { if (!hudBrightnessVisible) hudBrightnessValue = brightnessFraction }
    LaunchedEffect(audioLevel) { if (!hudVolumeVisible) hudVolumeValue = audioLevel }

    val currentLocked by rememberUpdatedState(isScreenLocked)
    val currentLandscape by rememberUpdatedState(isLandscape)
    val currentBrightness by rememberUpdatedState(brightnessFraction)
    val currentAudio by rememberUpdatedState(audioLevel)
    val currentOnSingleTap by rememberUpdatedState(onSingleTap)
    val currentOnPlayPause by rememberUpdatedState(onTogglePlayPause)
    val currentOnSeekBy by rememberUpdatedState(onSeekBy)
    val currentOnSeekTo by rememberUpdatedState(onSeekTo)
    val currentOn2x by rememberUpdatedState(on2xSpeedHold)
    val currentOnBrightness by rememberUpdatedState(onBrightnessChange)
    val currentOnAudio by rememberUpdatedState(onAudioLevelChange)

    fun triggerSeekPulse(side: Int) {
        doubleTapAccumSec = if (doubleTapSide == side) doubleTapAccumSec + 10 else 10
        doubleTapSide = side
        currentOnSeekBy(side * 10_000L)
        doubleTapResetJob?.cancel()
        doubleTapResetJob = scope.launch {
            delay(850L)
            doubleTapAccumSec = 0
            doubleTapSide = 0
        }
    }

    var singleTapJob by remember { mutableStateOf<Job?>(null) }
    var lastTapUpElapsed by remember { mutableLongStateOf(0L) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { canvasSize = it }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val w = canvasSize.width.toFloat().coerceAtLeast(1f)
                    val h = canvasSize.height.toFloat().coerceAtLeast(1f)
                    val startX = down.position.x
                    val startY = down.position.y

                    if (startX < edgeDeadZonePx || startX > (w - edgeDeadZonePx) ||
                        startY < verticalDeadZonePx || startY > (h - verticalDeadZonePx)
                    ) {
                        return@awaitEachGesture
                    }

                    val touchSlop = viewConfiguration.touchSlop
                    var axis = DragAxis.NONE
                    var holding2x = false
                    var dragStartBrightness = currentBrightness
                    var dragStartAudio = currentAudio
                    val scrubSnapshot = progressFlow.value
                    val scrubStartPosMs = scrubSnapshot.positionMs
                    val scrubDurationMs = scrubSnapshot.durationMs

                    val longPressJob = if (!currentLocked) {
                        scope.launch {
                            delay(340L)
                            if (axis == DragAxis.NONE) {
                                holding2x = true
                                singleTapJob?.cancel()
                                currentOn2x(true)
                            }
                        }
                    } else {
                        null
                    }

                    var lastX = startX
                    var lastY: Float
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Main)
                        val change = event.changes.firstOrNull { it.id == down.id } ?: event.changes.firstOrNull()
                        if (change == null || change.changedToUpIgnoreConsumed() || !change.pressed) break
                        lastX = change.position.x
                        lastY = change.position.y
                        val dxTotal = lastX - startX
                        val dyTotal = lastY - startY

                        if (!currentLocked && !holding2x && axis == DragAxis.NONE &&
                            (abs(dxTotal) > touchSlop || abs(dyTotal) > touchSlop)
                        ) {
                            longPressJob?.cancel()
                            axis = when {
                                abs(dxTotal) > abs(dyTotal) * 1.25f -> {
                                    if (scrubDurationMs > 0L) {
                                        hudScrubVisible = true
                                        hudScrubTargetMs = scrubStartPosMs
                                        hudScrubDeltaMs = 0L
                                    }
                                    DragAxis.HORIZONTAL
                                }
                                startX < w * 0.5f && currentLandscape -> {
                                    dragStartBrightness = currentBrightness
                                    hudBrightnessValue = dragStartBrightness
                                    hudBrightnessVisible = true
                                    DragAxis.BRIGHTNESS
                                }
                                startX >= w * 0.5f -> {
                                    dragStartAudio = currentAudio
                                    hudVolumeValue = dragStartAudio
                                    hudVolumeVisible = true
                                    DragAxis.VOLUME
                                }
                                else -> DragAxis.NONE
                            }
                        }

                        when (axis) {
                            DragAxis.HORIZONTAL -> {
                                change.consume()
                                if (scrubDurationMs > 0L) {
                                    val deltaMs = ((dxTotal / w) * 90_000f).roundToLong()
                                    val target = (scrubStartPosMs + deltaMs).coerceIn(0L, scrubDurationMs)
                                    hudScrubTargetMs = target
                                    hudScrubDeltaMs = target - scrubStartPosMs
                                }
                            }
                            DragAxis.BRIGHTNESS -> {
                                change.consume()
                                val nextB = (dragStartBrightness + (-dyTotal / (h * 0.72f))).coerceIn(0.02f, 1.0f)
                                hudBrightnessValue = nextB
                                currentOnBrightness(nextB)
                            }
                            DragAxis.VOLUME -> {
                                change.consume()
                                val nextA = (dragStartAudio + (-dyTotal / (h * 0.72f)) * 1.5f).coerceIn(0.0f, 1.5f)
                                hudVolumeValue = nextA
                                currentOnAudio(nextA)
                            }
                            DragAxis.NONE -> Unit
                        }
                    }

                    longPressJob?.cancel()
                    if (holding2x) {
                        currentOn2x(false)
                        return@awaitEachGesture
                    }

                    when (axis) {
                        DragAxis.HORIZONTAL -> {
                            hudScrubVisible = false
                            if (scrubDurationMs > 0L && abs(hudScrubDeltaMs) >= 400L) currentOnSeekTo(hudScrubTargetMs)
                        }
                        DragAxis.BRIGHTNESS -> hudBrightnessVisible = false
                        DragAxis.VOLUME -> hudVolumeVisible = false
                        DragAxis.NONE -> {
                            val now = SystemClock.elapsedRealtime()
                            if ((now - lastTapUpElapsed) <= 250L && !currentLocked) {
                                singleTapJob?.cancel()
                                lastTapUpElapsed = 0L
                                when {
                                    lastX < w * 0.35f -> triggerSeekPulse(-1)
                                    lastX > w * 0.65f -> triggerSeekPulse(1)
                                    else -> currentOnPlayPause()
                                }
                            } else {
                                lastTapUpElapsed = now
                                singleTapJob?.cancel()
                                singleTapJob = scope.launch {
                                    delay(if (currentLocked) 0L else 255L)
                                    currentOnSingleTap()
                                }
                            }
                        }
                    }
                }
            },
    ) {
        if (doubleTapSide == -1 && doubleTapAccumSec > 0) {
            SeekPulseIndicator(
                label = "-${doubleTapAccumSec}s",
                icon = Icons.Rounded.Replay10,
                modifier = Modifier.align(Alignment.CenterStart).padding(start = 36.dp),
            )
        }
        if (doubleTapSide == 1 && doubleTapAccumSec > 0) {
            SeekPulseIndicator(
                label = "+${doubleTapAccumSec}s",
                icon = Icons.Rounded.Forward10,
                modifier = Modifier.align(Alignment.CenterEnd).padding(end = 36.dp),
            )
        }
        AnimatedVisibility(
            visible = is2xSpeedActive,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 18.dp),
        ) { HudStatusPill(text = "2.0x >>", emphasized = true) }

        AnimatedVisibility(
            visible = !is2xSpeedActive && !statusBanner.isNullOrBlank(),
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 18.dp),
        ) { HudStatusPill(text = statusBanner.orEmpty(), emphasized = false, actionLabel = statusBannerActionLabel, onAction = onBannerAction) }

        AnimatedVisibility(
            visible = hudBrightnessVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.CenterStart).padding(start = 28.dp),
        ) {
            VerticalMeterHud(
                icon = Icons.Rounded.Brightness6,
                fraction = hudBrightnessValue.coerceIn(0f, 1f),
                label = "${(hudBrightnessValue * 100f).roundToInt()}%",
            )
        }
        AnimatedVisibility(
            visible = hudVolumeVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.CenterEnd).padding(end = 28.dp),
        ) {
            VerticalMeterHud(
                icon = Icons.AutoMirrored.Rounded.VolumeUp,
                fraction = (hudVolumeValue / 1.5f).coerceIn(0f, 1f),
                label = "${(hudVolumeValue * 100f).roundToInt()}%",
            )
        }
        AnimatedVisibility(
            visible = hudScrubVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.Center),
        ) {
            ScrubPreviewHud(progressFlow = progressFlow, targetMs = hudScrubTargetMs, deltaMs = hudScrubDeltaMs)
        }
    }
}
