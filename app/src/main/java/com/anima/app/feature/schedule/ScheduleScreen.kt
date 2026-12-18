package com.anima.app.feature.schedule

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anima.app.core.designsystem.theme.AnimaColors
import com.anima.app.core.model.AnimeCard
import org.koin.androidx.compose.koinViewModel

@Composable
fun ScheduleRoute(
    bottomContentPadding: PaddingValues,
    scrollToTopTick: Int = 0,
    onAnimeClick: (String) -> Unit,
    viewModel: ScheduleViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    ScheduleScreen(
        state = state,
        bottomContentPadding = bottomContentPadding,
        scrollToTopTick = scrollToTopTick,
        onSelectDay = viewModel::selectDay,
        onSelectCustomDate = viewModel::selectCustomDate,
        onJumpToToday = viewModel::jumpToToday,
        onSelectFilter = viewModel::selectFilter,
        onToggleSearch = viewModel::toggleSearchVisibility,
        onSearchQueryChange = viewModel::updateSearchQuery,
        onToggleGroupByTime = viewModel::toggleGroupByTime,
        onToggleTimeFormat = viewModel::toggleTimeFormat,
        onToggleBookmark = viewModel::toggleBookmark,
        onRefresh = viewModel::refresh,
        onAnimeClick = onAnimeClick,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScheduleScreen(
    state: ScheduleUiState,
    bottomContentPadding: PaddingValues,
    scrollToTopTick: Int = 0,
    onSelectDay: (Int) -> Unit,
    onSelectCustomDate: (Long) -> Unit,
    onJumpToToday: () -> Unit,
    onSelectFilter: (ScheduleFilter) -> Unit,
    onToggleSearch: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onToggleGroupByTime: () -> Unit,
    onToggleTimeFormat: () -> Unit,
    onToggleBookmark: (AnimeCard) -> Unit,
    onRefresh: () -> Unit,
    onAnimeClick: (String) -> Unit,
) {
    val listState = rememberLazyListState()
    val dayStripState = rememberLazyListState()
    var showDatePicker by remember { mutableStateOf(false) }

    LaunchedEffect(scrollToTopTick) {
        if (scrollToTopTick > 0) listState.animateScrollToItem(0)
    }
    LaunchedEffect(state.selectedDayIndex) {
        dayStripState.animateScrollToItem(state.selectedDayIndex.coerceAtLeast(0))
    }

    if (showDatePicker) {
        ScheduleDatePickerDialog(
            initialSelectedMillis = state.selectedDay?.startEpochSec?.times(1000L) ?: System.currentTimeMillis(),
            onDismiss = { showDatePicker = false },
            onSelectDate = onSelectCustomDate,
        )
    }

    val selectedDay = state.selectedDay
    val visibleEntries = state.selectedDayEntries
    val isShowingToday = selectedDay?.isToday == true && !state.isCustomDateWindow

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AnimaColors.Background)
            .windowInsetsPadding(WindowInsets.statusBars),
    ) {
        ScheduleHeaderBar(
            state = state,
            isShowingToday = isShowingToday,
            onJumpToToday = onJumpToToday,
            onToggleSearch = onToggleSearch,
            onOpenDatePicker = { showDatePicker = true },
        )
        ScheduleSearchBar(
            visible = state.isSearchVisible,
            query = state.searchQuery,
            onQueryChange = onSearchQueryChange,
        )
        ScheduleControlsStrip(
            state = state,
            dayStripState = dayStripState,
            onSelectDay = onSelectDay,
            onSelectFilter = onSelectFilter,
            onToggleGroupByTime = onToggleGroupByTime,
            onToggleTimeFormat = onToggleTimeFormat,
        )

        val listBottomPadding = bottomContentPadding.calculateBottomPadding() + 24.dp
        when {
            state.isLoading -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = listBottomPadding),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(6, key = { "sched_s_$it" }, contentType = { "schedule_shimmer" }) {
                        ScheduleRowShimmer()
                    }
                }
            }

            state.errorMessage != null && state.entries.isEmpty() -> {
                ScheduleStatusMessage(
                    message = state.errorMessage,
                    actionLabel = "Retry",
                    onAction = onRefresh,
                )
            }

            else -> {
                PullToRefreshBox(
                    isRefreshing = state.isRefreshing,
                    onRefresh = onRefresh,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    if (visibleEntries.isEmpty()) {
                        val emptyText = when {
                            state.filter == ScheduleFilter.MY_LIST ->
                                "No My List anime airing on ${selectedDay?.shortLabel ?: "this day"}"
                            state.searchQuery.isNotBlank() ->
                                "No matching releases for \"${state.searchQuery}\""
                            else ->
                                "No scheduled episodes on ${selectedDay?.fullLabel ?: "this date"}"
                        }
                        ScheduleStatusMessage(
                            message = emptyText,
                            actionLabel = if (state.filter != ScheduleFilter.ALL) "Show All Releases" else null,
                            onAction = { onSelectFilter(ScheduleFilter.ALL) },
                        )
                    } else {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 2.dp, bottom = listBottomPadding),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            state.spotlightEntry?.let { spotlight ->
                                item(key = "next_up_spotlight", contentType = "next_up") {
                                    ScheduleNextUpSpotlightCard(
                                        entry = spotlight,
                                        isBookmarked = spotlight.anime.id in state.watchlistIds,
                                        nowEpochSec = state.nowEpochSec,
                                        use24HourTime = state.use24HourTime,
                                        onClick = { onAnimeClick(spotlight.anime.id) },
                                        onToggleBookmark = { onToggleBookmark(spotlight.anime) },
                                    )
                                }
                            }

                            if (state.groupByTimeOfDay) {
                                state.groupedSelectedDayEntries.forEach { (slot, slotEntries) ->
                                    item(key = "hdr_${slot.name}", contentType = "slot_header") {
                                        Row(
                                            modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 2.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(
                                                text = slot.label,
                                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                                color = AnimaColors.TextPrimary,
                                            )
                                            Text(
                                                text = "${slot.rangeLabel} · ${slotEntries.size}",
                                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                                color = AnimaColors.TextMuted,
                                            )
                                        }
                                    }
                                    items(
                                        items = slotEntries,
                                        key = { it.scheduleId },
                                        contentType = { "schedule_row" },
                                    ) { entry ->
                                        ScheduleEntryRow(
                                            entry = entry,
                                            isBookmarked = entry.anime.id in state.watchlistIds,
                                            nowEpochSec = state.nowEpochSec,
                                            use24HourTime = state.use24HourTime,
                                            onClick = { onAnimeClick(entry.anime.id) },
                                            onToggleBookmark = { onToggleBookmark(entry.anime) },
                                        )
                                    }
                                }
                            } else {
                                items(
                                    items = visibleEntries,
                                    key = { it.scheduleId },
                                    contentType = { "schedule_row" },
                                ) { entry ->
                                    ScheduleEntryRow(
                                        entry = entry,
                                        isBookmarked = entry.anime.id in state.watchlistIds,
                                        nowEpochSec = state.nowEpochSec,
                                        use24HourTime = state.use24HourTime,
                                        onClick = { onAnimeClick(entry.anime.id) },
                                        onToggleBookmark = { onToggleBookmark(entry.anime) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
