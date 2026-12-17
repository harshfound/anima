package com.anima.app.navigation

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.anima.app.R
import com.anima.app.core.datastore.NavBarStyle
import com.anima.app.core.designsystem.theme.AnimaColors
import com.anima.app.navigation.glass.GlassBarSurface
import com.anima.app.navigation.jelly.AnimaNavItem
import com.anima.app.navigation.jelly.JellyMotion
import com.anima.app.navigation.jelly.JellyTabRow
import com.anima.app.navigation.jelly.JellyTabTargets
import com.anima.app.navigation.jelly.drawJellyGlow
import com.anima.app.navigation.jelly.drawJellyPill
import com.anima.app.navigation.jelly.jellyPillPath
import com.anima.app.navigation.jelly.jellyTabLabelHeight
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeEffect
import kotlin.math.abs
import kotlin.math.max

private data class TopLevelDestination(
    val route: AnimaRoute,
    @param:StringRes val labelRes: Int,
    @param:DrawableRes val iconRes: Int,
    @param:DrawableRes val selectedIconRes: Int,
)

private val topLevelDestinations = listOf(
    TopLevelDestination(AnimaRoute.Home, R.string.nav_home, R.drawable.ic_home, R.drawable.ic_home_filled),
    TopLevelDestination(AnimaRoute.Schedule, R.string.nav_schedule, R.drawable.ic_calendar, R.drawable.ic_calendar_filled),
    TopLevelDestination(AnimaRoute.Search, R.string.nav_search, R.drawable.ic_search, R.drawable.ic_search_filled),
    TopLevelDestination(AnimaRoute.Library, R.string.nav_library, R.drawable.ic_bookmark, R.drawable.ic_bookmark_filled),
    TopLevelDestination(AnimaRoute.Settings, R.string.nav_settings, R.drawable.ic_settings, R.drawable.ic_settings_filled),
)

/**
 * Scroll-aware state for the floating navigation bar.
 * Tracks scroll direction and exposes a label visibility fraction (1 = expanded, 0 = collapsed).
 */
@Stable
class AnimaNavBarScrollState {
    var labelVisibility by mutableFloatStateOf(1f)
        private set

    private var accumulatedDelta = 0f

    fun expand() {
        labelVisibility = 1f
        accumulatedDelta = 0f
    }

    fun collapse() {
        labelVisibility = 0f
        accumulatedDelta = 0f
    }

    val nestedScrollConnection: NestedScrollConnection = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            val deltaY = available.y
            if (deltaY == 0f) return Offset.Zero

            accumulatedDelta += deltaY

            if (accumulatedDelta < -SCROLL_THRESHOLD && labelVisibility != 0f) {
                labelVisibility = 0f
                accumulatedDelta = 0f
            } else if (accumulatedDelta > SCROLL_THRESHOLD && labelVisibility != 1f) {
                labelVisibility = 1f
                accumulatedDelta = 0f
            }

            if (deltaY < 0f && accumulatedDelta > 0f) accumulatedDelta = deltaY
            if (deltaY > 0f && accumulatedDelta < 0f) accumulatedDelta = deltaY

            return Offset.Zero
        }
    }

    companion object {
        private const val SCROLL_THRESHOLD = 36f
    }
}

@Composable
fun rememberAnimaNavBarScrollState(): AnimaNavBarScrollState =
    remember { AnimaNavBarScrollState() }

/**
 * Dual-mode navigation bar supporting Floating Liquid Glass + Jelly Pill and Docked OLED Glass + Jelly Pill.
 */
