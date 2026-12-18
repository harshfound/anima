package com.anima.app.navigation.bar

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.res.stringResource
import com.anima.app.R
import com.anima.app.core.datastore.NavBarStyle
import com.anima.app.core.designsystem.components.AnimaIcons
import com.anima.app.navigation.AnimaRoute
import com.anima.app.navigation.bar.jelly.AnimaNavItem
import com.anima.app.navigation.bar.jelly.JellyMotion
import dev.chrisbanes.haze.HazeState
import kotlin.math.abs
import kotlin.math.max

private data class TopLevelDestination(
    val route: AnimaRoute,
    @param:StringRes val labelRes: Int,
    @param:DrawableRes val iconRes: Int,
    @param:DrawableRes val selectedIconRes: Int,
)

private val topLevelDestinations = listOf(
    TopLevelDestination(AnimaRoute.Home, R.string.nav_home, AnimaIcons.Home, AnimaIcons.HomeFilled),
    TopLevelDestination(AnimaRoute.Schedule, R.string.nav_schedule, AnimaIcons.Calendar, AnimaIcons.CalendarFilled),
    TopLevelDestination(AnimaRoute.Search, R.string.nav_search, AnimaIcons.Search, AnimaIcons.SearchFilled),
    TopLevelDestination(AnimaRoute.Library, R.string.nav_library, AnimaIcons.Bookmark, AnimaIcons.BookmarkFilled),
    TopLevelDestination(AnimaRoute.Settings, R.string.nav_settings, AnimaIcons.Settings, AnimaIcons.SettingsFilled),
)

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

internal fun visualNavIndex(logicalIndex: Int, count: Int, isRtl: Boolean): Int =
    if (logicalIndex in 0 until count && isRtl) count - 1 - logicalIndex else logicalIndex

internal fun logicalNavIndex(visualIndex: Int, count: Int, isRtl: Boolean): Int =
    if (visualIndex in 0 until count && isRtl) count - 1 - visualIndex else visualIndex

@Composable
internal fun JellyFrameAdvanceEffect(
    motion: JellyMotion,
    visualSelectedIndex: Int,
    itemCount: Int,
) {
    LaunchedEffect(visualSelectedIndex, itemCount) {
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
}

internal suspend fun PointerInputScope.detectJellyTabGestures(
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
