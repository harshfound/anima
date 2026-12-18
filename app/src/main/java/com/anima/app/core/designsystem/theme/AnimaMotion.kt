@file:OptIn(ExperimentalSharedTransitionApi::class)

package com.anima.app.core.designsystem.theme

import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.navigation3.ui.LocalNavAnimatedContentScope

val LocalSharedTransitionScope = compositionLocalOf<SharedTransitionScope?> { null }

/**
 * Closed motion scale: three durations, three genuinely distinct easings.
 * Raw `tween(N)` durations outside this file are counted by
 * `scripts/token_lint.py` and must not increase.
 */
object AnimaMotionTokens {
    const val FastMillis = 150
    const val NormalMillis = 220
    const val SlowMillis = 320

    // Legacy names kept for API compatibility; values now sit on the scale.
    const val SheetEnterMillis = SlowMillis
    const val SheetExitMillis = NormalMillis

    /** Entering / emphasized movement: fast start, long settle. */
    val EmphasizedEasing: Easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

    /** Everyday state change (Material fast-out-slow-in). */
    val StandardEasing: Easing = CubicBezierEasing(0.4f, 0f, 0.2f, 1f)

    /** Pure deceleration for elements arriving on screen. */
    val DecelerateEasing: Easing = CubicBezierEasing(0f, 0f, 0f, 1f)

    /** Duration to use when [rememberReducedMotion] is true. */
    fun reducedDuration(durationMillis: Int, reducedMotion: Boolean): Int =
        if (reducedMotion) 0 else durationMillis
}

/**
 * Connects a composable to the Navigation 3 [SharedTransitionScope] when both
 * shared-transition and nav-animated scopes are active.
 */
@Composable
fun Modifier.animaSharedElement(key: String): Modifier {
    val sharedScope = LocalSharedTransitionScope.current ?: return this
    val animatedScope = LocalNavAnimatedContentScope.current
    return with(sharedScope) {
        this@animaSharedElement.sharedElement(
            sharedContentState = rememberSharedContentState(key = key),
            animatedVisibilityScope = animatedScope,
        )
    }
}

/**
 * Tactile 0.96f spring press-scale interaction with zero layout shift and optional haptic tick.
 */
fun Modifier.animaPressScale(
    pressedScale: Float = 0.96f,
    enabled: Boolean = true,
    hapticOnTap: Boolean = false,
    onClick: () -> Unit,
): Modifier = composed {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val haptics = LocalHapticFeedback.current
    val reducedMotion = rememberReducedMotion()
    val scale by animateFloatAsState(
        targetValue = if (isPressed && enabled && !reducedMotion) pressedScale else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "anima_press_scale",
    )
    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clickable(
            interactionSource = interactionSource,
            indication = null,
            enabled = enabled,
            onClick = {
                if (hapticOnTap) {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
                onClick()
            },
        )
}

/**
 * Tactile 0.96f spring press-scale interaction supporting both tap and long-press actions.
 */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.animaCombinedPressScale(
    pressedScale: Float = 0.96f,
    enabled: Boolean = true,
    hapticOnLongPress: Boolean = true,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
): Modifier = composed {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val haptics = LocalHapticFeedback.current
    val reducedMotion = rememberReducedMotion()
    val scale by animateFloatAsState(
        targetValue = if (isPressed && enabled && !reducedMotion) pressedScale else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "anima_combined_press_scale",
    )
    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .combinedClickable(
            interactionSource = interactionSource,
            indication = null,
            enabled = enabled,
            onLongClick = onLongClick?.let { longAction ->
                {
                    if (hapticOnLongPress) {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    }
                    longAction()
                }
            },
            onClick = onClick,
        )
}
