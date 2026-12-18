package com.anima.app.feature.settings.pages

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import com.anima.app.core.common.Formatters
import com.anima.app.core.designsystem.components.AnimaIcons
import com.anima.app.feature.settings.SettingsUiState
import com.anima.app.feature.settings.components.SettingsActionRow
import com.anima.app.feature.settings.components.SettingsCategoryHeader
import com.anima.app.feature.settings.components.SettingsGroupCard
import com.anima.app.feature.settings.components.SettingsInsetDivider
import com.anima.app.feature.settings.components.SettingsSwitchRow

@Composable
internal fun StorageSettingsPage(
    state: SettingsUiState,
    onWifiOnlyDownloadsChange: (Boolean) -> Unit,
    onClearAllDownloadsClick: () -> Unit,
    onClearCache: () -> Unit,
    onClearWatchHistory: () -> Unit,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Column {
            SettingsCategoryHeader("Offline Downloads")
            SettingsGroupCard {
                SettingsSwitchRow(
                    title = "Wi-Fi Only Downloads",
                    subtitle = "Pause offline episode downloads when on cellular data",
                    checked = state.preferences.wifiOnlyDownloads,
                    onCheckedChange = onWifiOnlyDownloadsChange,
                    iconRes = AnimaIcons.Download,
                )
                SettingsInsetDivider()
                SettingsActionRow(
                    title = "Clear All Downloads",
                    subtitle = "Downloaded: ${Formatters.formatBytes(state.downloadedBytes)}",
                    isDestructive = state.downloadedBytes > 0L,
                    iconRes = AnimaIcons.Delete,
                    onClick = onClearAllDownloadsClick,
                )
            }
        }

        Column {
            SettingsCategoryHeader("Caches & History")
            SettingsGroupCard {
                SettingsActionRow(
                    title = "Clear Artwork & Metadata Cache",
                    subtitle = "Remove temporary catalog artwork and metadata caches",
                    iconRes = AnimaIcons.Refresh,
                    onClick = onClearCache,
                )
                SettingsInsetDivider()
                SettingsActionRow(
                    title = "Clear Watch History",
                    subtitle = "Reset Continue Watching progress across all titles",
                    isDestructive = true,
                    iconRes = AnimaIcons.History,
                    onClick = onClearWatchHistory,
                )
            }
        }

        Column {
            SettingsCategoryHeader("Backup & Restore")
            SettingsGroupCard {
                SettingsActionRow(
                    title = "Export Backup",
                    subtitle = "Save library, history, preferences & repos to .json",
                    iconRes = AnimaIcons.Share,
                    onClick = onExportBackup,
                )
                SettingsInsetDivider()
                SettingsActionRow(
                    title = "Import Backup",
                    subtitle = "Restore library, history, preferences & repos from .json",
                    iconRes = AnimaIcons.Add,
                    onClick = onImportBackup,
                )
            }
        }
    }
}
