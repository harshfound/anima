@file:OptIn(ExperimentalMaterial3Api::class)

package com.anima.app.feature.settings

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anima.app.BuildConfig
import com.anima.app.R
import com.anima.app.core.datastore.DetailsBackgroundMode
import com.anima.app.core.datastore.NavBarStyle
import com.anima.app.core.designsystem.theme.AnimaColors
import com.anima.app.core.designsystem.theme.AnimaMotionTokens
import com.anima.app.core.download.OfflineDownloadHelper
import com.anima.app.core.model.AudioCategory
import com.anima.app.core.model.SubtitleStyleConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.androidx.compose.koinViewModel
import kotlin.math.roundToInt

private enum class SettingsSubPage(val title: String) {
    Root("Settings"),
    Playback("Playback"),
    Subtitles("Subtitles & ASS"),
    Metadata("Metadata & Artwork"),
    Storage("Downloads & Storage"),
    About("About Anima"),
}

@Composable
fun SettingsRoute(
    bottomContentPadding: PaddingValues,
    scrollToTopTick: Int = 0,
    onNavigateToExtensions: () -> Unit,
    viewModel: SettingsViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val exportBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val payload = viewModel.buildBackupJson()
            val written = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(payload.toByteArray(Charsets.UTF_8))
                    } ?: error("Unable to open output file")
                }
            }
            written.onSuccess {
                snackbarHostState.showSnackbar("Backup exported successfully")
            }.onFailure { err ->
                snackbarHostState.showSnackbar(err.message ?: "Failed to export backup")
            }
        }
    }

    val importBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val raw = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        input.bufferedReader(Charsets.UTF_8).readText()
                    } ?: error("Unable to read selected file")
                }
            }
            raw.onSuccess { text ->
                viewModel.restoreFromBackupJson(text)
            }.onFailure { err ->
                snackbarHostState.showSnackbar(err.message ?: "Failed to read backup file")
            }
        }
    }

    LaunchedEffect(Unit) { viewModel.refreshSummary() }

    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is SettingsEffect.ShowMessage -> snackbarHostState.showSnackbar(effect.message)
            }
        }
    }

    SettingsScreen(
        state = state,
        bottomContentPadding = bottomContentPadding,
        scrollToTopTick = scrollToTopTick,
        snackbarHostState = snackbarHostState,
        onNavigateToExtensions = onNavigateToExtensions,
        onPreferredCategoryChange = viewModel::setPreferredCategory,
        onPreferredQualityChange = viewModel::setPreferredQuality,
        onDoubleTapSeekChange = viewModel::setDoubleTapSeekSeconds,
        onAutoPlayNextChange = viewModel::setAutoPlayNext,
        onAutoSkipIntroChange = viewModel::setAutoSkipIntro,
        onAutoSkipOutroChange = viewModel::setAutoSkipOutro,
        onPreferredSubtitleLangChange = viewModel::setPreferredSubtitleLang,
        onSubtitleFontSizeChange = viewModel::setSubtitleFontSizeSp,
        onSubtitleStyleChange = viewModel::setSubtitleStyle,
        onPreferLibassChange = viewModel::setPreferLibassSubtitles,
        onNavBarStyleChange = viewModel::setNavBarStyle,
        onNavBarGlowChange = viewModel::setNavBarGlowEnabled,
        onDetailsBackgroundModeChange = viewModel::setDetailsBackgroundMode,
        onHapticsChange = viewModel::setHapticsEnabled,
        onShowAdultContentChange = viewModel::setShowAdultContent,
        onWifiOnlyDownloadsChange = viewModel::setWifiOnlyDownloads,
        onTmdbApiKeyChange = viewModel::setTmdbApiKey,
        onRefreshDubInfo = viewModel::refreshDubInfoCache,
        onClearAllDownloads = viewModel::clearAllDownloads,
        onExportBackup = { exportBackupLauncher.launch("anima-backup-${BuildConfig.VERSION_NAME}.json") },
        onImportBackup = { importBackupLauncher.launch(arrayOf("application/json", "text/plain")) },
        onClearCache = viewModel::clearCache,
        onClearWatchHistory = viewModel::clearWatchHistory,
    )
}

