package com.anima.app.feature.library

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anima.app.R
import com.anima.app.core.data.DownloadEntity
import com.anima.app.core.data.WatchlistEntity
import com.anima.app.core.data.WatchlistStatus
import com.anima.app.core.designsystem.components.AnimaAsyncImage
import com.anima.app.core.designsystem.components.PosterCard
import com.anima.app.core.designsystem.theme.AnimaColors
import com.anima.app.core.download.OfflineDownloadHelper
import com.anima.app.core.model.AudioCategory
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

@OptIn(ExperimentalMaterial3Api::class)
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
            if (state.totalDownloadedBytes > 0L) add(OfflineDownloadHelper.formatBytes(state.totalDownloadedBytes))
        }.joinToString(" · ")
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AnimaColors.Background)
            .windowInsetsPadding(WindowInsets.statusBars),
    ) {
        // Header with Stats Summary, Search, Sort/View/Clear Controls
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Library",
                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                    color = AnimaColors.TextPrimary,
                )
                if (summaryText.isNotBlank()) {
                    Text(
                        text = summaryText,
                        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                        color = AnimaColors.TextSecondary,
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                LibraryGlassIconButton(
                    iconRes = if (state.isSearchVisible) R.drawable.ic_close else R.drawable.ic_search,
                    description = "Search Library",
                    active = state.isSearchVisible,
                    onClick = onToggleSearch,
                )

                if (state.selectedTab == LibraryTab.HISTORY && state.historyEntries.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .defaultMinSize(minHeight = 38.dp)
                            .clip(CircleShape)
                            .background(AnimaColors.SemanticError.copy(alpha = 0.12f))
                            .border(0.6.dp, AnimaColors.SemanticError.copy(alpha = 0.35f), CircleShape)
                            .clickable { confirmClearHistory = true }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "Clear",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = AnimaColors.SemanticError,
                        )
                    }
                } else if (state.selectedTab == LibraryTab.WATCHLIST) {
                    Row(
                        modifier = Modifier
                            .defaultMinSize(minHeight = 38.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.08f))
                            .border(0.6.dp, Color.White.copy(alpha = 0.18f), CircleShape)
                            .clickable(onClick = onCycleSort)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_sort),
                            contentDescription = "Sort",
                            tint = AnimaColors.TextSecondary,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = state.sort.label,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = AnimaColors.TextPrimary,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .defaultMinSize(minHeight = 38.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.08f))
                            .border(0.6.dp, Color.White.copy(alpha = 0.18f), CircleShape)
                            .clickable(onClick = onToggleViewMode)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = if (state.isGridView) "List" else "Grid",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = AnimaColors.TextPrimary,
                        )
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = state.isSearchVisible,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 10.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.White.copy(alpha = 0.07f))
                    .border(0.6.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 14.dp, vertical = 11.dp),
            ) {
                if (state.searchQuery.isEmpty()) {
                    Text(
                        text = "Filter ${state.selectedTab.label.lowercase()} by title...",
                        style = MaterialTheme.typography.bodySmall,
                        color = AnimaColors.TextMuted,
                    )
                }
                BasicTextField(
                    value = state.searchQuery,
                    onValueChange = onSearchQueryChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = AnimaColors.TextPrimary),
                    cursorBrush = SolidColor(AnimaColors.PrimaryAccent),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        // Underline Tab Bar matching Details
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                LibraryTab.entries.forEach { tab ->
                    val selected = state.selectedTab == tab
                    val count = state.tabCounts[tab] ?: 0
                    val label = if (count > 0) "${tab.label} ($count)" else tab.label
                    Column(
                        modifier = Modifier
                            .defaultMinSize(minHeight = 46.dp)
                            .clickable(role = Role.Tab) { onSelectTab(tab) }
                            .padding(vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Bottom,
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            ),
                            color = if (selected) AnimaColors.TextPrimary else AnimaColors.TextMuted,
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Box(
                            modifier = Modifier
                                .width(36.dp)
                                .height(2.5.dp)
                                .clip(CircleShape)
                                .background(if (selected) AnimaColors.PrimaryAccent else Color.Transparent),
                        )
                    }
                }
            }
            HorizontalDivider(thickness = 0.5.dp, color = AnimaColors.HairlineBorderSubtle)
        }

        Spacer(modifier = Modifier.height(10.dp))

        when (state.selectedTab) {
            LibraryTab.DOWNLOADS -> {
                LibraryDownloadsSection(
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
            }

            LibraryTab.HISTORY -> {
                if (state.historyEntries.isEmpty()) {
                    LibraryEmptyState(
                        title = if (state.searchQuery.isNotBlank()) "No matching history" else "No watch history yet",
                        subtitle = if (state.searchQuery.isNotBlank()) {
                            "Try another search query."
                        } else {
                            "Episodes you watch appear here with resume progress."
                        },
                    )
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = listBottomPadding),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(
                            items = state.historyEntries,
                            key = { it.primaryId },
                            contentType = { "history_row" },
                        ) { entry ->
                            HistoryRowCard(
                                entry = entry,
                                onPlayClick = {
                                    onResumePlay(
                                        entry.primaryId,
                                        entry.episodeNumber,
                                        null,
                                        AudioCategory.fromWire(entry.category),
                                        entry.positionMs.takeIf { it > 0L },
                                    )
                                },
                                onDetailsClick = { onAnimeClick(entry.primaryId) },
                                onDeleteClick = { onRemoveHistory(entry.primaryId) },
                            )
                        }
                    }
                }
            }

            LibraryTab.WATCHLIST -> {
                if (state.watchlistEntries.isNotEmpty()) {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                        modifier = Modifier.padding(bottom = 10.dp),
                    ) {
                        item(key = "status_all") {
                            LibraryFilterChip(
                                label = "All (${state.watchlistEntries.size})",
                                selected = state.statusFilter == null,
                                onClick = { onSelectStatusFilter(null) },
                            )
                        }
                        items(WatchlistStatus.entries, key = { it.name }) { status ->
                            val cnt = state.statusCounts[status] ?: 0
                            if (cnt > 0 || state.statusFilter == status) {
                                LibraryFilterChip(
                                    label = "${status.label} ($cnt)",
                                    selected = state.statusFilter == status,
                                    onClick = { onSelectStatusFilter(status) },
                                )
                            }
                        }
                    }
                }

                val entries = state.filteredWatchlist
                if (entries.isEmpty()) {
                    LibraryEmptyState(
                        title = when {
                            state.searchQuery.isNotBlank() -> "No titles matching \"${state.searchQuery}\""
                            state.statusFilter != null -> "No ${state.statusFilter.label.lowercase()} titles"
                            else -> "Your Library is empty"
                        },
                        subtitle = if (state.watchlistEntries.isEmpty()) {
                            "Bookmark anime from any detail page or schedule card to track them here."
                        } else {
                            "Clear filters or switch status to view all tracked series."
                        },
                    )
                } else if (state.isGridView) {
                    LazyVerticalGrid(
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
                                onLongClick = { managingEntryId = card.id },
                            )
                        }
                    }
                } else {
                    LazyColumn(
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
                                onQuickActionsClick = { managingEntryId = entry.primaryId },
                                onBumpEpisode = { onStepEpisodesWatched(entry, 1) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun WatchlistManageBottomSheet(
    entry: WatchlistEntity,
    onDismiss: () -> Unit,
    onSelectStatus: (WatchlistStatus) -> Unit,
    onStepEpisode: (Int) -> Unit,
    onOpenDetails: () -> Unit,
    onRemove: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val currentStatus = WatchlistStatus.fromWire(entry.status)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color(0xFF121216),
        contentColor = AnimaColors.TextPrimary,
        scrimColor = Color.Black.copy(alpha = 0.72f),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(
                    modifier = Modifier
                        .width(56.dp)
                        .aspectRatio(2f / 3f)
                        .clip(RoundedCornerShape(8.dp))
                        .background(AnimaColors.Surface),
                ) {
                    AnimaAsyncImage(
                        url = entry.posterUrl,
                        contentDescription = entry.title,
                        alignment = Alignment.TopCenter,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = entry.title,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = AnimaColors.TextPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = listOfNotNull(
                            currentStatus.label,
                            entry.format?.replace('_', ' '),
                            entry.totalEpisodes?.let { "$it eps" },
                        ).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = AnimaColors.TextSecondary,
                    )
                }
            }

            // Episodes Watched Counter
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.White.copy(alpha = 0.06f))
                    .border(0.5.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Episodes Watched",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = AnimaColors.TextPrimary,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    StepCircleButton(label = "−", onClick = { onStepEpisode(-1) })
                    Text(
                        text = if (entry.totalEpisodes != null && entry.totalEpisodes > 0) {
                            "${entry.episodesWatched} / ${entry.totalEpisodes}"
                        } else {
                            "${entry.episodesWatched}"
                        },
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontFeatureSettings = "tnum",
                        ),
                        color = AnimaColors.TextPrimary,
                    )
                    StepCircleButton(label = "+", onClick = { onStepEpisode(1) })
                }
            }

            // Status Selector
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Tracking Status",
                    style = MaterialTheme.typography.labelMedium,
                    color = AnimaColors.TextSecondary,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    WatchlistStatus.entries.forEach { st ->
                        val selected = st == currentStatus
                        val stColor = statusColorFor(st)
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (selected) stColor.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.07f))
                                .border(
                                    width = if (selected) 1.dp else 0.5.dp,
                                    color = if (selected) stColor else Color.White.copy(alpha = 0.14f),
                                    shape = CircleShape,
                                )
                                .clickable { onSelectStatus(st) }
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                        ) {
                            Text(
                                text = st.label,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                ),
                                color = if (selected) stColor else AnimaColors.TextSecondary,
                            )
                        }
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 46.dp)
                        .clip(CircleShape)
                        .background(AnimaColors.PrimaryAccent)
                        .clickable(onClick = onOpenDetails),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "Open Details",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = AnimaColors.OnPrimary,
                    )
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 46.dp)
                        .clip(CircleShape)
                        .background(AnimaColors.SemanticError.copy(alpha = 0.14f))
                        .border(0.6.dp, AnimaColors.SemanticError.copy(alpha = 0.35f), CircleShape)
                        .clickable(onClick = onRemove),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "Remove",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = AnimaColors.SemanticError,
                    )
                }
            }
        }
    }
}

@Composable
private fun StepCircleButton(
    label: String,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.12f))
            .border(0.5.dp, Color.White.copy(alpha = 0.24f), CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            color = AnimaColors.TextPrimary,
        )
    }
}

@Composable
private fun LibraryGlassIconButton(
    iconRes: Int,
    description: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(if (active) AnimaColors.PrimaryAccent.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.08f))
            .border(
                0.6.dp,
                if (active) AnimaColors.PrimaryAccent.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.20f),
                CircleShape,
            )
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = description,
            tint = if (active) AnimaColors.PrimaryAccent else AnimaColors.TextPrimary,
            modifier = Modifier.size(17.dp),
        )
    }
}

@Composable
private fun LibraryFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .defaultMinSize(minHeight = 32.dp)
            .clip(CircleShape)
            .background(if (selected) AnimaColors.PrimaryAccent else Color.White.copy(alpha = 0.08f))
            .border(
                0.6.dp,
                if (selected) AnimaColors.PrimaryAccent else Color.White.copy(alpha = 0.16f),
                CircleShape,
            )
            .clickable(role = Role.Tab, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            ),
            color = if (selected) AnimaColors.OnPrimary else AnimaColors.TextSecondary,
            maxLines = 1,
        )
    }
}
