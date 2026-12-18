package com.anima.app.feature.details

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import com.anima.app.core.data.MergedEpisode
import com.anima.app.core.data.WatchlistStatus
import com.anima.app.core.designsystem.theme.AnimaColors
import com.anima.app.core.model.AudioCategory
import com.anima.app.feature.details.components.DetailsContentBody
import kotlinx.coroutines.launch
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
                is DetailsEffect.ShowMessage -> {
                    val undoId = effect.undoId
                    if (undoId != null) {
                        val result = snackbarHostState.showSnackbar(
                            message = effect.message,
                            actionLabel = "Undo",
                            duration = SnackbarDuration.Long,
                        )
                        if (result == SnackbarResult.ActionPerformed) {
                            viewModel.undoAction(undoId)
                        }
                    } else {
                        snackbarHostState.showSnackbar(effect.message)
                    }
                }
            }
        }
    }

    DetailsScreen(
        animeId = animeId,
        sharedKeyPrefix = sharedKeyPrefix,
        state = state,
        snackbarHostState = snackbarHostState,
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
        onDownloadAll = viewModel::openBatchDownloadSheet,
        onSelectDownloadPickerCategory = viewModel::selectDownloadPickerCategory,
        onPickDownloadCandidate = viewModel::startDownloadFromPicker,
        onDismissDownloadPicker = viewModel::dismissEpisodeDownloadPicker,
        onStartBatchDownload = viewModel::startBatchDownload,
        onDismissBatchDownload = viewModel::dismissBatchDownloadSheet,
    )
}

