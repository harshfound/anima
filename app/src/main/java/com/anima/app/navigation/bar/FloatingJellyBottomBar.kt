package com.anima.app.navigation.bar

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.anima.app.core.designsystem.theme.AnimaColors
import com.anima.app.navigation.bar.glass.GlassBarSurface
import com.anima.app.navigation.bar.jelly.AnimaNavItem
import com.anima.app.navigation.bar.jelly.JellyMotion
import com.anima.app.navigation.bar.jelly.JellyTabRow
import com.anima.app.navigation.bar.jelly.JellyTabTargets
import com.anima.app.navigation.bar.jelly.drawJellyGlow
import com.anima.app.navigation.bar.jelly.drawJellyPill
import com.anima.app.navigation.bar.jelly.jellyPillPath
import com.anima.app.navigation.bar.jelly.jellyTabLabelHeight
import dev.chrisbanes.haze.HazeState

@Composable
internal fun FloatingJellyBottomBar(
    items: List<AnimaNavItem>,
    hazeState: HazeState?,
    targetLabelVisibility: Float,
    glowEnabled: Boolean,
    modifier: Modifier = Modifier,
) {
    if (items.isEmpty()) return
    val accentColor = AnimaColors.PrimaryAccent
    val selectedSurface = Color.White.copy(alpha = 0.13f)
    val glowStrength by animateFloatAsState(
        targetValue = if (glowEnabled) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.9f, stiffness = 300f),
        label = "nav_glow_strength",
    )
    val labelFraction by animateFloatAsState(
        targetValue = targetLabelVisibility,
        animationSpec = spring(dampingRatio = 0.88f, stiffness = 380f),
        label = "jelly_labels",
    )
    val layoutDirection = LocalLayoutDirection.current
    val isRtl = layoutDirection == LayoutDirection.Rtl
    val selectedIndex = items.indexOfFirst { it.selected }
    val visualSelectedIndex = visualNavIndex(selectedIndex, items.size, isRtl)
    val motion = remember(items.size, isRtl) { JellyMotion(visualSelectedIndex, items.size) }
    val currentItems by rememberUpdatedState(items)
    val currentIsRtl by rememberUpdatedState(isRtl)
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val iconSize = 21.dp
    val labelHeight = jellyTabLabelHeight(items)
    val trackHeight = maxOf(
        48.dp + 12.dp * labelFraction,
        iconSize + labelHeight * labelFraction + 16.dp,
    )
    val horizontalPadding = 58.dp - 30.dp * labelFraction

    JellyFrameAdvanceEffect(
        motion = motion,
        visualSelectedIndex = visualSelectedIndex,
        itemCount = items.size,
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(bottom = 12.dp)
            .padding(horizontal = horizontalPadding),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Box(
            modifier = Modifier
                .widthIn(max = 400.dp)
                .fillMaxWidth()
                .height(trackHeight)
                .onSizeChanged {
                    motion.resize(it.width / density.density, it.height / density.density, items.size)
                }
                .pointerInput(motion, density, items.size, isRtl) {
                    detectJellyTabGestures(
                        motion = motion,
                        density = density.density,
                        currentItems = { currentItems },
                        isRtl = { currentIsRtl },
                        onTabHovered = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        },
                        onTabCommitted = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        },
                    )
                },
        ) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .graphicsLayer {
                        val frame = motion.frame
                        scaleX = frame.trackScale
                        scaleY = frame.trackScale
                    },
            ) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .graphicsLayer {
                            val frame = motion.frame
                            transformOrigin = TransformOrigin(
                                if (size.width > 0) frame.originX * density.density / size.width else 0.5f,
                                0.5f,
                            )
                            scaleX = frame.trackScaleX
                            translationY = frame.trackOffsetY * density.density
                        },
                ) {
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .graphicsLayer { translationX = motion.frame.panelOffset * density.density },
                    ) {
                        Box(
                            Modifier
                                .matchParentSize()
                                .clip(RoundedCornerShape(50))
                                .drawWithContent {
                                    drawContent()
                                    drawJellyGlow(motion.frame, accentColor.copy(alpha = accentColor.alpha * glowStrength))
                                },
                        ) {
                            GlassBarSurface(hazeState, Modifier.matchParentSize(), glowStrength = glowStrength)
                        }
                        Box(
                            Modifier
                                .matchParentSize()
                                .drawWithContent {
                                    if (selectedIndex >= 0) {
                                        clipPath(jellyPillPath(motion.frame, items.size), ClipOp.Difference) {
                                            this@drawWithContent.drawContent()
                                        }
                                    } else {
                                        drawContent()
                                    }
                                },
                        ) {
                            JellyTabRow(
                                items = items,
                                labelHeight = labelHeight,
                                labelFraction = labelFraction,
                                motion = motion,
                                active = false,
                                iconSize = iconSize,
                                modifier = Modifier.matchParentSize(),
                            )
                        }
                        if (selectedIndex >= 0) {
                            Box(
                                Modifier
                                    .matchParentSize()
                                    .clearAndSetSemantics {}
                                    .drawWithContent {
                                        drawJellyPill(
                                            frame = motion.frame,
                                            count = items.size,
                                            surfaceColor = selectedSurface,
                                            glowColor = accentColor.copy(alpha = accentColor.alpha * glowStrength),
                                        ) { drawContent() }
                                    },
                            ) {
                                JellyTabRow(
                                    items = items,
                                    labelHeight = labelHeight,
                                    labelFraction = labelFraction,
                                    motion = motion,
                                    active = true,
                                    iconSize = iconSize,
                                    modifier = Modifier.matchParentSize(),
                                )
                            }
                        }
                        JellyTabTargets(items, motion, Modifier.matchParentSize())
                    }
                }
            }
        }
    }
}
