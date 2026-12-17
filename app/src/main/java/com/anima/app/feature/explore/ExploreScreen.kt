package com.anima.app.feature.explore

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anima.app.core.designsystem.components.MonochromePill
import com.anima.app.core.designsystem.components.PillTone
import com.anima.app.core.designsystem.components.PosterCard
import com.anima.app.core.designsystem.components.PosterCardShimmer
import com.anima.app.core.designsystem.theme.AnimaColors
import com.anima.app.core.model.AnimeFormat
import com.anima.app.core.model.AnimeSeason
import com.anima.app.core.model.CatalogSort
import com.anima.app.navigation.ExploreRailPreset
import org.koin.androidx.compose.koinViewModel

@Composable
fun ExploreRoute(
    bottomContentPadding: PaddingValues,
    scrollToTopTick: Int = 0,
    pendingPreset: ExploreRailPreset? = null,
    onConsumePreset: () -> Unit = {},
    onAnimeClick: (String) -> Unit,
    viewModel: ExploreViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    LaunchedEffect(pendingPreset) {
        if (pendingPreset != null) {
            viewModel.applyPreset(
                sort = pendingPreset.sort,
                format = pendingPreset.format,
                season = pendingPreset.season,
                year = pendingPreset.year,
            )
            onConsumePreset()
        }
    }

    ExploreScreen(
        state = state,
        bottomContentPadding = bottomContentPadding,
        scrollToTopTick = scrollToTopTick,
        onQueryChange = viewModel::onQueryChange,
        onSubmitQuery = { viewModel.submitSearchQuery() },
        onApplyRecentSearch = viewModel::applyRecentSearch,
        onClearRecentSearches = viewModel::clearRecentSearches,
        onToggleGenre = viewModel::toggleGenre,
        onToggleYear = viewModel::toggleYear,
        onToggleSeason = viewModel::toggleSeason,
        onToggleFormat = viewModel::toggleFormat,
        onSelectSort = viewModel::selectSort,
        onClearFilters = viewModel::clearFilters,
        onSetFilterSheetOpen = viewModel::setFilterSheetOpen,
        onRetry = viewModel::retry,
        onAnimeClick = onAnimeClick,
    )
}

@Composable
fun ExploreScreen(
    state: ExploreUiState,
    bottomContentPadding: PaddingValues,
    scrollToTopTick: Int = 0,
    onQueryChange: (String) -> Unit,
    onSubmitQuery: () -> Unit,
    onApplyRecentSearch: (String) -> Unit,
    onClearRecentSearches: () -> Unit,
    onToggleGenre: (String) -> Unit,
    onToggleYear: (Int) -> Unit,
    onToggleSeason: (AnimeSeason) -> Unit,
    onToggleFormat: (AnimeFormat) -> Unit,
    onSelectSort: (CatalogSort) -> Unit,
    onClearFilters: () -> Unit,
    onSetFilterSheetOpen: (Boolean) -> Unit,
    onRetry: () -> Unit,
    onAnimeClick: (String) -> Unit,
) {
    val filter = state.filter
    val gridState = rememberLazyGridState()

    LaunchedEffect(scrollToTopTick) {
        if (scrollToTopTick > 0) {
            gridState.animateScrollToItem(0)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AnimaColors.Background)
            .windowInsetsPadding(WindowInsets.statusBars),
    ) {
        ExploreSearchBarRow(
            query = filter.query,
            activeFilterCount = filter.activeFilterCount,
            onQueryChange = onQueryChange,
            onSubmitQuery = onSubmitQuery,
            onOpenFilters = { onSetFilterSheetOpen(true) },
        )

        if (filter.activeFilterCount > 0) {
            ExploreActiveFilterPills(
                filter = filter,
                onToggleGenre = onToggleGenre,
                onToggleFormat = onToggleFormat,
                onToggleSeason = onToggleSeason,
                onToggleYear = onToggleYear,
                onSelectSort = onSelectSort,
                onClearFilters = onClearFilters,
            )
        }

        if (filter.query.isBlank() && state.recentSearches.isNotEmpty()) {
            ExploreRecentSearchesSection(
                recentSearches = state.recentSearches,
                onApplyRecentSearch = onApplyRecentSearch,
                onClearRecentSearches = onClearRecentSearches,
            )
        }

        val gridContentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 4.dp,
            bottom = bottomContentPadding.calculateBottomPadding() + 24.dp,
        )

        when {
            state.isLoading -> {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = gridContentPadding,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    items(12, key = { "search_s_$it" }, contentType = { "poster_shimmer" }) {
                        PosterCardShimmer(width = null)
                    }
                }
            }

            state.errorMessage != null && state.results.isEmpty() -> {
                Box(
                    modifier = Modifier.fillMaxSize().padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = state.errorMessage,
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

            state.results.isEmpty() -> {
                Box(
                    modifier = Modifier.fillMaxSize().padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "No matching anime found",
                        style = MaterialTheme.typography.bodyMedium,
                        color = AnimaColors.TextMuted,
                    )
                }
            }

            else -> {
                LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Fixed(3),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = gridContentPadding,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    items(
                        items = state.results,
                        key = { it.id },
                        contentType = { "search_poster" },
                    ) { anime ->
                        PosterCard(
                            anime = anime,
                            width = null,
                            sharedElementPrefix = "search",
                            onClick = { onAnimeClick(anime.id) },
                        )
                    }
                }
            }
        }
    }

    if (state.isFilterSheetOpen) {
        ExploreFilterSheet(
            filter = filter,
            onSelectSort = onSelectSort,
            onToggleFormat = onToggleFormat,
            onToggleSeason = onToggleSeason,
            onToggleGenre = onToggleGenre,
            onToggleYear = onToggleYear,
            onClearFilters = onClearFilters,
            onDismiss = { onSetFilterSheetOpen(false) },
        )
    }
}
