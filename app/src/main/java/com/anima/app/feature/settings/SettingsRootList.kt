package com.anima.app.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.anima.app.BuildConfig
import com.anima.app.core.common.Formatters
import com.anima.app.core.datastore.NavBarStyle
import com.anima.app.core.designsystem.components.AnimaIcons
import com.anima.app.core.designsystem.theme.AnimaColors
import com.anima.app.feature.settings.components.SettingsActionRow
import com.anima.app.feature.settings.components.SettingsCategoryHeader
import com.anima.app.feature.settings.components.SettingsGroupCard
import com.anima.app.feature.settings.components.SettingsInsetDivider
import com.anima.app.feature.settings.components.SettingsNavRow
import com.anima.app.feature.settings.components.SettingsSearchBar
import com.anima.app.feature.settings.components.SettingsSwitchRow
import com.anima.app.feature.settings.pages.subtitleLanguageLabel
import kotlin.math.roundToInt

internal enum class SettingsSubPage(val title: String) {
    Root("Settings"),
    Playback("Playback"),
    Subtitles("Subtitles & ASS"),
    Metadata("Metadata & Artwork"),
    Storage("Downloads & Storage"),
    About("About Anima"),
}

@Composable
internal fun SettingsRootContent(
    state: SettingsUiState,
    listState: LazyListState,
    searchQuery: String,
    bottomContentPadding: PaddingValues,
    onSearchQueryChange: (String) -> Unit,
    onOpenNavBarSheet: () -> Unit,
    onOpenDetailsBackgroundSheet: () -> Unit,
    onHapticsChange: (Boolean) -> Unit,
    onShowAdultContentChange: (Boolean) -> Unit,
    onOpenPage: (SettingsSubPage) -> Unit,
    onNavigateToExtensions: () -> Unit,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit,
) {
    val prefs = state.preferences
    val navSummary = remember(prefs.navBarStyle, prefs.navBarGlowEnabled) {
        if (prefs.navBarStyle != NavBarStyle.DOCKED) {
            "${prefs.navBarStyle.displayLabel} · Glow ${if (prefs.navBarGlowEnabled) "On" else "Off"}"
        } else {
            prefs.navBarStyle.displayLabel
        }
    }
    val playbackSummary = remember(prefs.preferredCategory, prefs.preferredQuality, prefs.doubleTapSeekSeconds) {
        "${prefs.preferredCategory.name} · ${prefs.preferredQuality} · ${prefs.doubleTapSeekSeconds}s seek"
    }
    val subtitleSummary = remember(prefs.preferredSubtitleLang, prefs.subtitleFontSizeSp, prefs.preferLibassSubtitles) {
        "${subtitleLanguageLabel(prefs.preferredSubtitleLang)} · ${prefs.subtitleFontSizeSp.roundToInt()} sp" +
            if (prefs.preferLibassSubtitles) " · ASS On" else ""
    }
    val tmdbSummary = remember(prefs.tmdbApiKey) {
        when {
            prefs.tmdbApiKey.isNotBlank() -> "TMDB Configured"
            BuildConfig.TMDB_API_KEY.isNotBlank() -> "Bundled TMDB Key"
            else -> "AniZip + Metahub"
        }
    }
    val storageSummary = remember(prefs.wifiOnlyDownloads, state.downloadedBytes) {
        "${if (prefs.wifiOnlyDownloads) "Wi-Fi Only" else "Any Network"} · ${Formatters.formatBytes(state.downloadedBytes)} used"
    }

    val q = remember(searchQuery) { searchQuery.trim() }
    val matchFlags = remember(q) { SettingsMatchFlags.forQuery(q) }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 12.dp,
            bottom = bottomContentPadding.calculateBottomPadding() + 28.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        item(key = "header", contentType = "settings_header") {
            Column {
                Text(
                    text = "Settings",
                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = AnimaColors.TextPrimary,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Appearance, playback, add-ons, and storage",
                    style = MaterialTheme.typography.bodySmall,
                    color = AnimaColors.TextMuted,
                )
                Spacer(modifier = Modifier.height(14.dp))
                SettingsSearchBar(query = searchQuery, onQueryChange = onSearchQueryChange)
            }
        }

        if (matchFlags.showLookAndFeel) {
            item(key = "look_and_feel", contentType = "settings_section") {
                Column {
                    SettingsCategoryHeader("Look & Feel")
                    SettingsGroupCard {
                        if (matchFlags.showNav) SettingsNavRow("Navigation Bar", navSummary, AnimaIcons.Settings, onOpenNavBarSheet)
                        if (matchFlags.showNav && (matchFlags.showDetailsBg || matchFlags.showHaptics || matchFlags.showAdult)) SettingsInsetDivider()
                        if (matchFlags.showDetailsBg) {
                            SettingsNavRow("Details Background", prefs.detailsBackgroundMode.displayLabel, AnimaIcons.Star, onOpenDetailsBackgroundSheet)
                        }
                        if (matchFlags.showDetailsBg && (matchFlags.showHaptics || matchFlags.showAdult)) SettingsInsetDivider()
                        if (matchFlags.showHaptics) {
                            SettingsSwitchRow(
                                title = "Haptic Feedback",
                                subtitle = "Subtle tactile ticks on navigation and controls",
                                checked = prefs.hapticsEnabled,
                                onCheckedChange = onHapticsChange,
                                iconRes = AnimaIcons.Check,
                            )
                        }
                        if (matchFlags.showHaptics && matchFlags.showAdult) SettingsInsetDivider()
                        if (matchFlags.showAdult) {
                            SettingsSwitchRow(
                                title = "Show 18+ Content",
                                subtitle = "Include mature catalog entries in browse and search",
                                checked = prefs.showAdultContent,
                                onCheckedChange = onShowAdultContentChange,
                                iconRes = AnimaIcons.Filter,
                            )
                        }
                    }
                }
            }
        }

        if (matchFlags.showWatchExperience) {
            item(key = "watch_experience", contentType = "settings_section") {
                Column {
                    SettingsCategoryHeader("Playback & Subtitles")
                    SettingsGroupCard {
                        if (matchFlags.showPlayback) {
                            SettingsNavRow("Playback", playbackSummary, AnimaIcons.Play) {
                                onOpenPage(SettingsSubPage.Playback)
                            }
                        }
                        if (matchFlags.showPlayback && matchFlags.showSubtitles) SettingsInsetDivider()
                        if (matchFlags.showSubtitles) {
                            SettingsNavRow("Subtitles & ASS", subtitleSummary, AnimaIcons.ClosedCaption) {
                                onOpenPage(SettingsSubPage.Subtitles)
                            }
                        }
                    }
                }
            }
        }

        if (matchFlags.showAddonsMetadata) {
            item(key = "addons_metadata", contentType = "settings_section") {
                Column {
                    SettingsCategoryHeader("Extensions & Metadata")
                    SettingsGroupCard {
                        if (matchFlags.showExtensions) {
                            SettingsNavRow(
                                title = "Extensions & Repositories",
                                subtitle = "${state.activeExtensionCount} of ${state.totalExtensionCount} active · ${state.externalExtensionCount} external",
                                iconRes = AnimaIcons.Server,
                                onClick = onNavigateToExtensions,
                            )
                        }
                        if (matchFlags.showExtensions && matchFlags.showMetadata) SettingsInsetDivider()
                        if (matchFlags.showMetadata) {
                            SettingsNavRow("Metadata & Artwork", tmdbSummary, AnimaIcons.Star) {
                                onOpenPage(SettingsSubPage.Metadata)
                            }
                        }
                    }
                }
            }
        }

        if (matchFlags.showStorage) {
            item(key = "storage", contentType = "settings_section") {
                Column {
                    SettingsCategoryHeader("Downloads & Storage")
                    SettingsGroupCard {
                        SettingsNavRow("Downloads & Storage", storageSummary, AnimaIcons.Download) {
                            onOpenPage(SettingsSubPage.Storage)
                        }
                    }
                }
            }
        }

        if (matchFlags.showBackupAbout) {
            item(key = "backup_about", contentType = "settings_section") {
                Column {
                    SettingsCategoryHeader("Backup & About")
                    SettingsGroupCard {
                        if (matchFlags.showBackup) {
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
                        if (matchFlags.showBackup && matchFlags.showAbout) SettingsInsetDivider()
                        if (matchFlags.showAbout) {
                            SettingsNavRow(
                                title = "About Anima",
                                subtitle = "v${BuildConfig.VERSION_NAME} · Pure OLED Cinema",
                                iconRes = AnimaIcons.Info,
                                onClick = { onOpenPage(SettingsSubPage.About) },
                            )
                        }
                    }
                }
            }
        }

        item(key = "footer", contentType = "settings_footer") {
            Box(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp), contentAlignment = Alignment.Center) {
                Text("Anima v${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodySmall, color = AnimaColors.TextMuted)
            }
        }
    }
}

