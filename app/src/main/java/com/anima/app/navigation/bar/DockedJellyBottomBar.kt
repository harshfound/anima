package com.anima.app.navigation.bar

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipPath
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
import com.anima.app.navigation.MonochromeHazeFactory
import com.anima.app.navigation.bar.jelly.AnimaNavItem
import com.anima.app.navigation.bar.jelly.JellyMotion
import com.anima.app.navigation.bar.jelly.JellyTabRow
import com.anima.app.navigation.bar.jelly.JellyTabTargets
import com.anima.app.navigation.bar.jelly.drawJellyPill
import com.anima.app.navigation.bar.jelly.jellyPillPath
import com.anima.app.navigation.bar.jelly.jellyTabLabelHeight
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeEffect

@Composable
internal fun DockedJellyBottomBar(
    items: List<AnimaNavItem>,
    hazeState: HazeState?,
    modifier: Modifier = Modifier,
) {
    if (items.isEmpty()) return
    val accentColor = AnimaColors.PrimaryAccent
    val selectedSurface = Color.White.copy(alpha = 0.10f)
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

    JellyFrameAdvanceEffect(
        motion = motion,
        visualSelectedIndex = visualSelectedIndex,
        itemCount = items.size,
    )

    val overlayColor = AnimaColors.NavDockedSurface.copy(alpha = 0.90f)
    val surfaceModifier = if (hazeState != null) {
        modifier
            .fillMaxWidth()
            .clipToBounds()
            .hazeEffect(
                factory = MonochromeHazeFactory,
                input = HazeInput.Sources(state = hazeState),
                style = overlayColor,
            )
            .background(Color.Black.copy(alpha = 0.42f))
    } else {
        modifier
            .fillMaxWidth()
            .clipToBounds()
            .background(AnimaColors.NavDockedSurface.copy(alpha = 0.96f))
    }

    Column(modifier = surfaceModifier.windowInsetsPadding(WindowInsets.navigationBars)) {
        HorizontalDivider(thickness = 0.5.dp, color = AnimaColors.HairlineBorder)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(60.dp)
                .padding(horizontal = 4.dp)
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
                    labelFraction = 1f,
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
                                glowColor = accentColor,
                            ) { drawContent() }
                        },
                ) {
                    JellyTabRow(
                        items = items,
                        labelHeight = labelHeight,
                        labelFraction = 1f,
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
