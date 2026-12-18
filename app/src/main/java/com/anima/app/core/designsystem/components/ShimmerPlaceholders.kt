package com.anima.app.core.designsystem.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.anima.app.core.designsystem.theme.AnimaColors
import com.anima.app.core.designsystem.theme.AnimaRadius

@Stable
private class SkeletonAnimation {
    val progress = Animatable(0f)
    var consumers by mutableIntStateOf(0)
}

private val LocalSkeletonAnimation = staticCompositionLocalOf<SkeletonAnimation?> { null }

/**
 * Provides a single shared shimmer wave ticker across the entire screen so all skeleton
 * blocks animate in horizontal sync and pause automatically when no skeleton is visible.
 */
@Composable
fun SkeletonAnimationProvider(content: @Composable () -> Unit) {
    val animation = remember { SkeletonAnimation() }
    val isActive by remember { derivedStateOf { animation.consumers > 0 } }
    if (isActive) {
        LaunchedEffect(animation) {
            animation.progress.snapTo(0f)
            animation.progress.animateTo(
                targetValue = 1f,
                animationSpec = infiniteRepeatable(tween(2200, easing = LinearEasing)),
            )
        }
    }
    CompositionLocalProvider(LocalSkeletonAnimation provides animation, content = content)
}

@Composable
private fun rememberSkeletonProgress(): State<Float> {
    val animation = LocalSkeletonAnimation.current
    if (animation != null) {
        DisposableEffect(animation) {
            animation.consumers++
            onDispose { animation.consumers-- }
        }
        return animation.progress.asState()
    }
    val transition = rememberInfiniteTransition(label = "anima_shimmer_fallback")
    return transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "shimmer_progress",
    )
}

@Composable
fun Modifier.skeleton(
    shape: Shape = AnimaRadius.Sm,
): Modifier {
    val progress = rememberSkeletonProgress()
    val base = AnimaColors.ShimmerBase
    val highlight = AnimaColors.ShimmerHighlight
    var rootWidth by remember { mutableFloatStateOf(0f) }
    var offsetX by remember { mutableFloatStateOf(0f) }

    return clip(shape)
        .onGloballyPositioned { coordinates ->
            rootWidth = coordinates.findRootCoordinates().size.width.toFloat()
            offsetX = coordinates.positionInRoot().x
        }
        .drawWithCache {
            val width = rootWidth.takeIf { it > 0f } ?: size.width
            val bandWidth = (width * 0.72f).coerceAtLeast(160f)
            val shoulder = lerp(base, highlight, 0.35f)
            val stops = arrayOf(
                0f to base,
                0.25f to shoulder,
                0.5f to highlight,
                0.75f to shoulder,
                1f to base,
            )
            onDrawBehind {
                val start = (width + bandWidth) * progress.value - bandWidth - offsetX
                drawRect(
                    Brush.linearGradient(
                        colorStops = stops,
                        start = Offset(start, 0f),
                        end = Offset(start + bandWidth, 0f),
                    ),
                )
            }
        }
}

@Composable
fun SkeletonBlock(
    modifier: Modifier = Modifier,
    width: Dp? = null,
    height: Dp,
    cornerRadius: Dp = 6.dp,
) {
    Box(
        modifier = modifier
            .then(if (width != null) Modifier.width(width) else Modifier)
            .height(height)
            .skeleton(RoundedCornerShape(cornerRadius)),
    )
}

@Composable
fun PosterCardShimmer(
    modifier: Modifier = Modifier,
    width: Dp? = 130.dp,
) {
    val cardModifier = if (width != null) modifier.width(width) else modifier.fillMaxWidth()
    Column(modifier = cardModifier) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .skeleton(AnimaRadius.Md),
        )
        Spacer(modifier = Modifier.height(8.dp))
        SkeletonBlock(modifier = Modifier.fillMaxWidth(0.84f), height = 14.dp, cornerRadius = 5.dp)
        Spacer(modifier = Modifier.height(5.dp))
        SkeletonBlock(modifier = Modifier.fillMaxWidth(0.52f), height = 11.dp, cornerRadius = 4.dp)
    }
}

@Composable
fun ContinueWatchingShimmer(
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.width(256.dp)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .skeleton(AnimaRadius.Md),
        )
    }
}

@Composable
fun HeroSpotlightShimmer(
    modifier: Modifier = Modifier,
) {
    val containerSize = LocalWindowInfo.current.containerSize
    val density = LocalDensity.current
    val isLandscape = containerSize.width > containerSize.height
    val screenHeightDp = with(density) { containerSize.height.toDp().value }
    val heroHeight = if (isLandscape) {
        (screenHeightDp * 0.76f).dp.coerceIn(380.dp, 540.dp)
    } else {
        (screenHeightDp * 0.70f).dp.coerceIn(470.dp, 600.dp)
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(heroHeight)
            .skeleton(RectangleShape),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to AnimaColors.Background.copy(alpha = 0.16f),
                        0.38f to AnimaColors.Background.copy(alpha = 0.05f),
                        0.72f to AnimaColors.Background.copy(alpha = 0.65f),
                        0.92f to AnimaColors.Background.copy(alpha = 0.96f),
                        1.0f to AnimaColors.Background,
                    ),
                ),
        )

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(start = 24.dp, end = 24.dp, bottom = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SkeletonBlock(width = 96.dp, height = 22.dp, cornerRadius = 999.dp)
            SkeletonBlock(modifier = Modifier.fillMaxWidth(0.62f), height = 42.dp, cornerRadius = 10.dp)
            SkeletonBlock(width = 196.dp, height = 13.dp, cornerRadius = 6.dp)
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SkeletonBlock(width = 148.dp, height = 48.dp, cornerRadius = 999.dp)
                SkeletonBlock(width = 112.dp, height = 48.dp, cornerRadius = 999.dp)
                Box(modifier = Modifier.size(48.dp).skeleton(CircleShape))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SkeletonBlock(width = 22.dp, height = 6.dp, cornerRadius = 999.dp)
                repeat(4) {
                    Box(modifier = Modifier.size(6.dp).skeleton(CircleShape))
                }
            }
        }
    }
}

@Composable
fun EpisodeRowShimmer(
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .width(136.dp)
                .aspectRatio(16f / 9f)
                .skeleton(AnimaRadius.Md),
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            SkeletonBlock(modifier = Modifier.fillMaxWidth(0.4f), height = 12.dp, cornerRadius = 4.dp)
            SkeletonBlock(modifier = Modifier.fillMaxWidth(0.85f), height = 15.dp, cornerRadius = 4.dp)
            SkeletonBlock(modifier = Modifier.fillMaxWidth(0.6f), height = 12.dp, cornerRadius = 4.dp)
        }
    }
}
