package com.anima.app.feature.settings.pages

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import com.anima.app.core.datastore.UserPreferences
import com.anima.app.core.designsystem.components.DualToneSubtitlePreview
import com.anima.app.core.model.AssOverrideMode
import com.anima.app.core.model.SubtitleColorOption
import com.anima.app.core.model.SubtitleFontOption
import com.anima.app.core.model.SubtitleStyleConfig
import com.anima.app.feature.settings.components.SettingsCategoryHeader
import com.anima.app.feature.settings.components.SettingsGroupCard
import com.anima.app.feature.settings.components.SettingsInsetDivider
import com.anima.app.feature.settings.components.SettingsOption
import com.anima.app.feature.settings.components.SettingsOptionSheet
import com.anima.app.feature.settings.components.SettingsStepperRow
import com.anima.app.feature.settings.components.SettingsSwitchRow
import com.anima.app.feature.settings.components.SettingsValueRow
import java.util.Locale
import kotlin.math.roundToInt

internal val SubtitleLanguageOptions = listOf(
    SettingsOption("en", "English"),
    SettingsOption("ja", "Japanese"),
    SettingsOption("es", "Spanish"),
    SettingsOption("pt", "Portuguese"),
    SettingsOption("fr", "French"),
    SettingsOption("de", "German"),
    SettingsOption("ar", "Arabic"),
    SettingsOption("id", "Indonesian"),
    SettingsOption("ko", "Korean"),
)

internal fun subtitleLanguageLabel(code: String): String =
    SubtitleLanguageOptions.firstOrNull { it.value.equals(code, ignoreCase = true) }?.title
        ?: code.uppercase(Locale.US)