@Composable
fun DetailsScreen(
    animeId: String,
    sharedKeyPrefix: String? = null,
    state: DetailsUiState,
    snackbarHostState: SnackbarHostState,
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
    onRetryLoad: () -> Unit,
    onToggleSynopsis: () -> Unit,
    onToggleWatchlist: () -> Unit,
    onSetWatchlistStatus: (WatchlistStatus?) -> Unit,
    onSetWatchlistPickerVisible: (Boolean) -> Unit,
    onSelectSeason: (String) -> Unit,
    onRefreshEpisodes: () -> Unit,
    onToggleEpisodeWatched: (MergedEpisode) -> Unit,
    onMarkPreviousWatched: (MergedEpisode) -> Unit,
    onEpisodeDownloadClick: (MergedEpisode) -> Unit,
    onDeleteEpisodeDownload: (Int) -> Unit,
    onDownloadAll: () -> Unit,
    onSelectDownloadPickerCategory: (AudioCategory?) -> Unit,
    onPickDownloadCandidate: (DownloadStreamCandidate) -> Unit,
    onDismissDownloadPicker: () -> Unit,
    onStartBatchDownload: (AudioCategory, String, List<MergedEpisode>) -> Unit,
    onDismissBatchDownload: () -> Unit,
) {
    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val listState = rememberLazyListState()
    val uriHandler = LocalUriHandler.current
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    fun ensureNotifPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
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
    var heroCtaBottomPx by remember(animeId) { mutableIntStateOf(0) }
    val screenScope = rememberCoroutineScope()

    val containerSize = LocalWindowInfo.current.containerSize
    val density = LocalDensity.current
    val screenWidthDp = with(density) { containerSize.width.toDp().value }
    val screenHeightDp = with(density) { containerSize.height.toDp() }
    val isLandscape = screenWidthDp > screenHeightDp.value
    val usableBanner = remember(state.detail?.banner) {
        state.detail?.banner?.takeIf { !it.contains("/anime/banner/", ignoreCase = true) }
    }
    val heroArtworkUrl = if (isLandscape) {
        usableBanner ?: state.detail?.poster ?: state.detail?.banner
    } else {
        state.detail?.poster ?: usableBanner ?: state.detail?.banner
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
    val isHeroCollapsed = remember {
        derivedStateOf {
            if (listState.firstVisibleItemIndex > 0) {
                true
            } else {
                val threshold = if (heroHeightPx > 0) (heroHeightPx - statusBarPx - 56f).coerceAtLeast(180f) else 380f
                listState.firstVisibleItemScrollOffset >= threshold
            }
        }
    }
    val backdropParallaxPx = remember {
        derivedStateOf {
            if (listState.firstVisibleItemIndex == 0) listState.firstVisibleItemScrollOffset * 0.35f else 0f
        }
    }

    val allEpisodes = state.episodes
    val rangeChunks = remember(allEpisodes, state.episodePages) {
        if (state.episodePages.isNotEmpty()) state.episodePages.map { it.episodes } else allEpisodes.chunked(EPISODE_PAGE_SIZE)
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
            state.detail == null && state.errorMessage != null -> DetailsErrorState(state.errorMessage, onRetryLoad)
            state.detail != null -> {
                val detail = state.detail
                val safeRangeIndex = selectedRangeIndex.coerceIn(0, (rangeChunks.size - 1).coerceAtLeast(0))
                val hasRecs = detail.recommendations.isNotEmpty()
                val currentTab = if (!hasRecs && activeTab == DetailsTab.MORE_LIKE_THIS) DetailsTab.EPISODES else activeTab

                val playbackAnimeId = state.activePlaybackAnimeId
                val mainSeasonCount = state.seasonChips.count { it.isMainSeason }
                val ctaState = remember(
                    detail,
                    state.activeSeasonDetail,
                    allEpisodes,
                    state.watchHistory,
                    state.seasonChips,
                ) {
                    resolveDetailsCta(
                        detail = detail,
                        activeSeasonDetail = state.activeSeasonDetail,
                        episodes = allEpisodes,
                        watchHistory = state.watchHistory,
                        seasonShortLabel = if (mainSeasonCount > 1) {
                            state.seasonChips.firstOrNull { it.isCurrent }?.shortSeasonLabel
                        } else {
                            null
                        },
                    )
                }
                val triggerPrimaryPlay = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    if (!ctaState.isPlayable) {
                        ctaState.infoMessage?.let { message ->
                            screenScope.launch { snackbarHostState.showSnackbar(message) }
                        }
                    } else {
                        onPlayEpisode(
                            playbackAnimeId,
                            ctaState.episode?.number ?: 1,
                            ctaState.episode?.id,
                            state.preferredCategory,
                            ctaState.resumePositionMs,
                            false,
                            false,
                        )
                    }
                }

                DetailsContentBody(
                    animeId = animeId,
                    detail = detail,
                    state = state,
                    listState = listState,
                    navBarBottom = navBarBottom,
                    ctaState = ctaState,
                    atmosphericTint = atmosphericTint,
                    currentTab = currentTab,
                    hasRecommendations = hasRecs,
                    rangeChunks = rangeChunks,
                    safeRangeIndex = safeRangeIndex,
                    sortDescending = sortDescending,
                    compactGridMode = compactGridMode,
                    showSortMenu = showSortMenu,
                    backdropParallaxProvider = { backdropParallaxPx.value },
                    context = context,
                    onHeroHeightMeasured = { h -> heroHeightPx = h },
                    onHeroCtaBottomMeasured = { bottom -> heroCtaBottomPx = bottom },
                    onPrimaryPlayClick = triggerPrimaryPlay,
                    onUnreleasedEpisodeClick = { episode ->
                        val dateLabel = episodeReleaseLabel(episode, state.activeSeasonDetail ?: detail)
                        val message = if (dateLabel != null) {
                            "Episode ${episode.number} airs $dateLabel"
                        } else {
                            "Episode ${episode.number} hasn't aired yet"
                        }
                        screenScope.launch { snackbarHostState.showSnackbar(message) }
                    },
                    onSelectTab = { activeTab = it },
                    onToggleSynopsis = onToggleSynopsis,
                    onToggleWatchlist = onToggleWatchlist,
                    onSetWatchlistPickerVisible = onSetWatchlistPickerVisible,
                    onOpenTrailer = { url -> runCatching { uriHandler.openUri(url) } },
                    onOpenMoreDetails = { showMoreDetailsSheet = true },
                    onSelectSeason = onSelectSeason,
                    onOpenSeasonPicker = { showSeasonsSheet = true },
                    onDismissSortMenu = { showSortMenu = false },
                    onOpenSortMenu = { showSortMenu = true },
                    onSelectSortOrder = { desc -> sortDescending = desc; showSortMenu = false },
                    onToggleGridMode = { compactGridMode = !compactGridMode; showSortMenu = false },
                    onRefreshEpisodes = { showSortMenu = false; onRefreshEpisodes() },
                    onDownloadAll = onDownloadAll,
                    onPlayEpisode = onPlayEpisode,
                    onEpisodeDownloadClick = onEpisodeDownloadClick,
                    onDeleteEpisodeDownload = onDeleteEpisodeDownload,
                    onToggleEpisodeWatched = onToggleEpisodeWatched,
                    onMarkPreviousWatched = onMarkPreviousWatched,
                    onNavigateToDetails = onNavigateToDetails,
                    onEnsureNotificationPermission = ::ensureNotifPermission,
                )

                // Sticky bar appears only once the hero CTA has scrolled fully
                // off the top — measured in dp, never raw pixels, so two Play
                // buttons are never on screen together on any density.
                val heroCtaBottomDp = with(density) {
                    (if (heroCtaBottomPx > 0) heroCtaBottomPx else heroHeightPx)
                        .toDp()
                }
                val showStickyBar = remember(heroCtaBottomDp) {
                    derivedStateOf {
                        if (listState.firstVisibleItemIndex > 0) {
                            true
                        } else {
                            val scrollOffsetDp = with(density) {
                                listState.firstVisibleItemScrollOffset.toDp()
                            }
                            heroCtaBottomDp > 0.dp && scrollOffsetDp >= heroCtaBottomDp
                        }
                    }
                }
                DetailsStickyCtaBar(
                    visible = showStickyBar.value,
                    ctaLabel = ctaState.label,
                    ctaPlayable = ctaState.isPlayable,
                    isSaved = state.watchlistStatus != null,
                    onPlayClick = triggerPrimaryPlay,
                    onBookmarkClick = onToggleWatchlist,
                    onDownloadAllClick = { ensureNotifPermission(); onDownloadAll() },
                )
            }
        }

        DetailsTopToolbar(
            statusBarTop = statusBarTop,
            screenHeight = screenHeightDp,
            title = state.displayTopBarTitle,
            logoUrl = state.detail?.logoUrl,
            isHeroCollapsed = isHeroCollapsed.value,
            cinematicBackdrop = cinematicBackdrop,
            useCinematicHeader = backgroundMode == DetailsBackgroundMode.CINEMATIC && cinematicBackdrop != null,
            headerBackgroundColor = if (backgroundMode == DetailsBackgroundMode.DOMINANT_COLOR) atmosphericTint else AnimaColors.Background,
            onBack = onBack,
        )

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.navigationBars).padding(bottom = 72.dp),
        )
    }

    DetailsOverlaysCoordinator(
        state = state,
        cinematicBackdrop = cinematicBackdrop,
        dominantTint = atmosphericTint,
        hasHeroArtwork = !heroArtworkUrl.isNullOrBlank(),
        showSeasonsSheet = showSeasonsSheet,
        showMoreDetailsSheet = showMoreDetailsSheet,
        rangeChunks = rangeChunks,
        selectedRangeIndex = selectedRangeIndex,
        onSelectRange = { idx -> selectedRangeIndex = idx; showSeasonsSheet = false },
        onDismissSeasonsSheet = { showSeasonsSheet = false },
        onDismissMoreDetailsSheet = { showMoreDetailsSheet = false },
        onSelectSeason = onSelectSeason,
        onNavigateToDetails = onNavigateToDetails,
        onOpenUri = { url -> runCatching { uriHandler.openUri(url) } },
        onPlayEpisode = { _, ep ->
            onPlayEpisode(
                state.activePlaybackAnimeId,
                ep.number,
                ep.id,
                state.preferredCategory,
                ep.watchPositionMs.takeIf { it > 0L },
                false,
                false,
            )
        },
        onSelectDownloadPickerCategory = onSelectDownloadPickerCategory,
        onPickDownloadCandidate = { candidate -> ensureNotifPermission(); onPickDownloadCandidate(candidate) },
        onDismissDownloadPicker = onDismissDownloadPicker,
        onStartBatchDownload = { cat, qual, eps -> ensureNotifPermission(); onStartBatchDownload(cat, qual, eps) },
        onDismissBatchDownload = onDismissBatchDownload,
        onSetWatchlistStatus = onSetWatchlistStatus,
        onSetWatchlistPickerVisible = onSetWatchlistPickerVisible,
    )
}
