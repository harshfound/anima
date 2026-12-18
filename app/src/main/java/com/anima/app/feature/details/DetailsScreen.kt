package com.anima.app.feature.details

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anima.app.core.datastore.DetailsBackgroundMode
import com.anima.app.core.designsystem.theme.AnimaColors
import com.anima.app.core.model.AudioCategory
import com.anima.app.feature.details.components.DetailsAmbientSurface
import com.anima.app.feature.details.components.DetailsContentBody
import com.anima.app.feature.details.components.DetailsErrorState
import com.anima.app.feature.details.components.DetailsLoadingState
import com.anima.app.feature.details.components.DetailsOverlaysHost
import com.anima.app.feature.details.components.DetailsStickyCtaBar
import com.anima.app.feature.details.components.DetailsTopToolbar
import com.anima.app.feature.details.components.rememberDetailsArtworkBackdrop
import com.anima.app.feature.details.components.rememberDominantBackdropColor
import com.anima.app.feature.details.state.DetailsCallbacks
import com.anima.app.feature.details.state.DetailsEffect
import com.anima.app.feature.details.state.DetailsTab
import com.anima.app.feature.details.state.DetailsUiState
import com.anima.app.feature.details.state.DetailsViewModel
import com.anima.app.feature.details.state.EPISODE_PAGE_SIZE
import org.koin.androidx.compose.koinViewModel

@Composable
fun DetailsRoute(
    animeId: String,
    sharedKeyPrefix: String? = null,
    onBack: () -> Unit,
    onNavigateToDetails: (String) -> Unit,
    onPlayEpisode: (
        animeId: String,
        episodeNumber: Int,
        episodeId: String?,
        category: AudioCategory,
        resumePositionMs: Long?,
        forceOnline: Boolean,
        openServersSheet: Boolean,
    ) -> Unit,
    viewModel: DetailsViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(animeId) { viewModel.load(animeId) }
    LaunchedEffect(Unit) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is DetailsEffect.ShowMessage -> snackbarHostState.showSnackbar(effect.message)
            }
        }
    }

    val callbacks = remember(animeId, viewModel, onBack, onNavigateToDetails, onPlayEpisode) {
        DetailsCallbacks(
            onBack = onBack,
            onNavigateToDetails = onNavigateToDetails,
            onPlayEpisode = onPlayEpisode,
            onRetryLoad = { viewModel.load(animeId, forceRefresh = true) },
            onToggleSynopsis = viewModel::toggleSynopsis,
            onToggleWatchlist = viewModel::toggleWatchlist,
            onSetWatchlistStatus = viewModel::setWatchlistStatus,
            onSetWatchlistPickerVisible = viewModel::setWatchlistPickerVisible,
            onSelectSeason = viewModel::selectSeason,
            onRefreshEpisodes = viewModel::refreshEpisodes,
            onToggleEpisodeWatched = viewModel::toggleEpisodeWatched,
            onMarkPreviousWatched = viewModel::markPreviousEpisodesWatched,
            onEpisodeDownloadClick = viewModel::handleEpisodeDownloadClick,
            onDeleteEpisodeDownload = viewModel::deleteEpisodeDownload,
            onSelectDownloadPickerCategory = viewModel::selectDownloadPickerCategory,
            onPickDownloadCandidate = viewModel::startDownloadFromPicker,
            onDismissDownloadPicker = viewModel::dismissEpisodeDownloadPicker,
        )
    }

    DetailsScreen(
        animeId = animeId,
        sharedKeyPrefix = sharedKeyPrefix,
        state = state,
        snackbarHostState = snackbarHostState,
        callbacks = callbacks,
    )
}