@Composable
internal fun SubtitleSettingsPage(
    preferences: UserPreferences,
    onPreferredSubtitleLangChange: (String) -> Unit,
    onSubtitleFontSizeChange: (Float) -> Unit,
    onSubtitleStyleChange: (SubtitleStyleConfig) -> Unit,
    onPreferLibassChange: (Boolean) -> Unit,
) {
    var showLanguageSheet by remember { mutableStateOf(false) }
    var showFontSheet by remember { mutableStateOf(false) }
    var showColorSheet by remember { mutableStateOf(false) }
    var showAssOverrideSheet by remember { mutableStateOf(false) }

    val style = preferences.subtitleStyle
    val baseSizeInt = preferences.subtitleFontSizeSp.roundToInt().coerceIn(12, 26)
    val scalePercent = (style.fontScale * 100f).roundToInt().coerceIn(75, 150)
    val bgPercent = (style.backgroundOpacity * 100f).roundToInt().coerceIn(0, 75)

    Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Column {
            SettingsCategoryHeader("Live Preview")
            DualToneSubtitlePreview(style = style)
        }

        Column {
            SettingsCategoryHeader("Language & Engine")
            SettingsGroupCard {
                SettingsValueRow(
                    title = "Preferred Subtitle Language",
                    subtitle = "Default track selected when available",
                    valueText = subtitleLanguageLabel(preferences.preferredSubtitleLang),
                    onClick = { showLanguageSheet = true },
                )
                SettingsInsetDivider(hasIcon = false)
                SettingsSwitchRow(
                    title = "Styled ASS / SSA Engine",
                    subtitle = "Render original fansub fonts, signs & positioning",
                    checked = preferences.preferLibassSubtitles,
                    onCheckedChange = onPreferLibassChange,
                )
                SettingsInsetDivider(hasIcon = false)
                SettingsSwitchRow(
                    title = "Subtitles on Dub",
                    subtitle = "Keep signs & songs subtitles active on dubbed audio",
                    checked = style.subtitlesOnDub,
                    onCheckedChange = { onSubtitleStyleChange(style.copy(subtitlesOnDub = it)) },
                )
            }
        }

        Column {
            SettingsCategoryHeader("Typography & Styling")
            SettingsGroupCard {
                SettingsValueRow(
                    title = "Font Family",
                    subtitle = style.font.tagline,
                    valueText = style.font.displayName,
                    onClick = { showFontSheet = true },
                )
                SettingsInsetDivider(hasIcon = false)
                SettingsValueRow(
                    title = "Text Color",
                    valueText = style.color.displayName,
                    onClick = { showColorSheet = true },
                )
                SettingsInsetDivider(hasIcon = false)
                SettingsStepperRow(
                    title = "Base Font Size",
                    valueText = "$baseSizeInt sp",
                    canDecrease = baseSizeInt > 12,
                    canIncrease = baseSizeInt < 26,
                    onDecrease = { onSubtitleFontSizeChange((baseSizeInt - 2).coerceAtLeast(12).toFloat()) },
                    onIncrease = { onSubtitleFontSizeChange((baseSizeInt + 2).coerceAtMost(26).toFloat()) },
                )
                SettingsInsetDivider(hasIcon = false)
                SettingsStepperRow(
                    title = "Font Scale",
                    valueText = "$scalePercent%",
                    canDecrease = style.fontScale > 0.76f,
                    canIncrease = style.fontScale < 1.49f,
                    onDecrease = {
                        onSubtitleStyleChange(style.copy(fontScale = (style.fontScale - 0.1f).coerceIn(0.75f, 1.5f)))
                    },
                    onIncrease = {
                        onSubtitleStyleChange(style.copy(fontScale = (style.fontScale + 0.1f).coerceIn(0.75f, 1.5f)))
                    },
                )
                SettingsInsetDivider(hasIcon = false)
                SettingsStepperRow(
                    title = "Outline Width",
                    valueText = "${String.format(Locale.US, "%.1f", style.outlineWidthPx)} px",
                    canDecrease = style.outlineWidthPx > 0.1f,
                    canIncrease = style.outlineWidthPx < 3.9f,
                    onDecrease = {
                        onSubtitleStyleChange(style.copy(outlineWidthPx = (style.outlineWidthPx - 0.5f).coerceIn(0f, 4f)))
                    },
                    onIncrease = {
                        onSubtitleStyleChange(style.copy(outlineWidthPx = (style.outlineWidthPx + 0.5f).coerceIn(0f, 4f)))
                    },
                )
                SettingsInsetDivider(hasIcon = false)
                SettingsStepperRow(
                    title = "Background Box",
                    valueText = "$bgPercent%",
                    canDecrease = bgPercent > 0,
                    canIncrease = bgPercent < 75,
                    onDecrease = {
                        onSubtitleStyleChange(style.copy(backgroundOpacity = (style.backgroundOpacity - 0.15f).coerceIn(0f, 0.75f)))
                    },
                    onIncrease = {
                        onSubtitleStyleChange(style.copy(backgroundOpacity = (style.backgroundOpacity + 0.15f).coerceIn(0f, 0.75f)))
                    },
                )
                SettingsInsetDivider(hasIcon = false)
                SettingsStepperRow(
                    title = "Bottom Margin",
                    valueText = "${style.bottomMarginDp} dp",
                    canDecrease = style.bottomMarginDp > 8,
                    canIncrease = style.bottomMarginDp < 64,
                    onDecrease = {
                        onSubtitleStyleChange(style.copy(bottomMarginDp = (style.bottomMarginDp - 4).coerceIn(8, 64)))
                    },
                    onIncrease = {
                        onSubtitleStyleChange(style.copy(bottomMarginDp = (style.bottomMarginDp + 4).coerceIn(8, 64)))
                    },
                )
                SettingsInsetDivider(hasIcon = false)
                SettingsSwitchRow(
                    title = "Drop Shadow",
                    subtitle = "Soft shadow behind subtitle text for bright scenes",
                    checked = style.dropShadowEnabled,
                    onCheckedChange = { onSubtitleStyleChange(style.copy(dropShadowEnabled = it)) },
                )
                SettingsInsetDivider(hasIcon = false)
                SettingsValueRow(
                    title = "ASS Override Mode",
                    subtitle = "How custom styles apply to ASS/SSA tracks",
                    valueText = style.assOverrideMode.displayName,
                    onClick = { showAssOverrideSheet = true },
                )
            }
        }
    }

    if (showLanguageSheet) {
        SettingsOptionSheet(
            title = "Preferred Subtitle Language",
            options = SubtitleLanguageOptions,
            selectedValue = preferences.preferredSubtitleLang.lowercase(Locale.US),
            onSelect = onPreferredSubtitleLangChange,
            onDismiss = { showLanguageSheet = false },
        )
    }

    if (showFontSheet) {
        SettingsOptionSheet(
            title = "Subtitle Font",
            options = SubtitleFontOption.entries.map { SettingsOption(it, it.displayName, it.tagline) },
            selectedValue = style.font,
            onSelect = { onSubtitleStyleChange(style.copy(font = it)) },
            onDismiss = { showFontSheet = false },
        )
    }

    if (showColorSheet) {
        SettingsOptionSheet(
            title = "Subtitle Color",
            options = SubtitleColorOption.entries.map { SettingsOption(it, it.displayName) },
            selectedValue = style.color,
            onSelect = { onSubtitleStyleChange(style.copy(color = it)) },
            onDismiss = { showColorSheet = false },
        )
    }

    if (showAssOverrideSheet) {
        SettingsOptionSheet(
            title = "ASS Override Mode",
            options = AssOverrideMode.entries.map { SettingsOption(it, it.displayName) },
            selectedValue = style.assOverrideMode,
            onSelect = { onSubtitleStyleChange(style.copy(assOverrideMode = it)) },
            onDismiss = { showAssOverrideSheet = false },
        )
    }
}
