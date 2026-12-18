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
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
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
import com.anima.app.core.data.WatchlistStatus
import com.anima.app.core.model.AnimeCard
import com.anima.app.core.model.AnimeStatus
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
    onOpenExtensions: (() -> Unit)? = null,
    viewModel: HomeViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is HomeEffect.ShowMessage -> {
                    val result = snackbarHostState.showSnackbar(
                        message = effect.message,
                        actionLabel = effect.actionLabel,
                        duration = SnackbarDuration.Short,
                    )
                    if (result == SnackbarResult.ActionPerformed) {
                        effect.onAction?.invoke()
                    }
                }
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
        onOpenExtensions = onOpenExtensions,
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
    onOpenExtensions: (() -> Unit)? = null,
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

    // Dedupe across hero + rails: a title appears once on Home.
    // Completed/dropped titles leave discovery rails. Most Popular is
    // deleted (synonym of Trending/Seasonal popularity sorts).
    val homeContent = remember(state.feeds, state.watchlistStatuses) {
        val feeds = state.feeds
        if (feeds == null) {
            null
        } else {
            val excluded = state.watchlistStatuses
                .filterValues { it == WatchlistStatus.COMPLETED || it == WatchlistStatus.DROPPED }
                .keys
            val seen = mutableSetOf<String>()
            fun takeUnique(items: List<AnimeCard>): List<AnimeCard> =
                items.filter { it.id !in excluded && seen.add(it.id) }
            val hero = feeds.heroSpotlight
                .filter { it.id !in excluded }
                .distinctBy { it.id }
                .take(3)
                .also { slides -> slides.forEach { seen.add(it.id) } }
            val rails = listOf(
                Triple("Trending Now", "trending", takeUnique(feeds.trending)),
                Triple("Popular This Season", "season", takeUnique(feeds.seasonal)),
                Triple("Top Rated", "top_rated", takeUnique(feeds.topRated)),
                Triple("Movies", "movies", takeUnique(feeds.movies)),
                Triple("Upcoming", "upcoming", takeUnique(feeds.upcoming)),
            ).filter { it.third.isNotEmpty() }
            hero to rails
        }
    }
    val heroSpotlight = homeContent?.first.orEmpty()
    val discoveryRails = homeContent?.second.orEmpty()
    val hasAnyContent = heroSpotlight.isNotEmpty() ||
        discoveryRails.isNotEmpty() ||
        state.continueWatching.isNotEmpty()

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
                    if (feeds == null && state.errorMessage != null && state.continueWatching.isNotEmpty()) {
                        item(key = "error_state", contentType = "error") {
                            HomeErrorBanner(
                                message = state.errorMessage,
                                onRetry = onRefresh,
                            )
                        }
                    }

                    if (state.hasStreamSources == false) {
                        item(key = "no_sources_banner", contentType = "banner") {
                            HomeNoSourcesBanner(onOpenExtensions = onOpenExtensions)
                        }
                    }

                    val fetchedAt = feeds?.fetchedAtEpochMs ?: 0L
                    val staleAgeMs = System.currentTimeMillis() - fetchedAt
                    if (feeds != null && fetchedAt > 0L && staleAgeMs > STALE_FEED_THRESHOLD_MS) {
                        item(key = "stale_cue", contentType = "banner") {
                            Text(
                                text = "Updated ${formatFeedAge(staleAgeMs)} ago · Pull to refresh",
                                style = MaterialTheme.typography.bodySmall,
                                color = AnimaColors.TextSecondary,
                                modifier = Modifier.padding(horizontal = 16.dp),
                            )
                        }
                    }

                    if (heroSpotlight.isNotEmpty()) {
                        item(key = "hero_spotlight", contentType = "hero") {
                            HeroSpotlightPager(
                                spotlight = heroSpotlight,
                                savedAnimeIds = state.savedAnimeIds,
                                historyByAnimeId = historyByAnimeId,
                                listState = listState,
                                compact = state.continueWatching.isNotEmpty(),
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
                                    } else if (anime.status != AnimeStatus.NOT_YET_RELEASED) {
                                        onWatchClick(
                                            anime.id,
                                            1,
                                            null,
                                            watchCategoryFor(anime, state.preferredCategory),
                                            null,
                                        )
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

                    discoveryRails.forEach { (title, prefix, items) ->
                        item(key = "rail_$prefix", contentType = "poster_rail") {
                            AnimePosterRail(
                                title = title,
                                prefix = prefix,
                                items = items,
                                savedAnimeIds = state.savedAnimeIds,
                                showRankBadges = prefix == "trending",
                                showScoreBadges = prefix == "top_rated",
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

                    if (!hasAnyContent && !state.isLoading) {
                        item(key = "empty_state", contentType = "empty") {
                            HomeEmptyState(
                                hasError = state.errorMessage != null,
                                onRetry = onRefresh,
                            )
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
                if (anime.status != AnimeStatus.NOT_YET_RELEASED) {
                    onWatchClick(
                        anime.id,
                        1,
                        null,
                        watchCategoryFor(anime, state.preferredCategory),
                        null,
                    )
                }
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


private const val STALE_FEED_THRESHOLD_MS = 30L * 60L * 1000L

/** Preferred audio, falling back to SUB when no dub exists for the title. */
private fun watchCategoryFor(anime: AnimeCard, preferred: AudioCategory): AudioCategory =
    if (preferred == AudioCategory.DUB && !anime.hasDub) AudioCategory.SUB else preferred

private fun formatFeedAge(ageMs: Long): String {
    val minutes = ageMs / 60_000L
    return when {
        minutes < 60L -> "${minutes.coerceAtLeast(1L)}m"
        minutes < 24L * 60L -> "${minutes / 60L}h"
        else -> "${minutes / (24L * 60L)}d"
    }
}

@Composable
private fun HomeNoSourcesBanner(onOpenExtensions: (() -> Unit)?) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(horizontal = 16.dp)
            .padding(top = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "No stream sources installed yet",
            style = MaterialTheme.typography.titleMedium,
            color = AnimaColors.TextPrimary,
        )
        Text(
            text = "Browse freely — install a source add-on before you press Watch, " +
                "or playback will have nothing to play.",
            style = MaterialTheme.typography.bodyMedium,
            color = AnimaColors.TextSecondary,
        )
        if (onOpenExtensions != null) {
            MonochromePill(
                text = "Set up sources",
                tone = PillTone.Selected,
                onClick = onOpenExtensions,
            )
        }
    }
}

@Composable
private fun HomeEmptyState(
    hasError: Boolean,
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
                text = if (hasError) {
                    "Couldn't load your home feed."
                } else {
                    "Nothing here yet."
                },
                style = MaterialTheme.typography.titleMedium,
                color = AnimaColors.TextPrimary,
            )
            Text(
                text = if (hasError) {
                    "Check your connection and try again."
                } else {
                    "New and trending anime will appear here once the catalogue loads."
                },
                style = MaterialTheme.typography.bodyMedium,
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
