package com.anima.app.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import com.anima.app.R
import com.anima.app.core.download.OfflineDownloadHelper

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
                    iconRes = R.drawable.ic_download,
                )
                SettingsInsetDivider()
                SettingsActionRow(
                    title = "Clear All Downloads",
                    subtitle = "Downloaded: ${OfflineDownloadHelper.formatBytes(state.downloadedBytes)}",
                    isDestructive = state.downloadedBytes > 0L,
                    iconRes = R.drawable.ic_delete,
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
                    iconRes = R.drawable.ic_refresh,
                    onClick = onClearCache,
                )
                SettingsInsetDivider()
                SettingsActionRow(
                    title = "Clear Watch History",
                    subtitle = "Reset Continue Watching progress across all titles",
                    isDestructive = true,
                    iconRes = R.drawable.ic_history,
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
                    iconRes = R.drawable.ic_share,
                    onClick = onExportBackup,
                )
                SettingsInsetDivider()
                SettingsActionRow(
                    title = "Import Backup",
                    subtitle = "Restore library, history, preferences & repos from .json",
                    iconRes = R.drawable.ic_plus,
                    onClick = onImportBackup,
                )
            }
        }
    }
}