@Composable
fun SettingsScreen(
    state: SettingsUiState,
    bottomContentPadding: PaddingValues,
    scrollToTopTick: Int = 0,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    onNavigateToExtensions: () -> Unit,
    onPreferredCategoryChange: (AudioCategory) -> Unit,
    onPreferredQualityChange: (String) -> Unit,
    onDoubleTapSeekChange: (Int) -> Unit = {},
    onAutoPlayNextChange: (Boolean) -> Unit,
    onAutoSkipIntroChange: (Boolean) -> Unit,
    onAutoSkipOutroChange: (Boolean) -> Unit,
    onPreferredSubtitleLangChange: (String) -> Unit,
    onSubtitleFontSizeChange: (Float) -> Unit,
    onSubtitleStyleChange: (SubtitleStyleConfig) -> Unit = {},
    onPreferLibassChange: (Boolean) -> Unit,
    onNavBarStyleChange: (NavBarStyle) -> Unit,
    onNavBarGlowChange: (Boolean) -> Unit = {},
    onDetailsBackgroundModeChange: (DetailsBackgroundMode) -> Unit = {},
    onHapticsChange: (Boolean) -> Unit = {},
    onShowAdultContentChange: (Boolean) -> Unit,
    onWifiOnlyDownloadsChange: (Boolean) -> Unit,
    onTmdbApiKeyChange: (String) -> Unit = {},
    onRefreshDubInfo: () -> Unit = {},
    onClearAllDownloads: () -> Unit,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit,
    onClearCache: () -> Unit,
    onClearWatchHistory: () -> Unit,
) {
    val rootListState = rememberLazyListState()
    var currentPage by remember { mutableStateOf(SettingsSubPage.Root) }
    var searchQuery by remember { mutableStateOf("") }
    var showNavBarSheet by remember { mutableStateOf(false) }
    var showDetailsBackgroundSheet by remember { mutableStateOf(false) }
    var showClearDownloadsConfirm by remember { mutableStateOf(false) }
    var showTmdbKeyDialog by remember { mutableStateOf(false) }

    BackHandler(enabled = currentPage != SettingsSubPage.Root) {
        currentPage = SettingsSubPage.Root
    }

    LaunchedEffect(scrollToTopTick) {
        if (scrollToTopTick > 0) {
            if (currentPage != SettingsSubPage.Root) {
                currentPage = SettingsSubPage.Root
            } else {
                rootListState.animateScrollToItem(0)
            }
        }
    }

    val fadeSpec = tween<Float>(AnimaMotionTokens.NormalMillis, easing = AnimaMotionTokens.EmphasizedEasing)
    val slideSpec = tween<IntOffset>(AnimaMotionTokens.NormalMillis, easing = AnimaMotionTokens.EmphasizedEasing)

    CompositionLocalProvider(LocalRippleConfiguration provides AnimaSettingsRipple) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(AnimaColors.Background)
                .windowInsetsPadding(WindowInsets.statusBars)
                .clipToBounds(),
        ) {
            AnimatedContent(
                targetState = currentPage,
                transitionSpec = {
                    val forward = targetState != SettingsSubPage.Root
                    if (forward) {
                        (fadeIn(fadeSpec) + slideInHorizontally(slideSpec) { it / 4 }) togetherWith
                            (fadeOut(fadeSpec) + slideOutHorizontally(slideSpec) { -it / 10 })
                    } else {
                        (fadeIn(fadeSpec) + slideInHorizontally(slideSpec) { -it / 6 }) togetherWith
                            (fadeOut(fadeSpec) + slideOutHorizontally(slideSpec) { it / 4 })
                    }
                },
                label = "settings_subpage_transition",
            ) { page ->
                if (page == SettingsSubPage.Root) {
                    SettingsRootContent(
                        state = state,
                        listState = rootListState,
                        searchQuery = searchQuery,
                        bottomContentPadding = bottomContentPadding,
                        onSearchQueryChange = { searchQuery = it },
                        onOpenNavBarSheet = { showNavBarSheet = true },
                        onOpenDetailsBackgroundSheet = { showDetailsBackgroundSheet = true },
                        onHapticsChange = onHapticsChange,
                        onShowAdultContentChange = onShowAdultContentChange,
                        onOpenPage = { currentPage = it },
                        onNavigateToExtensions = onNavigateToExtensions,
                        onExportBackup = onExportBackup,
                        onImportBackup = onImportBackup,
                    )
                } else {
                    Column(modifier = Modifier.fillMaxSize()) {
                        SettingsSubPageHeader(
                            title = page.title,
                            onBack = { currentPage = SettingsSubPage.Root },
                        )
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(
                                start = 16.dp,
                                end = 16.dp,
                                top = 16.dp,
                                bottom = bottomContentPadding.calculateBottomPadding() + 28.dp,
                            ),
                        ) {
                            item(key = page.name) {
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
                                        onOpenTmdbDialog = { showTmdbKeyDialog = true },
                                        onRefreshDubInfo = onRefreshDubInfo,
                                    )
                                    SettingsSubPage.Storage -> StorageSettingsPage(
                                        state = state,
                                        onWifiOnlyDownloadsChange = onWifiOnlyDownloadsChange,
                                        onClearAllDownloadsClick = { showClearDownloadsConfirm = true },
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
            }

            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = bottomContentPadding.calculateBottomPadding() + 12.dp),
            )
        }

        if (showNavBarSheet) {
            NavigationBarSettingsSheet(
                selectedStyle = state.preferences.navBarStyle,
                glowEnabled = state.preferences.navBarGlowEnabled,
                onStyleSelected = onNavBarStyleChange,
                onGlowChanged = onNavBarGlowChange,
                onDismiss = { showNavBarSheet = false },
            )
        }

        if (showDetailsBackgroundSheet) {
            SettingsOptionSheet(
                title = "Details Background",
                options = DetailsBackgroundMode.entries.map { mode ->
                    SettingsOption(
                        value = mode,
                        title = mode.displayLabel,
                        subtitle = mode.description,
                    )
                },
                selectedValue = state.preferences.detailsBackgroundMode,
                onSelect = { mode ->
                    showDetailsBackgroundSheet = false
                    onDetailsBackgroundModeChange(mode)
                },
                onDismiss = { showDetailsBackgroundSheet = false },
            )
        }

        if (showClearDownloadsConfirm) {
            ClearDownloadsConfirmDialog(
                downloadedBytes = state.downloadedBytes,
                onDismiss = { showClearDownloadsConfirm = false },
                onConfirm = {
                    showClearDownloadsConfirm = false
                    onClearAllDownloads()
                },
            )
        }

        if (showTmdbKeyDialog) {
            TmdbApiKeyDialog(
                currentKey = state.preferences.tmdbApiKey,
                onDismiss = { showTmdbKeyDialog = false },
                onSave = { newKey ->
                    showTmdbKeyDialog = false
                    onTmdbApiKeyChange(newKey)
                },
            )
        }
    }
}