private data class SettingsMatchFlags(
    val showNav: Boolean,
    val showDetailsBg: Boolean,
    val showHaptics: Boolean,
    val showAdult: Boolean,
    val showPlayback: Boolean,
    val showSubtitles: Boolean,
    val showExtensions: Boolean,
    val showMetadata: Boolean,
    val showStorage: Boolean,
    val showBackup: Boolean,
    val showAbout: Boolean,
) {
    val showLookAndFeel get() = showNav || showDetailsBg || showHaptics || showAdult
    val showWatchExperience get() = showPlayback || showSubtitles
    val showAddonsMetadata get() = showExtensions || showMetadata
    val showBackupAbout get() = showBackup || showAbout

    companion object {
        fun forQuery(q: String): SettingsMatchFlags {
            fun has(keywords: String) = q.isEmpty() || keywords.contains(q, ignoreCase = true)
            return SettingsMatchFlags(
                showNav = has("navigation bar floating docked glow appearance look"),
                showDetailsBg = has("details background cinematic dominant color normal appearance look"),
                showHaptics = has("haptic feedback vibration touch"),
                showAdult = has("adult 18+ mature content filter"),
                showPlayback = has("playback audio sub dub quality 4k 1080p seek double tap auto play skip intro outro"),
                showSubtitles = has("subtitles language font size style ass ssa libass"),
                showExtensions = has("extensions repositories addons"),
                showMetadata = has("metadata artwork tmdb api key dubinfo cache"),
                showStorage = has("downloads storage wifi clear cache watch history"),
                showBackup = has("backup export import json restore"),
                showAbout = has("about version anima"),
            )
        }
    }
}
