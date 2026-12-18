package com.anima.app.feature.settings.pages

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import com.anima.app.BuildConfig
import com.anima.app.core.designsystem.components.AnimaIcons
import com.anima.app.feature.settings.SettingsUiState
import com.anima.app.feature.settings.components.SettingsActionRow
import com.anima.app.feature.settings.components.SettingsCategoryHeader
import com.anima.app.feature.settings.components.SettingsGroupCard
import com.anima.app.feature.settings.components.SettingsInsetDivider
import com.anima.app.feature.settings.components.SettingsNavRow

@Composable
internal fun MetadataSettingsPage(
    state: SettingsUiState,
    onNavigateToExtensions: () -> Unit,
    onOpenTmdbDialog: () -> Unit,
    onRefreshDubInfo: () -> Unit,
) {
    val configuredKey = state.preferences.tmdbApiKey.trim()
    val tmdbSubtitle = when {
        configuredKey.isNotEmpty() ->
            "Configured (${if (configuredKey.startsWith("eyJ")) "v4 Read Token" else "v3 API Key"})"
        BuildConfig.TMDB_API_KEY.isNotBlank() -> "Using bundled TMDB key (tap to override)"
        else -> "Not set — using AniZip + Metahub fallback"
    }

    Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Column {
            SettingsCategoryHeader("Add-on Ecosystem")
            SettingsGroupCard {
                SettingsNavRow(
                    title = "Extensions & Repositories",
                    subtitle = "${state.activeExtensionCount} of ${state.totalExtensionCount} active · ${state.externalExtensionCount} external",
                    iconRes = AnimaIcons.Server,
                    onClick = onNavigateToExtensions,
                )
            }
        }

        Column {
            SettingsCategoryHeader("Artwork & Dub Catalogs")
            SettingsGroupCard {
                SettingsActionRow(
                    title = "TMDB API Key (Optional)",
                    subtitle = tmdbSubtitle,
                    iconRes = AnimaIcons.Star,
                    onClick = onOpenTmdbDialog,
                )
                SettingsInsetDivider()
                SettingsActionRow(
                    title = "Refresh DubInfo Cache",
                    subtitle = state.dubCatalogSummary,
                    iconRes = AnimaIcons.Refresh,
                    onClick = onRefreshDubInfo,
                )
            }
        }
    }
}
