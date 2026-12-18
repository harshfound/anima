package com.anima.app.feature.library

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anima.app.core.common.Formatters
import com.anima.app.core.data.DownloadEntity
import com.anima.app.core.data.WatchlistEntity
import com.anima.app.core.designsystem.theme.AnimaColors
import com.anima.app.core.model.AudioCategory
import com.anima.app.core.model.WatchlistStatus
import org.koin.androidx.compose.koinViewModel

@Composable
fun LibraryRoute(
    bottomContentPadding: PaddingValues,
    scrollToTopTick: Int = 0,
    onAnimeClick: (String) -> Unit,
    onResumePlay: (
        animeId: String,
        episodeNumber: Int,
        episodeId: String?,
        category: AudioCategory,
        resumePositionMs: Long?,
    ) -> Unit,
    viewModel: LibraryViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LibraryScreen(
        state = state,
        bottomContentPadding = bottomContentPadding,
        scrollToTopTick = scrollToTopTick,
        onSelectTab = viewModel::selectTab,
        onToggleViewMode = viewModel::toggleViewMode,
        onCycleSort = viewModel::cycleSort,
        onSelectStatusFilter = viewModel::selectStatusFilter,
        onToggleSearch = viewModel::toggleSearchVisibility,
        onSearchQueryChange = viewModel::updateSearchQuery,
        onUpdateWatchlistStatus = viewModel::updateWatchlistStatus,
        onStepEpisodesWatched = viewModel::stepEpisodesWatched,
        onRemoveWatchlist = viewModel::removeFromWatchlist,
        onRemoveHistory = viewModel::removeHistoryEntry,
        onClearHistory = viewModel::clearHistory,
        onToggleDownloadAction = viewModel::togglePauseOrRetryDownload,
        onPauseAllDownloads = viewModel::pauseAllDownloads,
        onResumeAllDownloads = viewModel::resumeAllDownloads,
        onDeleteDownload = viewModel::deleteDownload,
        onDeleteAnimeDownloads = viewModel::deleteAnimeDownloads,
        onClearAllDownloads = viewModel::clearAllDownloads,
        onAnimeClick = onAnimeClick,
        onResumePlay = onResumePlay,
    )
}

