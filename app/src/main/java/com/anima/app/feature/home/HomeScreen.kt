package com.anima.app.feature.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anima.app.core.data.ContinueWatchingItem
import com.anima.app.core.designsystem.components.MonochromePill
import com.anima.app.core.designsystem.components.PillTone
import com.anima.app.core.designsystem.theme.AnimaColors
import com.anima.app.core.model.AnimeCard
import com.anima.app.core.model.AudioCategory
import com.anima.app.core.model.CanonicalIds
import org.koin.androidx.compose.koinViewModel

@Composable
fun HomeRoute(
    bottomContentPadding: PaddingValues,
    scrollToTopTick: Int = 0,
    onAnimeClick: (animeId: String, sharedKeyPrefix: String?) -> Unit,
    onWatchClick: (
        animeId: String,
        episodeNumber: Int,
        episodeId: String?,
        category: AudioCategory,
        resumePositionMs: Long?,
    ) -> Unit,
    onExploreRailClick: ((railKey: String) -> Unit)? = null,
    viewModel: HomeViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is HomeEffect.ShowMessage -> snackbarHostState.showSnackbar(effect.message)
            }
        }
    }

    HomeScreen(
        state = state,
        bottomContentPadding = bottomContentPadding,
        scrollToTopTick = scrollToTopTick,
        snackbarHostState = snackbarHostState,
        onRefresh = viewModel::refresh,
        onPrefetchDetail = viewModel::prefetchDetail,
        onToggleSpotlightLibrary = viewModel::toggleSpotlightLibrary,
        onRemoveContinueWatching = viewModel::removeContinueWatching,
        onMarkContinueWatchingCompleted = viewModel::markContinueWatchingCompleted,
        onExploreRailClick = onExploreRailClick,
        onAnimeClick = onAnimeClick,
        onWatchClick = onWatchClick,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    state: HomeUiState,
    bottomContentPadding: PaddingValues,
    scrollToTopTick: Int = 0,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    onRefresh: () -> Unit,
    onPrefetchDetail: (String, CanonicalIds?) -> Unit,
    onToggleSpotlightLibrary: (AnimeCard) -> Unit,
    onRemoveContinueWatching: (ContinueWatchingItem) -> Unit = {},
    onMarkContinueWatchingCompleted: (ContinueWatchingItem) -> Unit = {},
    onExploreRailClick: ((railKey: String) -> Unit)? = null,
    onAnimeClick: (animeId: String, sharedKeyPrefix: String?) -> Unit,
    onWatchClick: (
        animeId: String,
        episodeNumber: Int,
        episodeId: String?,
        category: AudioCategory,
        resumePositionMs: Long?,
    ) -> Unit,
) {
    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val listState = rememberLazyListState()
    var activeCwSheetItem by remember { mutableStateOf<ContinueWatchingItem?>(null) }
    var activePosterSheetAnime by remember { mutableStateOf<AnimeCard?>(null) }

    LaunchedEffect(scrollToTopTick) {
        if (scrollToTopTick > 0) {
            listState.animateScrollToItem(0)
        }
    }
    val historyByAnimeId = remember(state.continueWatching) {
        state.continueWatching.associateBy { it.primaryId }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AnimaColors.Background),
    ) {
        PullToRefreshBox(
            isRefreshing = state.isRefreshing,
            onRefresh = onRefresh,
            modifier = Modifier.fillMaxSize(),
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    bottom = bottomContentPadding.calculateBottomPadding() + 24.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                if (state.isLoading && state.feeds == null) {
                    homeLoadingSkeletonItems(
                        continueWatching = state.continueWatching,
                        onContinueWatchingClick = { item ->
                            onWatchClick(
                                item.primaryId,
                                item.targetEpisodeNumber,
                                null,
                                AudioCategory.fromWire(item.category),
                                if (item.isUpNext) null else item.entry.positionMs.takeIf { it > 0L },
                            )
                        },
                        onContinueWatchingLongClick = { item -> activeCwSheetItem = item },
                    )
                } else {
                    val feeds = state.feeds
                    if (feeds == null && state.errorMessage != null) {
                        item(key = "error_state", contentType = "error") {
                            HomeErrorBanner(
                                message = state.errorMessage,
                                onRetry = onRefresh,
                            )
                        }
                    }

                    if (feeds != null && feeds.heroSpotlight.isNotEmpty()) {
                        item(key = "hero_spotlight", contentType = "hero") {
                            HeroSpotlightPager(
                                spotlight = feeds.heroSpotlight,
                                savedAnimeIds = state.savedAnimeIds,
                                historyByAnimeId = historyByAnimeId,
                                listState = listState,
                                onPageSettled = { anime -> onPrefetchDetail(anime.id, anime.ids) },
                                onWatchClick = { anime, resumeItem ->
                                    if (resumeItem != null) {
                                        onWatchClick(
                                            anime.id,
                                            resumeItem.targetEpisodeNumber,
                                            null,
                                            AudioCategory.fromWire(resumeItem.category),
                                            if (resumeItem.isUpNext) null else resumeItem.entry.positionMs.takeIf { it > 0L },
                                        )
                                    } else {
                                        onWatchClick(anime.id, 1, null, AudioCategory.SUB, null)
                                    }
                                },
                                onDetailsClick = { anime ->
                                    onPrefetchDetail(anime.id, anime.ids)
                                    onAnimeClick(anime.id, null)
                                },
                                onToggleLibrary = onToggleSpotlightLibrary,
                            )
                        }
                    }

                    if (state.continueWatching.isNotEmpty()) {
                        item(key = "continue_watching", contentType = "continue_watching") {
                            ContinueWatchingRail(
                                items = state.continueWatching,
                                onEntryClick = { item ->
                                    onWatchClick(
                                        item.primaryId,
                                        item.targetEpisodeNumber,
                                        null,
                                        AudioCategory.fromWire(item.category),
                                        if (item.isUpNext) null else item.entry.positionMs.takeIf { it > 0L },
                                    )
                                },
                                onEntryLongClick = { item -> activeCwSheetItem = item },
                            )
                        }
                    }

                    if (feeds != null) {
                        val rails = listOf(
                            Triple("Trending Now", "trending", feeds.trending),
                            Triple("Popular This Season", "season", feeds.seasonal),
                            Triple("Top Rated", "top_rated", feeds.topRated),
                            Triple("Movies", "movies", feeds.movies),
                            Triple("Most Popular", "popular", feeds.popular),
                            Triple("Upcoming", "upcoming", feeds.upcoming),
                        )
                        rails.forEach { (title, prefix, items) ->
                            if (items.isNotEmpty()) {
                                item(key = "rail_$prefix", contentType = "poster_rail") {
                                    AnimePosterRail(
                                        title = title,
                                        prefix = prefix,
                                        items = items,
                                        savedAnimeIds = state.savedAnimeIds,
                                        showRankBadges = prefix == "trending",
                                        onSeeAllClick = onExploreRailClick?.let { cb -> { cb(prefix) } },
                                        onAnimeClick = { anime ->
                                            onPrefetchDetail(anime.id, anime.ids)
                                            onAnimeClick(anime.id, prefix)
                                        },
                                        onAnimeLongClick = { anime ->
                                            onPrefetchDetail(anime.id, anime.ids)
                                            activePosterSheetAnime = anime
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Top status-bar scrim ensuring clock & battery stay crisp over bright hero artwork
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(statusBarTop + 34.dp)
                .background(
                    Brush.verticalGradient(
                        0.0f to AnimaColors.Background.copy(alpha = 0.78f),
                        1.0f to Color.Transparent,
                    ),
                ),
        )

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = bottomContentPadding.calculateBottomPadding() + 8.dp),
        )
    }

    activeCwSheetItem?.let { item ->
        ContinueWatchingActionSheet(
            item = item,
            onDismiss = { activeCwSheetItem = null },
            onPlay = {
                onWatchClick(
                    item.primaryId,
                    item.targetEpisodeNumber,
                    null,
                    AudioCategory.fromWire(item.category),
                    if (item.isUpNext) null else item.entry.positionMs.takeIf { it > 0L },
                )
            },
            onOpenDetails = {
                onPrefetchDetail(item.primaryId, null)
                onAnimeClick(item.primaryId, null)
            },
            onMarkCompleted = { onMarkContinueWatchingCompleted(item) },
            onRemove = { onRemoveContinueWatching(item) },
        )
    }

    activePosterSheetAnime?.let { anime ->
        PosterQuickActionSheet(
            anime = anime,
            isSaved = anime.id in state.savedAnimeIds,
            onDismiss = { activePosterSheetAnime = null },
            onOpenDetails = {
                onPrefetchDetail(anime.id, anime.ids)
                onAnimeClick(anime.id, null)
            },
            onWatchNow = {
                onWatchClick(anime.id, 1, null, AudioCategory.SUB, null)
            },
            onToggleLibrary = { onToggleSpotlightLibrary(anime) },
        )
    }
}

@Composable
private fun HomeErrorBanner(
    message: String,
    onRetry: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(horizontal = 24.dp, vertical = 80.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodyLarge,
                color = AnimaColors.TextSecondary,
            )
            MonochromePill(
                text = "Retry",
                tone = PillTone.Selected,
                onClick = onRetry,
            )
        }
    }
}
