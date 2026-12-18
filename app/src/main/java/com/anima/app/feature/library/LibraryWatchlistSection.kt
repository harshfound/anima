package com.anima.app.feature.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.anima.app.core.data.WatchlistEntity
import com.anima.app.core.designsystem.components.AnimaFilterChip
import com.anima.app.core.designsystem.components.PosterCard
import com.anima.app.core.model.WatchlistStatus
import java.util.Locale

@Composable
internal fun LibraryWatchlistTabContent(
    state: LibraryUiState,
    listState: LazyListState,
    gridState: LazyGridState,
    listBottomPadding: Dp,
    onSelectStatusFilter: (WatchlistStatus?) -> Unit,
    onAnimeClick: (String) -> Unit,
    onOpenManageSheet: (String) -> Unit,
    onStepEpisodesWatched: (WatchlistEntity, Int) -> Unit,
) {
    if (state.watchlistEntries.isNotEmpty()) {
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            modifier = Modifier.padding(bottom = 10.dp),
        ) {
            item(key = "status_all", contentType = "watchlist_filter") {
                AnimaFilterChip(
                    label = "All (${state.watchlistEntries.size})",
                    selected = state.statusFilter == null,
                    onClick = { onSelectStatusFilter(null) },
                )
            }
            items(
                items = WatchlistStatus.entries,
                key = { it.name },
                contentType = { "watchlist_filter" },
            ) { status ->
                val cnt = state.statusCounts[status] ?: 0
                if (cnt > 0 || state.statusFilter == status) {
                    AnimaFilterChip(
                        label = "${status.label} ($cnt)",
                        selected = state.statusFilter == status,
                        onClick = { onSelectStatusFilter(status) },
                    )
                }
            }
        }
    }

    val entries = state.filteredWatchlist
    when {
        entries.isEmpty() -> LibraryEmptyState(
            title = when {
                state.searchQuery.isNotBlank() -> "No titles matching \"${state.searchQuery}\""
                state.statusFilter != null -> "No ${state.statusFilter.label.lowercase(Locale.US)} titles"
                else -> "Your Library is empty"
            },
            subtitle = if (state.watchlistEntries.isEmpty()) {
                "Bookmark anime from any detail page or schedule card to track them here."
            } else {
                "Clear filters or switch status to view all tracked series."
            },
        )

        state.isGridView -> LazyVerticalGrid(
            state = gridState,
            columns = GridCells.Fixed(3),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = listBottomPadding),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            items(
                items = state.filteredCards,
                key = { it.id },
                contentType = { "watchlist_grid" },
            ) { card ->
                PosterCard(
                    anime = card,
                    width = null,
                    sharedElementPrefix = "library",
                    isSaved = false,
                    onClick = { onAnimeClick(card.id) },
                    onLongClick = { onOpenManageSheet(card.id) },
                )
            }
        }

        else -> LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = listBottomPadding),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(
                items = entries,
                key = { it.primaryId },
                contentType = { "watchlist_list" },
            ) { entry ->
                WatchlistRowCard(
                    entry = entry,
                    onClick = { onAnimeClick(entry.primaryId) },
                    onQuickActionsClick = { onOpenManageSheet(entry.primaryId) },
                    onBumpEpisode = { onStepEpisodesWatched(entry, 1) },
                )
            }
        }
    }
}