@Composable
fun LibraryScreen(
    state: LibraryUiState,
    bottomContentPadding: PaddingValues,
    scrollToTopTick: Int = 0,
    onSelectTab: (LibraryTab) -> Unit,
    onToggleViewMode: () -> Unit,
    onCycleSort: () -> Unit,
    onSelectStatusFilter: (WatchlistStatus?) -> Unit,
    onToggleSearch: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onUpdateWatchlistStatus: (WatchlistEntity, WatchlistStatus) -> Unit,
    onStepEpisodesWatched: (WatchlistEntity, Int) -> Unit,
    onRemoveWatchlist: (String) -> Unit,
    onRemoveHistory: (String) -> Unit,
    onClearHistory: () -> Unit,
    onToggleDownloadAction: (DownloadEntity) -> Unit,
    onPauseAllDownloads: () -> Unit,
    onResumeAllDownloads: () -> Unit,
    onDeleteDownload: (String) -> Unit,
    onDeleteAnimeDownloads: (String) -> Unit,
    onClearAllDownloads: () -> Unit,
    onAnimeClick: (String) -> Unit,
    onResumePlay: (
        animeId: String,
        episodeNumber: Int,
        episodeId: String?,
        category: AudioCategory,
        resumePositionMs: Long?,
    ) -> Unit,
) {
    val listState = rememberLazyListState()
    val gridState = rememberLazyGridState()
    val listBottomPadding = bottomContentPadding.calculateBottomPadding() + 24.dp

    var managingEntryId by remember { mutableStateOf<String?>(null) }
    val managingEntry = remember(managingEntryId, state.watchlistEntries) {
        managingEntryId?.let { id -> state.watchlistEntries.firstOrNull { it.primaryId == id } }
    }
    var confirmClearHistory by remember { mutableStateOf(false) }

    LaunchedEffect(scrollToTopTick) {
        if (scrollToTopTick > 0) {
            listState.animateScrollToItem(0)
            gridState.animateScrollToItem(0)
        }
    }

    if (confirmClearHistory) {
        AlertDialog(
            onDismissRequest = { confirmClearHistory = false },
            containerColor = Color(0xFF141418),
            titleContentColor = AnimaColors.TextPrimary,
            textContentColor = AnimaColors.TextSecondary,
            title = { Text("Clear Watch History?", fontWeight = FontWeight.Bold) },
            text = { Text("Remove all ${state.historyEntries.size} recent playback entries from history?") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmClearHistory = false
                        onClearHistory()
                    },
                ) {
                    Text("Clear", color = AnimaColors.SemanticError, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearHistory = false }) {
                    Text("Cancel", color = AnimaColors.TextSecondary)
                }
            },
        )
    }

    managingEntry?.let { entry ->
        WatchlistManageBottomSheet(
            entry = entry,
            onDismiss = { managingEntryId = null },
            onSelectStatus = { nextStatus -> onUpdateWatchlistStatus(entry, nextStatus) },
            onStepEpisode = { delta -> onStepEpisodesWatched(entry, delta) },
            onOpenDetails = {
                managingEntryId = null
                onAnimeClick(entry.primaryId)
            },
            onRemove = {
                managingEntryId = null
                onRemoveWatchlist(entry.primaryId)
            },
        )
    }

    val summaryText = remember(state.watchlistEntries.size, state.totalCompletedEpisodes, state.totalDownloadedBytes) {
        buildList {
            if (state.watchlistEntries.isNotEmpty()) add("${state.watchlistEntries.size} tracked")
            if (state.totalCompletedEpisodes > 0) add("${state.totalCompletedEpisodes} offline")
            if (state.totalDownloadedBytes > 0L) add(Formatters.formatBytes(state.totalDownloadedBytes))
        }.joinToString(" · ")
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AnimaColors.Background)
            .windowInsetsPadding(WindowInsets.statusBars),
    ) {
        LibraryTopHeader(
            summaryText = summaryText,
            state = state,
            onToggleSearch = onToggleSearch,
            onRequestClearHistory = { confirmClearHistory = true },
            onCycleSort = onCycleSort,
            onToggleViewMode = onToggleViewMode,
        )
        LibrarySearchField(
            visible = state.isSearchVisible,
            query = state.searchQuery,
            selectedTabLabel = state.selectedTab.label,
            onQueryChange = onSearchQueryChange,
        )
        LibraryUnderlineTabBar(
            selectedTab = state.selectedTab,
            tabCounts = state.tabCounts,
            onSelectTab = onSelectTab,
        )
        Spacer(modifier = Modifier.height(10.dp))

        when (state.selectedTab) {
            LibraryTab.DOWNLOADS -> LibraryDownloadsSection(
                state = state,
                listState = listState,
                bottomPadding = listBottomPadding,
                onPauseAllDownloads = onPauseAllDownloads,
                onResumeAllDownloads = onResumeAllDownloads,
                onClearAllDownloads = onClearAllDownloads,
                onToggleDownloadAction = onToggleDownloadAction,
                onDeleteDownload = onDeleteDownload,
                onDeleteAnimeDownloads = onDeleteAnimeDownloads,
                onAnimeClick = onAnimeClick,
                onResumePlay = onResumePlay,
            )

            LibraryTab.HISTORY -> LibraryHistoryTabContent(
                state = state,
                listState = listState,
                listBottomPadding = listBottomPadding,
                onAnimeClick = onAnimeClick,
                onResumePlay = onResumePlay,
                onRemoveHistory = onRemoveHistory,
            )

            LibraryTab.WATCHLIST -> LibraryWatchlistTabContent(
                state = state,
                listState = listState,
                gridState = gridState,
                listBottomPadding = listBottomPadding,
                onSelectStatusFilter = onSelectStatusFilter,
                onAnimeClick = onAnimeClick,
                onOpenManageSheet = { managingEntryId = it },
                onStepEpisodesWatched = onStepEpisodesWatched,
            )
        }
    }
}
