package com.anima.app.feature.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.anima.app.core.datastore.DetailsBackgroundMode
import com.anima.app.core.datastore.NavBarStyle
import com.anima.app.core.model.AudioCategory
import com.anima.app.core.model.SubtitleStyleConfig
import com.anima.app.feature.settings.components.ClearDownloadsConfirmDialog
import com.anima.app.feature.settings.components.SettingsOption
import com.anima.app.feature.settings.components.SettingsOptionSheet
import com.anima.app.feature.settings.components.SettingsSubPageHeader
import com.anima.app.feature.settings.components.TmdbApiKeyDialog
import com.anima.app.feature.settings.pages.AboutSettingsPage
import com.anima.app.feature.settings.pages.MetadataSettingsPage
import com.anima.app.feature.settings.pages.NavigationBarSettingsSheet
import com.anima.app.feature.settings.pages.PlaybackSettingsPage
import com.anima.app.feature.settings.pages.StorageSettingsPage
import com.anima.app.feature.settings.pages.SubtitleSettingsPage

@Composable
internal fun SettingsSubPageHost(
    page: SettingsSubPage,
    state: SettingsUiState,
    bottomContentPadding: PaddingValues,
    onBack: () -> Unit,
    onPreferredCategoryChange: (AudioCategory) -> Unit,
    onPreferredQualityChange: (String) -> Unit,
    onDoubleTapSeekChange: (Int) -> Unit,
    onAutoPlayNextChange: (Boolean) -> Unit,
    onAutoSkipIntroChange: (Boolean) -> Unit,
    onAutoSkipOutroChange: (Boolean) -> Unit,
    onPreferredSubtitleLangChange: (String) -> Unit,
    onSubtitleFontSizeChange: (Float) -> Unit,
    onSubtitleStyleChange: (SubtitleStyleConfig) -> Unit,
    onPreferLibassChange: (Boolean) -> Unit,
    onNavigateToExtensions: () -> Unit,
    onOpenTmdbDialog: () -> Unit,
    onRefreshDubInfo: () -> Unit,
    onWifiOnlyDownloadsChange: (Boolean) -> Unit,
    onOpenClearDownloadsConfirm: () -> Unit,
    onClearCache: () -> Unit,
    onClearWatchHistory: () -> Unit,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        SettingsSubPageHeader(title = page.title, onBack = onBack)
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 16.dp,
                bottom = bottomContentPadding.calculateBottomPadding() + 28.dp,
            ),
        ) {
            item(key = page.name, contentType = "settings_subpage") {
                when (page) {
                    SettingsSubPage.Playback -> PlaybackSettingsPage(
                        preferences = state.preferences,
                        onPreferredCategoryChange = onPreferredCategoryChange,
                        onPreferredQualityChange = onPreferredQualityChange,
                        onDoubleTapSeekChange = onDoubleTapSeekChange,
                        onAutoPlayNextChange = onAutoPlayNextChange,
                        onAutoSkipIntroChange = onAutoSkipIntroChange,
                        onAutoSkipOutroChange = onAutoSkipOutroChange,
                    )
                    SettingsSubPage.Subtitles -> SubtitleSettingsPage(
                        preferences = state.preferences,
                        onPreferredSubtitleLangChange = onPreferredSubtitleLangChange,
                        onSubtitleFontSizeChange = onSubtitleFontSizeChange,
                        onSubtitleStyleChange = onSubtitleStyleChange,
                        onPreferLibassChange = onPreferLibassChange,
                    )
                    SettingsSubPage.Metadata -> MetadataSettingsPage(
                        state = state,
                        onNavigateToExtensions = onNavigateToExtensions,
                        onOpenTmdbDialog = onOpenTmdbDialog,
                        onRefreshDubInfo = onRefreshDubInfo,
                    )
                    SettingsSubPage.Storage -> StorageSettingsPage(
                        state = state,
                        onWifiOnlyDownloadsChange = onWifiOnlyDownloadsChange,
                        onClearAllDownloadsClick = onOpenClearDownloadsConfirm,
                        onClearCache = onClearCache,
                        onClearWatchHistory = onClearWatchHistory,
                        onExportBackup = onExportBackup,
                        onImportBackup = onImportBackup,
                    )
                    SettingsSubPage.About -> AboutSettingsPage()
                    SettingsSubPage.Root -> Unit
                }
            }
        }
    }
}

@Composable
internal fun SettingsModalOverlays(
    state: SettingsUiState,
    showNavBarSheet: Boolean,
    showDetailsBackgroundSheet: Boolean,
    showClearDownloadsConfirm: Boolean,
    showTmdbKeyDialog: Boolean,
    onDismissNavBarSheet: () -> Unit,
    onNavBarStyleChange: (NavBarStyle) -> Unit,
    onNavBarGlowChange: (Boolean) -> Unit,
    onDismissDetailsBackgroundSheet: () -> Unit,
    onDetailsBackgroundModeChange: (DetailsBackgroundMode) -> Unit,
    onDismissClearDownloadsConfirm: () -> Unit,
    onConfirmClearDownloads: () -> Unit,
    onDismissTmdbKeyDialog: () -> Unit,
    onSaveTmdbApiKey: (String) -> Unit,
) {
    if (showNavBarSheet) {
        NavigationBarSettingsSheet(
            selectedStyle = state.preferences.navBarStyle,
            glowEnabled = state.preferences.navBarGlowEnabled,
            onStyleSelected = onNavBarStyleChange,
            onGlowChanged = onNavBarGlowChange,
            onDismiss = onDismissNavBarSheet,
        )
    }

    if (showDetailsBackgroundSheet) {
        SettingsOptionSheet(
            title = "Details Background",
            options = DetailsBackgroundMode.entries.map { SettingsOption(it, it.displayLabel, it.description) },
            selectedValue = state.preferences.detailsBackgroundMode,
            onSelect = { mode ->
                onDismissDetailsBackgroundSheet()
                onDetailsBackgroundModeChange(mode)
            },
            onDismiss = onDismissDetailsBackgroundSheet,
        )
    }

    if (showClearDownloadsConfirm) {
        ClearDownloadsConfirmDialog(
            downloadedBytes = state.downloadedBytes,
            onDismiss = onDismissClearDownloadsConfirm,
            onConfirm = onConfirmClearDownloads,
        )
    }

    if (showTmdbKeyDialog) {
        TmdbApiKeyDialog(
            currentKey = state.preferences.tmdbApiKey,
            onDismiss = onDismissTmdbKeyDialog,
            onSave = onSaveTmdbApiKey,
        )
    }
}
