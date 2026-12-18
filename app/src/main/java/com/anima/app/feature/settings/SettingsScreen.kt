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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anima.app.BuildConfig
import com.anima.app.core.datastore.DetailsBackgroundMode
import com.anima.app.core.datastore.NavBarStyle
import com.anima.app.core.designsystem.theme.AnimaColors
import com.anima.app.core.designsystem.theme.AnimaMotionTokens
import com.anima.app.core.model.AudioCategory
import com.anima.app.core.model.SubtitleStyleConfig
import com.anima.app.feature.settings.components.AnimaSettingsRipple
import org.koin.androidx.compose.koinViewModel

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

    val exportBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri -> if (uri != null) viewModel.exportBackupToUri(context.contentResolver, uri) }

    val importBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri -> if (uri != null) viewModel.importBackupFromUri(context.contentResolver, uri) }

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

    BackHandler(enabled = currentPage != SettingsSubPage.Root) { currentPage = SettingsSubPage.Root }

    LaunchedEffect(scrollToTopTick) {
        if (scrollToTopTick > 0) {
            if (currentPage != SettingsSubPage.Root) currentPage = SettingsSubPage.Root
            else rootListState.animateScrollToItem(0)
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
                    SettingsSubPageHost(
                        page = page,
                        state = state,
                        bottomContentPadding = bottomContentPadding,
                        onBack = { currentPage = SettingsSubPage.Root },
                        onPreferredCategoryChange = onPreferredCategoryChange,
                        onPreferredQualityChange = onPreferredQualityChange,
                        onDoubleTapSeekChange = onDoubleTapSeekChange,
                        onAutoPlayNextChange = onAutoPlayNextChange,
                        onAutoSkipIntroChange = onAutoSkipIntroChange,
                        onAutoSkipOutroChange = onAutoSkipOutroChange,
                        onPreferredSubtitleLangChange = onPreferredSubtitleLangChange,
                        onSubtitleFontSizeChange = onSubtitleFontSizeChange,
                        onSubtitleStyleChange = onSubtitleStyleChange,
                        onPreferLibassChange = onPreferLibassChange,
                        onNavigateToExtensions = onNavigateToExtensions,
                        onOpenTmdbDialog = { showTmdbKeyDialog = true },
                        onRefreshDubInfo = onRefreshDubInfo,
                        onWifiOnlyDownloadsChange = onWifiOnlyDownloadsChange,
                        onOpenClearDownloadsConfirm = { showClearDownloadsConfirm = true },
                        onClearCache = onClearCache,
                        onClearWatchHistory = onClearWatchHistory,
                        onExportBackup = onExportBackup,
                        onImportBackup = onImportBackup,
                    )
                }
            }

            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = bottomContentPadding.calculateBottomPadding() + 12.dp),
            )
        }

        SettingsModalOverlays(
            state = state,
            showNavBarSheet = showNavBarSheet,
            showDetailsBackgroundSheet = showDetailsBackgroundSheet,
            showClearDownloadsConfirm = showClearDownloadsConfirm,
            showTmdbKeyDialog = showTmdbKeyDialog,
            onDismissNavBarSheet = { showNavBarSheet = false },
            onNavBarStyleChange = onNavBarStyleChange,
            onNavBarGlowChange = onNavBarGlowChange,
            onDismissDetailsBackgroundSheet = { showDetailsBackgroundSheet = false },
            onDetailsBackgroundModeChange = onDetailsBackgroundModeChange,
            onDismissClearDownloadsConfirm = { showClearDownloadsConfirm = false },
            onConfirmClearDownloads = { showClearDownloadsConfirm = false; onClearAllDownloads() },
            onDismissTmdbKeyDialog = { showTmdbKeyDialog = false },
            onSaveTmdbApiKey = { newKey -> showTmdbKeyDialog = false; onTmdbApiKeyChange(newKey) },
        )
    }
}
