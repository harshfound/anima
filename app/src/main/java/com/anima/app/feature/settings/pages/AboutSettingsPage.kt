package com.anima.app.feature.settings.pages

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.anima.app.BuildConfig
import com.anima.app.core.designsystem.theme.AnimaColors
import com.anima.app.feature.settings.components.SettingsCategoryHeader
import com.anima.app.feature.settings.components.SettingsGroupCard
import com.anima.app.feature.settings.components.SettingsInsetDivider

@Composable
internal fun AboutSettingsPage() {
    Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Column {
            SettingsCategoryHeader("Application")
            SettingsGroupCard {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                    Text(
                        text = "Anima",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = AnimaColors.TextPrimary,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Version ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) · Pure OLED Cinema",
                        style = MaterialTheme.typography.bodySmall,
                        color = AnimaColors.TextMuted,
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "Ad-free anime streaming client engineered for speed, high-contrast OLED viewing, and zero-compromise fansub playback.",
                        style = MaterialTheme.typography.bodySmall,
                        color = AnimaColors.TextSecondary,
                    )
                }
            }
        }

        Column {
            SettingsCategoryHeader("Engine & Open-Source Stack")
            SettingsGroupCard {
                AboutStackRow("UI & Navigation", "Jetpack Compose · Material 3 · Navigation 3")
                SettingsInsetDivider(hasIcon = false)
                AboutStackRow("Glass & Motion", "Haze 2.2 · AGSL Liquid Glass · Spring Physics")
                SettingsInsetDivider(hasIcon = false)
                AboutStackRow("Playback & Subtitles", "AndroidX Media3 · libass ASS/SSA Engine")
                SettingsInsetDivider(hasIcon = false)
                AboutStackRow("Add-on Sandbox", "QuickJS VM Pool · OkHttp 5 / Cronet · Room")
            }
        }
    }
}

@Composable
private fun AboutStackRow(
    title: String,
    detail: String,
) {
    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
            color = AnimaColors.TextPrimary,
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = detail,
            style = MaterialTheme.typography.bodySmall,
            color = AnimaColors.TextMuted,
        )
    }
}
