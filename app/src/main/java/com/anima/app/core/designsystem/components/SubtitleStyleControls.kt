package com.anima.app.core.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.anima.app.core.designsystem.theme.AnimaColors
import com.anima.app.core.model.AssOverrideMode

@Composable
internal fun AssOverrideSelector(
    selectedMode: AssOverrideMode,
    onModeSelected: (AssOverrideMode) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        EditorSectionLabel(title = "ASS / SSA Style Mode", trailing = selectedMode.displayName)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            AssOverrideMode.entries.forEach { mode ->
                val selected = selectedMode == mode
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) AnimaColors.PrimaryAccent else AnimaColors.SurfaceHigh)
                        .border(
                            width = 0.75.dp,
                            color = if (selected) Color.Transparent else AnimaColors.HairlineBorder,
                            shape = RoundedCornerShape(10.dp),
                        )
                        .clickable { onModeSelected(mode) }
                        .padding(horizontal = 6.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = mode.displayName,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (selected) AnimaColors.OnPrimary else AnimaColors.TextPrimary,
                        maxLines = 1,
                    )
                }
            }
        }
        Text(
            text = selectedMode.description,
            style = MaterialTheme.typography.bodySmall,
            color = AnimaColors.TextSecondary,
        )
    }
}

@Composable
internal fun EditorSectionLabel(title: String, trailing: String? = null) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = title, style = MaterialTheme.typography.labelLarge, color = AnimaColors.TextPrimary)
        if (!trailing.isNullOrBlank()) {
            Text(text = trailing, style = MaterialTheme.typography.labelSmall, color = AnimaColors.TextSecondary)
        }
    }
}

@Composable
internal fun SliderControlRow(
    label: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = label, style = MaterialTheme.typography.bodyMedium, color = AnimaColors.TextPrimary)
            Text(
                text = valueText,
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                color = AnimaColors.TextSecondary,
            )
        }
        Slider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onValueChange,
            valueRange = valueRange,
            colors = SliderDefaults.colors(
                thumbColor = AnimaColors.PrimaryAccent,
                activeTrackColor = AnimaColors.PrimaryAccent,
                inactiveTrackColor = AnimaColors.SurfaceHigh,
            ),
        )
    }
}

@Composable
internal fun StyleSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            color = AnimaColors.TextPrimary,
            modifier = Modifier.weight(1f),
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = AnimaColors.OnPrimary,
                checkedTrackColor = AnimaColors.PrimaryAccent,
                uncheckedThumbColor = AnimaColors.TextSecondary,
                uncheckedTrackColor = AnimaColors.SurfaceHigh,
            ),
        )
    }
}
