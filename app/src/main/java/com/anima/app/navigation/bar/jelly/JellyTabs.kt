package com.anima.app.navigation.bar.jelly

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anima.app.core.designsystem.theme.AnimaColors
import com.anima.app.navigation.bar.visualNavIndex

internal data class AnimaNavItem(
    val label: String,
    val selected: Boolean,
    @param:DrawableRes val iconRes: Int,
    @param:DrawableRes val selectedIconRes: Int,
    val onClick: () -> Unit,
)

private fun jellyTabLabelStyle(active: Boolean) = TextStyle(
    fontSize = 11.sp,
    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
    textAlign = TextAlign.Center,
)

@Composable
internal fun jellyTabLabelHeight(items: List<AnimaNavItem>): Dp {
    val measurer = rememberTextMeasurer(cacheSize = items.size * 2)
    val normalStyle = jellyTabLabelStyle(active = false)
    val boldStyle = jellyTabLabelStyle(active = true)
    // The pill moves over every tab, so either weight can be drawn at any position.
    val height = items.maxOf { item ->
        maxOf(
            measurer.measure(item.label, normalStyle, maxLines = 1).size.height,
            measurer.measure(item.label, boldStyle, maxLines = 1).size.height,
        )
    }
    return with(LocalDensity.current) { height.toDp() }
}

@Composable
internal fun JellyTabRow(
    items: List<AnimaNavItem>,
    labelHeight: Dp,
    labelFraction: Float,
    motion: JellyMotion,
    active: Boolean,
    iconSize: Dp,
    modifier: Modifier = Modifier,
) {
    val color = if (active) AnimaColors.PrimaryAccent else AnimaColors.TextMuted
    val labelStyle = jellyTabLabelStyle(active)
    Row(
        modifier = modifier
            .padding(4.dp)
            .clearAndSetSemantics {},
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items.forEach { item ->
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .graphicsLayer {
                        val scale = if (active) motion.frame.contentScale else 1f
                        scaleX = scale
                        scaleY = scale
                    },
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        modifier = Modifier
                            .size(iconSize)
                            .graphicsLayer {
                                translationY = (if (active) -0.75.dp.toPx() else 0.75.dp.toPx()) * labelFraction
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(if (active) item.selectedIconRes else item.iconRes),
                            contentDescription = null,
                            tint = color,
                            modifier = Modifier.size(iconSize),
                        )
                    }
                    Box(
                        modifier = Modifier
                            .height(labelHeight * labelFraction)
                            .fillMaxWidth()
                            .clipToBounds()
                            .alpha(labelFraction),
                    ) {
                        Text(
                            text = item.label,
                            color = color,
                            style = labelStyle,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .fillMaxWidth()
                                .wrapContentHeight(Alignment.Top, unbounded = true)
                                .padding(horizontal = 4.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun JellyTabTargets(
    items: List<AnimaNavItem>,
    motion: JellyMotion,
    modifier: Modifier = Modifier,
) {
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val haptics = LocalHapticFeedback.current
    Row(
        modifier = modifier
            .padding(horizontal = 4.dp)
            .selectableGroup(),
    ) {
        items.forEachIndexed { index, item ->
            val visualIndex = visualNavIndex(index, items.size, isRtl)
            val onClick = {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                motion.select(visualIndex)
                item.onClick()
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clearAndSetSemantics {
                        role = Role.Tab
                        selected = item.selected
                        contentDescription = item.label
                        onClick {
                            onClick()
                            true
                        }
                    },
            )
        }
    }
}
