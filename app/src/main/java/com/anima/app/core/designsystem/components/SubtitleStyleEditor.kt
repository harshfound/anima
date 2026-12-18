package com.anima.app.core.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anima.app.core.designsystem.theme.AnimaColors
import com.anima.app.core.model.SubtitleColorOption
import com.anima.app.core.model.SubtitleFontOption
import com.anima.app.core.model.SubtitleStyleConfig
import com.anima.app.core.subtitle.SubtitleFontResources
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Shared MPV / Crunchyroll-grade subtitle customization editor used identically in
 * Settings -> Subtitles and the in-player Audio & Subs -> Style side drawer.
 */
@Composable
fun SubtitleStyleEditor(
    style: SubtitleStyleConfig,
    onStyleChange: (SubtitleStyleConfig) -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(if (compact) 12.dp else 16.dp),
    ) {
        DualToneSubtitlePreview(style = style, compact = compact)

        EditorSectionLabel(title = "Font", trailing = style.font.tagline)
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(horizontal = 2.dp),
        ) {
            items(items = SubtitleFontOption.entries, key = { it.wireValue }) { fontOption ->
                val selected = style.font == fontOption
                Box(
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) AnimaColors.PrimaryAccent else AnimaColors.SurfaceHigh)
                        .border(
                            width = 0.75.dp,
                            color = if (selected) Color.Transparent else AnimaColors.HairlineBorder,
                            shape = RoundedCornerShape(10.dp),
                        )
                        .clickable { onStyleChange(style.copy(font = fontOption)) }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = fontOption.displayName,
                        fontFamily = SubtitleFontResources.fontFamilyFor(fontOption),
                        fontWeight = SubtitleFontResources.fontWeightFor(fontOption),
                        fontSize = 13.sp,
                        color = if (selected) AnimaColors.OnPrimary else AnimaColors.TextPrimary,
                    )
                }
            }
        }

        EditorSectionLabel(title = "Color", trailing = style.color.displayName)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SubtitleColorOption.entries.forEach { colorOption ->
                val selected = style.color == colorOption
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) AnimaColors.SurfacePressed else AnimaColors.SurfaceHigh)
                        .border(
                            width = if (selected) 1.dp else 0.75.dp,
                            color = if (selected) AnimaColors.PrimaryAccent else AnimaColors.HairlineBorder,
                            shape = RoundedCornerShape(10.dp),
                        )
                        .clickable { onStyleChange(style.copy(color = colorOption)) }
                        .padding(horizontal = 10.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(SubtitleFontResources.composeColorFor(colorOption))
                            .border(0.75.dp, Color.Black.copy(alpha = 0.45f), CircleShape),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = colorOption.displayName.substringBefore(' '),
                        style = MaterialTheme.typography.labelMedium,
                        color = AnimaColors.TextPrimary,
                    )
                }
            }
        }

        SliderControlRow(
            label = "Scale",
            valueText = "${(style.fontScale * 100f).roundToInt()}%",
            value = style.fontScale,
            valueRange = 0.75f..1.5f,
            onValueChange = { onStyleChange(style.copy(fontScale = it)) },
        )

        SliderControlRow(
            label = "Outline",
            valueText = "%.1fpx".format(Locale.US, style.outlineWidthPx),
            value = style.outlineWidthPx,
            valueRange = 0f..4f,
            onValueChange = { onStyleChange(style.copy(outlineWidthPx = it)) },
        )

        SliderControlRow(
            label = "Background Box",
            valueText = "${(style.backgroundOpacity * 100f).roundToInt()}%",
            value = style.backgroundOpacity,
            valueRange = 0f..0.75f,
            onValueChange = { onStyleChange(style.copy(backgroundOpacity = it)) },
        )

        SliderControlRow(
            label = "Bottom Margin",
            valueText = "${style.bottomMarginDp}dp",
            value = style.bottomMarginDp.toFloat(),
            valueRange = 8f..64f,
            onValueChange = { onStyleChange(style.copy(bottomMarginDp = it.roundToInt())) },
        )

        StyleSwitchRow(
            title = "Drop Shadow",
            checked = style.dropShadowEnabled,
            onCheckedChange = { onStyleChange(style.copy(dropShadowEnabled = it)) },
        )

        StyleSwitchRow(
            title = "Subs on Dub (Signs & Dialogue)",
            checked = style.subtitlesOnDub,
            onCheckedChange = { onStyleChange(style.copy(subtitlesOnDub = it)) },
        )

        AssOverrideSelector(
            selectedMode = style.assOverrideMode,
            onModeSelected = { onStyleChange(style.copy(assOverrideMode = it)) },
        )
    }
}