@Composable
internal fun DetailsScreen(
    animeId: String,
    sharedKeyPrefix: String? = null,
    state: DetailsUiState,
    snackbarHostState: SnackbarHostState,
    callbacks: DetailsCallbacks,
) {
    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val listState = rememberLazyListState()
    val uriHandler = LocalUriHandler.current
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val ensureNotifPermission = remember(context, permissionLauncher) {
        {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    var activeTab by rememberSaveable(animeId) { mutableStateOf(DetailsTab.EPISODES) }
    var selectedRangeIndex by rememberSaveable(animeId) { mutableIntStateOf(0) }
    var autoSelectedRange by rememberSaveable(animeId) { mutableStateOf(false) }
    var sortDescending by rememberSaveable(animeId) { mutableStateOf(false) }
    var compactGridMode by rememberSaveable(animeId) { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }
    var showSeasonsSheet by remember { mutableStateOf(false) }
    var showMoreDetailsSheet by remember { mutableStateOf(false) }
    var heroHeightPx by remember(animeId) { mutableIntStateOf(0) }

    val containerSize = LocalWindowInfo.current.containerSize
    val density = LocalDensity.current
    val screenWidthDp = with(density) { containerSize.width.toDp().value }
    val screenHeightDp = with(density) { containerSize.height.toDp() }
    val isLandscape = screenWidthDp > screenHeightDp.value
    val heroArtworkUrl = remember(state.detail?.banner, state.detail?.poster, isLandscape) {
        val usableBanner = state.detail?.banner?.takeIf { !it.contains("/anime/banner/", ignoreCase = true) }
        if (isLandscape) usableBanner ?: state.detail?.poster ?: state.detail?.banner
        else state.detail?.poster ?: usableBanner ?: state.detail?.banner
    }

    val backgroundMode = state.backgroundMode
    val cinematicBackdrop = rememberDetailsArtworkBackdrop(
        imageUrl = heroArtworkUrl,
        enabled = backgroundMode == DetailsBackgroundMode.CINEMATIC,
    )
    val atmosphericTint = rememberDominantBackdropColor(
        imageUrl = heroArtworkUrl,
        accentHex = state.detail?.accentColor,
        enabled = backgroundMode == DetailsBackgroundMode.DOMINANT_COLOR,
    )

    val statusBarPx = with(density) { statusBarTop.toPx() }
    val isHeroCollapsed = remember(statusBarPx) {
        derivedStateOf {
            if (listState.firstVisibleItemIndex > 0) true
            else {
                val threshold = if (heroHeightPx > 0) (heroHeightPx - statusBarPx - 56f).coerceAtLeast(180f) else 380f
                listState.firstVisibleItemScrollOffset >= threshold
            }
        }
    }
    val showStickyBar = remember {
        derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 520 }
    }
    val backdropParallaxPx = remember {
        derivedStateOf { if (listState.firstVisibleItemIndex == 0) listState.firstVisibleItemScrollOffset * 0.35f else 0f }
    }

    val allEpisodes = state.episodes
    val rangeChunks = remember(allEpisodes, state.episodePages) {
        if (state.episodePages.isNotEmpty()) state.episodePages.map { it.episodes } else allEpisodes.chunked(EPISODE_PAGE_SIZE)
    }
    val primaryEpisode = remember(allEpisodes, state.watchHistory) {
        state.watchHistory?.let { h -> allEpisodes.firstOrNull { it.number == h.episodeNumber } } ?: allEpisodes.firstOrNull()
    }

    LaunchedEffect(animeId, rangeChunks.size, state.watchHistory?.episodeNumber) {
        if (!autoSelectedRange && rangeChunks.size > 1) {
            val idx = state.watchHistory?.episodeNumber?.let { target -> rangeChunks.indexOfFirst { c -> c.any { it.number == target } } } ?: -1
            if (idx >= 0) selectedRangeIndex = idx
            autoSelectedRange = true
        }
    }

    DetailsAmbientSurface(
        backgroundMode = backgroundMode,
        cinematicBackdrop = cinematicBackdrop,
        dominantTint = atmosphericTint,
        hasArtwork = !heroArtworkUrl.isNullOrBlank(),
    ) {
        when {
            state.isLoadingDetail && state.detail == null -> DetailsLoadingState()
            state.detail == null && state.errorMessage != null -> DetailsErrorState(state.errorMessage, callbacks.onRetryLoad)
            state.detail != null -> {
                val detail = state.detail
                val safeRangeIndex = selectedRangeIndex.coerceIn(0, (rangeChunks.size - 1).coerceAtLeast(0))
                val hasRecs = detail.recommendations.isNotEmpty()
                val currentTab = if (!hasRecs && activeTab == DetailsTab.MORE_LIKE_THIS) DetailsTab.EPISODES else activeTab
                val playbackAnimeId = state.activePlaybackAnimeId
                val ctaEpNum = primaryEpisode?.number ?: state.watchHistory?.episodeNumber ?: 1
                val triggerPrimaryPlay = remember(playbackAnimeId, ctaEpNum, primaryEpisode, state.watchHistory, state.preferredCategory) {
                    {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        val resumePos = when {
                            primaryEpisode != null && primaryEpisode.watchPositionMs > 0L -> primaryEpisode.watchPositionMs
                            state.watchHistory?.episodeNumber == ctaEpNum -> state.watchHistory.positionMs.takeIf { it > 0L }
                            else -> null
                        }
                        callbacks.onPlayEpisode(playbackAnimeId, ctaEpNum, primaryEpisode?.id, state.preferredCategory, resumePos, false, false)
                    }
                }

                DetailsContentBody(
                    animeId = animeId, detail = detail, state = state, listState = listState,
                    navBarBottom = navBarBottom, primaryEpisodeNumber = ctaEpNum,
                    hasWatchHistory = state.watchHistory != null, atmosphericTint = atmosphericTint,
                    currentTab = currentTab, hasRecommendations = hasRecs,
                    rangeChunks = rangeChunks, safeRangeIndex = safeRangeIndex,
                    sortDescending = sortDescending, compactGridMode = compactGridMode, showSortMenu = showSortMenu,
                    backdropParallaxProvider = { backdropParallaxPx.value }, context = context,
                    callbacks = callbacks,
                    onHeroHeightMeasured = { heroHeightPx = it },
                    onPrimaryPlayClick = triggerPrimaryPlay,
                    onSelectTab = { activeTab = it },
                    onOpenTrailer = { url -> runCatching { uriHandler.openUri(url) } },
                    onOpenMoreDetails = { showMoreDetailsSheet = true },
                    onOpenSeasonPicker = { showSeasonsSheet = true },
                    onDismissSortMenu = { showSortMenu = false },
                    onOpenSortMenu = { showSortMenu = true },
                    onSelectSortOrder = { desc -> sortDescending = desc; showSortMenu = false },
                    onToggleGridMode = { compactGridMode = !compactGridMode; showSortMenu = false },
                    onEnsureNotificationPermission = ensureNotifPermission,
                )

                DetailsStickyCtaBar(
                    visibleProvider = { showStickyBar.value },
                    episodeNumber = ctaEpNum,
                    hasWatchHistory = state.watchHistory != null,
                    isSaved = state.watchlistStatus != null,
                    onPlayClick = triggerPrimaryPlay,
                    onBookmarkClick = callbacks.onToggleWatchlist,
                )
            }
        }

        DetailsTopToolbar(
            statusBarTop = statusBarTop, screenHeight = screenHeightDp,
            title = state.displayTopBarTitle, logoUrl = state.detail?.logoUrl,
            isHeroCollapsedProvider = { isHeroCollapsed.value },
            cinematicBackdrop = cinematicBackdrop,
            useCinematicHeader = backgroundMode == DetailsBackgroundMode.CINEMATIC && cinematicBackdrop != null,
            headerBackgroundColor = if (backgroundMode == DetailsBackgroundMode.DOMINANT_COLOR) atmosphericTint else AnimaColors.Background,
            onBack = callbacks.onBack,
        )

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.navigationBars).padding(bottom = 72.dp),
        )
    }

    DetailsOverlaysHost(
        state = state, cinematicBackdrop = cinematicBackdrop, dominantTint = atmosphericTint,
        hasHeroArtwork = !heroArtworkUrl.isNullOrBlank(), showSeasonsSheet = showSeasonsSheet,
        showMoreDetailsSheet = showMoreDetailsSheet, rangeChunks = rangeChunks, selectedRangeIndex = selectedRangeIndex,
        callbacks = callbacks,
        onSelectRange = { idx -> selectedRangeIndex = idx; showSeasonsSheet = false },
        onDismissSeasonsSheet = { showSeasonsSheet = false },
        onDismissMoreDetailsSheet = { showMoreDetailsSheet = false },
        onOpenUri = { url -> runCatching { uriHandler.openUri(url) } },
        onEnsureNotificationPermission = ensureNotifPermission,
    )
}
