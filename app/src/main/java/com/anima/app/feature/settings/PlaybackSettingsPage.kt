package com.anima.app.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import com.anima.app.core.datastore.UserPreferences
import com.anima.app.core.model.AudioCategory

@Composable
internal fun PlaybackSettingsPage(
    preferences: UserPreferences,
    onPreferredCategoryChange: (AudioCategory) -> Unit,
    onPreferredQualityChange: (String) -> Unit,
    onDoubleTapSeekChange: (Int) -> Unit,
    onAutoPlayNextChange: (Boolean) -> Unit,
    onAutoSkipIntroChange: (Boolean) -> Unit,
    onAutoSkipOutroChange: (Boolean) -> Unit,
) {
    var showAudioSheet by remember { mutableStateOf(false) }
    var showQualitySheet by remember { mutableStateOf(false) }
    var showSeekSheet by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Column {
            SettingsCategoryHeader("Stream Defaults")
            SettingsGroupCard {
                SettingsValueRow(
                    title = "Default Audio",
                    subtitle = "Preferred audio track when starting an episode",
                    valueText = if (preferences.preferredCategory == AudioCategory.DUB) "Dub" else "Sub",
                    onClick = { showAudioSheet = true },
                )
                SettingsInsetDivider(hasIcon = false)
                SettingsValueRow(
                    title = "Preferred Quality",
                    subtitle = "Target resolution when multiple sources exist. Higher uses more data.",
                    valueText = preferences.preferredQuality,
                    onClick = { showQualitySheet = true },
                )
                SettingsInsetDivider(hasIcon = false)
                SettingsValueRow(
                    title = "Double-Tap Seek Step",
                    subtitle = "Jump duration when double-tapping left or right",
                    valueText = "${preferences.doubleTapSeekSeconds}s",
                    onClick = { showSeekSheet = true },
                )
            }
        }

        Column {
            SettingsCategoryHeader("Automation & Skip")
            SettingsGroupCard {
                SettingsSwitchRow(
                    title = "Auto-Play Next Episode",
                    subtitle = "Start the next episode automatically when playback ends. You can cancel in the player.",
                    checked = preferences.autoPlayNext,
                    onCheckedChange = onAutoPlayNextChange,
                )
                SettingsInsetDivider(hasIcon = false)
                SettingsSwitchRow(
                    title = "Auto-Skip Intro",
                    subtitle = "Skip opening themes automatically using AniSkip. Off shows a Skip button instead.",
                    checked = preferences.autoSkipIntro,
                    onCheckedChange = onAutoSkipIntroChange,
                )
                SettingsInsetDivider(hasIcon = false)
                SettingsSwitchRow(
                    title = "Auto-Skip Outro",
                    subtitle = "Skip ending credits automatically using AniSkip",
                    checked = preferences.autoSkipOutro,
                    onCheckedChange = onAutoSkipOutroChange,
                )
            }
        }
    }

    if (showAudioSheet) {
        SettingsOptionSheet(
            title = "Default Audio",
            options = listOf(
                SettingsOption(AudioCategory.SUB, "Subtitled (Sub)", "Original Japanese audio with subtitles"),
                SettingsOption(AudioCategory.DUB, "Dubbed (Dub)", "Localized audio track when available"),
            ),
            selectedValue = preferences.preferredCategory,
            onSelect = onPreferredCategoryChange,
            onDismiss = { showAudioSheet = false },
        )
    }

    if (showQualitySheet) {
        SettingsOptionSheet(
            title = "Preferred Quality",
            options = listOf(
                SettingsOption("4K", "4K (2160p)", "Highest data use"),
                SettingsOption("1080p", "Full HD (1080p)", "Higher data use"),
                SettingsOption("720p", "HD (720p)", "Lower data use"),
                SettingsOption("Auto", "Auto", "Select best available automatically"),
            ),
            selectedValue = preferences.preferredQuality,
            onSelect = onPreferredQualityChange,
            onDismiss = { showQualitySheet = false },
        )
    }

    if (showSeekSheet) {
        SettingsOptionSheet(
            title = "Double-Tap Seek Step",
            options = listOf(
                SettingsOption(5, "5 seconds", "Precision scene scrubbing"),
                SettingsOption(10, "10 seconds", "Standard anime player jump"),
                SettingsOption(15, "15 seconds", "Quick forward/backward skip"),
                SettingsOption(30, "30 seconds", "Fast recap & OP/ED skip"),
            ),
            selectedValue = preferences.doubleTapSeekSeconds,
            onSelect = onDoubleTapSeekChange,
            onDismiss = { showSeekSheet = false },
        )
    }
}