@Composable
private fun SettingsRootContent(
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
    val navSummary = if (prefs.navBarStyle != NavBarStyle.DOCKED) {
        "${prefs.navBarStyle.displayLabel} · Glow ${if (prefs.navBarGlowEnabled) "On" else "Off"}"
    } else {
        prefs.navBarStyle.displayLabel
    }
    val playbackSummary = buildString {
        append(prefs.preferredCategory.name)
        append(" · ")
        append(prefs.preferredQuality)
        append(" · ${prefs.doubleTapSeekSeconds}s seek")
    }
    val subtitleSummary = "${subtitleLanguageLabel(prefs.preferredSubtitleLang)} · ${prefs.subtitleFontSizeSp.roundToInt()} sp" +
        if (prefs.preferLibassSubtitles) " · ASS On" else ""
    val tmdbSummary = when {
        prefs.tmdbApiKey.isNotBlank() -> "TMDB Configured"
        BuildConfig.TMDB_API_KEY.isNotBlank() -> "Bundled TMDB Key"
        else -> "AniZip + Metahub"
    }
    val storageSummary = "${if (prefs.wifiOnlyDownloads) "Wi-Fi Only" else "Any Network"} · " +
        "${OfflineDownloadHelper.formatBytes(state.downloadedBytes)} used"

    val q = searchQuery.trim()
    val matches: (String) -> Boolean = { keywords ->
        q.isEmpty() || keywords.contains(q, ignoreCase = true)
    }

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
        item(key = "header") {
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

        if (matches("navigation bar floating docked glow appearance look details background cinematic dominant color normal haptics feedback adult 18+ mature")) {
            item(key = "look_and_feel") {
                Column {
                    SettingsCategoryHeader("Look & Feel")
                    SettingsGroupCard {
                        val showNav = matches("navigation bar floating docked glow appearance look")
                        val showDetailsBg = matches("details background cinematic dominant color normal appearance look")
                        val showHaptics = matches("haptic feedback vibration touch")
                        val showAdult = matches("adult 18+ mature content filter")
                        if (showNav) {
                            SettingsNavRow(
                                title = "Navigation Bar",
                                subtitle = navSummary,
                                iconRes = R.drawable.ic_settings,
                                onClick = onOpenNavBarSheet,
                            )
                        }
                        if (showNav && (showDetailsBg || showHaptics || showAdult)) SettingsInsetDivider()
                        if (showDetailsBg) {
                            SettingsNavRow(
                                title = "Details Background",
                                subtitle = prefs.detailsBackgroundMode.displayLabel,
                                iconRes = R.drawable.ic_star,
                                onClick = onOpenDetailsBackgroundSheet,
                            )
                        }
                        if (showDetailsBg && (showHaptics || showAdult)) SettingsInsetDivider()
                        if (showHaptics) {
                            SettingsSwitchRow(
                                title = "Haptic Feedback",
                                subtitle = "Subtle tactile ticks on navigation and controls",
                                checked = prefs.hapticsEnabled,
                                onCheckedChange = onHapticsChange,
                                iconRes = R.drawable.ic_player_check,
                            )
                        }
                        if (showHaptics && showAdult) SettingsInsetDivider()
                        if (showAdult) {
                            SettingsSwitchRow(
                                title = "Show 18+ Content",
                                subtitle = "Include mature catalog entries in browse and search",
                                checked = prefs.showAdultContent,
                                onCheckedChange = onShowAdultContentChange,
                                iconRes = R.drawable.ic_filter,
                            )
                        }
                    }
                }
            }
        }

        if (matches("playback audio sub dub quality 4k 1080p seek double tap auto play skip intro outro subtitles language font ass libass")) {
            item(key = "watch_experience") {
                Column {
                    SettingsCategoryHeader("Playback & Subtitles")
                    SettingsGroupCard {
                        val showPlayback = matches("playback audio sub dub quality 4k 1080p seek double tap auto play skip intro outro")
                        val showSubtitles = matches("subtitles language font size style ass ssa libass")
                        if (showPlayback) {
                            SettingsNavRow(
                                title = "Playback",
                                subtitle = playbackSummary,
                                iconRes = R.drawable.ic_play,
                                onClick = { onOpenPage(SettingsSubPage.Playback) },
                            )
                        }
                        if (showPlayback && showSubtitles) SettingsInsetDivider()
                        if (showSubtitles) {
                            SettingsNavRow(
                                title = "Subtitles & ASS",
                                subtitle = subtitleSummary,
                                iconRes = R.drawable.ic_closed_caption,
                                onClick = { onOpenPage(SettingsSubPage.Subtitles) },
                            )
                        }
                    }
                }
            }
        }

        if (matches("extensions repositories addons metadata artwork tmdb dubinfo cache")) {
            item(key = "addons_metadata") {
                Column {
                    SettingsCategoryHeader("Extensions & Metadata")
                    SettingsGroupCard {
                        val showExtensions = matches("extensions repositories addons")
                        val showMetadata = matches("metadata artwork tmdb api key dubinfo cache")
                        if (showExtensions) {
                            SettingsNavRow(
                                title = "Extensions & Repositories",
                                subtitle = "${state.activeExtensionCount} of ${state.totalExtensionCount} active · ${state.externalExtensionCount} external",
                                iconRes = R.drawable.ic_player_server,
                                onClick = onNavigateToExtensions,
                            )
                        }
                        if (showExtensions && showMetadata) SettingsInsetDivider()
                        if (showMetadata) {
                            SettingsNavRow(
                                title = "Metadata & Artwork",
                                subtitle = tmdbSummary,
                                iconRes = R.drawable.ic_star,
                                onClick = { onOpenPage(SettingsSubPage.Metadata) },
                            )
                        }
                    }
                }
            }
        }

        if (matches("downloads storage wifi clear cache watch history")) {
            item(key = "storage") {
                Column {
                    SettingsCategoryHeader("Downloads & Storage")
                    SettingsGroupCard {
                        SettingsNavRow(
                            title = "Downloads & Storage",
                            subtitle = storageSummary,
                            iconRes = R.drawable.ic_download,
                            onClick = { onOpenPage(SettingsSubPage.Storage) },
                        )
                    }
                }
            }
        }

        if (matches("backup export import json restore about version anima")) {
            item(key = "backup_about") {
                Column {
                    SettingsCategoryHeader("Backup & About")
                    SettingsGroupCard {
                        val showBackup = matches("backup export import json restore")
                        val showAbout = matches("about version anima")
                        if (showBackup) {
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
                        if (showBackup && showAbout) SettingsInsetDivider()
                        if (showAbout) {
                            SettingsNavRow(
                                title = "About Anima",
                                subtitle = "v${BuildConfig.VERSION_NAME} · Pure OLED Cinema",
                                iconRes = R.drawable.ic_info,
                                onClick = { onOpenPage(SettingsSubPage.About) },
                            )
                        }
                    }
                }
            }
        }

        item(key = "footer") {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "Anima v${BuildConfig.VERSION_NAME}",
                    style = MaterialTheme.typography.bodySmall,
                    color = AnimaColors.TextMuted,
                )
            }
        }
    }
}