@Composable
fun AnimaBottomBar(
    currentRoute: AnimaRoute,
    navBarStyle: NavBarStyle,
    hazeState: HazeState?,
    onSelectRoute: (AnimaRoute) -> Unit,
    modifier: Modifier = Modifier,
    scrollState: AnimaNavBarScrollState? = null,
    glowEnabled: Boolean = true,
) {
    val items = topLevelDestinations.map { dest ->
        AnimaNavItem(
            label = stringResource(dest.labelRes),
            selected = currentRoute == dest.route,
            iconRes = dest.iconRes,
            selectedIconRes = dest.selectedIconRes,
            onClick = { onSelectRoute(dest.route) },
        )
    }

    when (navBarStyle) {
        NavBarStyle.ADAPTIVE -> FloatingJellyBottomBar(
            items = items,
            hazeState = hazeState,
            targetLabelVisibility = scrollState?.labelVisibility ?: 1f,
            glowEnabled = glowEnabled,
            modifier = modifier,
        )
        NavBarStyle.EXPANDED -> FloatingJellyBottomBar(
            items = items,
            hazeState = hazeState,
            targetLabelVisibility = 1f,
            glowEnabled = glowEnabled,
            modifier = modifier,
        )
        NavBarStyle.COMPACT -> FloatingJellyBottomBar(
            items = items,
            hazeState = hazeState,
            targetLabelVisibility = 0f,
            glowEnabled = glowEnabled,
            modifier = modifier,
        )
        NavBarStyle.DOCKED -> DockedJellyBottomBar(
            items = items,
            hazeState = hazeState,
            modifier = modifier,
        )
    }
}

@Composable
private fun FloatingJellyBottomBar(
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

    LaunchedEffect(visualSelectedIndex, items.size) {
        motion.select(visualSelectedIndex)
    }
    LaunchedEffect(motion.running) {
        if (!motion.running) return@LaunchedEffect
        var previous = withFrameNanos { it }
        while (motion.running) {
            withFrameNanos { now ->
                motion.advance((now - previous) / 1_000_000_000.0)
                previous = now
            }
        }
    }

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

@Composable
private fun DockedJellyBottomBar(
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

    LaunchedEffect(visualSelectedIndex, items.size) {
        motion.select(visualSelectedIndex)
    }
    LaunchedEffect(motion.running) {
        if (!motion.running) return@LaunchedEffect
        var previous = withFrameNanos { it }
        while (motion.running) {
            withFrameNanos { now ->
                motion.advance((now - previous) / 1_000_000_000.0)
                previous = now
            }
        }
    }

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

internal fun visualNavIndex(logicalIndex: Int, count: Int, isRtl: Boolean): Int =
    if (logicalIndex in 0 until count && isRtl) count - 1 - logicalIndex else logicalIndex

internal fun logicalNavIndex(visualIndex: Int, count: Int, isRtl: Boolean): Int =
    if (visualIndex in 0 until count && isRtl) count - 1 - visualIndex else visualIndex

private suspend fun PointerInputScope.detectJellyTabGestures(
    motion: JellyMotion,
    density: Float,
    currentItems: () -> List<AnimaNavItem>,
    isRtl: () -> Boolean,
    onTabHovered: () -> Unit,
    onTabCommitted: () -> Unit,
) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        motion.begin(down.position.x / density, down.position.y / density)
        var claimed = false
        var finished = false
        try {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                if (!motion.dragging) {
                    finished = true
                    break
                }
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (event.changes.count { it.pressed } > 1) break
                val delta = change.position - down.position
                if (max(abs(delta.x), abs(delta.y)) > viewConfiguration.touchSlop) claimed = true
                if (claimed) change.consume()
                awaitPointerEvent(PointerEventPass.Main)
                if (!motion.dragging) {
                    finished = true
                    break
                }
                if (change.isConsumed && !claimed) break
                val crossed = motion.drag(delta.x / density, delta.y / density)
                if (crossed) onTabHovered()
                if (!change.pressed) {
                    val visualIndex = motion.finish()
                    val items = currentItems()
                    val logicalIndex = logicalNavIndex(visualIndex, items.size, isRtl())
                    finished = true
                    onTabCommitted()
                    items.getOrNull(logicalIndex)?.onClick?.invoke()
                    change.consume()
                    break
                }
            }
        } finally {
            if (!finished) {
                val items = currentItems()
                val selectedIndex = items.indexOfFirst { it.selected }
                motion.cancel(visualNavIndex(selectedIndex, items.size, isRtl()))
            }
        }
    }
}
