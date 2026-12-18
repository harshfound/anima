package com.anima.app.core.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anima.app.core.designsystem.theme.AnimaColors

@Immutable
data class SegmentedOption<T>(
    val value: T,
    val label: String,
    val enabled: Boolean = true,
)

@Composable
fun AnimaFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selectedContainerColor: Color = AnimaColors.PrimaryAccent,
    unselectedContainerColor: Color = Color.White.copy(alpha = 0.08f),
    selectedContentColor: Color = AnimaColors.OnPrimary,
    unselectedContentColor: Color = AnimaColors.TextSecondary,
    selectedBorderColor: Color? = AnimaColors.PrimaryAccent,
    unselectedBorderColor: Color? = Color.White.copy(alpha = 0.16f),
    minHeight: Dp = 32.dp,
    contentPadding: PaddingValues = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
    textStyle: TextStyle = MaterialTheme.typography.labelSmall,
    leadingContent: (@Composable () -> Unit)? = null,
) {
    val borderColor = if (selected) selectedBorderColor else unselectedBorderColor
    Row(
        modifier = modifier
            .defaultMinSize(minHeight = minHeight)
            .clip(CircleShape)
            .background(if (selected) selectedContainerColor else unselectedContainerColor)
            .then(
                if (borderColor != null) {
                    Modifier.border(width = 0.6.dp, color = borderColor, shape = CircleShape)
                } else {
                    Modifier
                },
            )
            .clickable(role = Role.Tab, onClick = onClick)
            .padding(contentPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (leadingContent != null) {
            leadingContent()
        }
        Text(
            text = label,
            style = textStyle.copy(
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            ),
            color = if (selected) selectedContentColor else unselectedContentColor,
            maxLines = 1,
        )
    }
}

@Composable
fun MetaDot(
    modifier: Modifier = Modifier,
    color: Color = AnimaColors.TextMuted.copy(alpha = 0.72f),
    size: Dp = 3.dp,
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(color),
    )
}

@Composable
fun <T> AnimaSegmentedSwitch(
    options: List<SegmentedOption<T>>,
    selectedValue: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = Color(0xFF1A1A1A),
    activeSegmentColor: Color = Color(0xFF2E2E2E),
    selectedTextColor: Color = Color.White,
    unselectedTextColor: Color = Color.White.copy(alpha = 0.55f),
    disabledTextColor: Color = Color.White.copy(alpha = 0.25f),
    height: Dp = 32.dp,
    containerPadding: Dp = 2.dp,
    segmentHorizontalPadding: Dp = 10.dp,
    fontSizeSp: Float = 11f,
) {
    Row(
        modifier = modifier
            .height(height)
            .clip(CircleShape)
            .background(containerColor)
            .padding(containerPadding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        options.forEach { option ->
            val selected = option.value == selectedValue
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(if (selected) activeSegmentColor else Color.Transparent)
                    .clickable(enabled = option.enabled, role = Role.Tab) {
                        onSelect(option.value)
                    }
                    .padding(horizontal = segmentHorizontalPadding),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = option.label,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = fontSizeSp.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    ),
                    color = when {
                        selected -> selectedTextColor
                        option.enabled -> unselectedTextColor
                        else -> disabledTextColor
                    },
                    maxLines = 1,
                )
            }
        }
    }
}
