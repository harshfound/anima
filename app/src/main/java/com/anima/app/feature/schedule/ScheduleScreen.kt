package com.anima.app.feature.schedule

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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anima.app.R
import com.anima.app.core.designsystem.components.MonochromePill
import com.anima.app.core.designsystem.components.PillTone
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
        if (scrollToTopTick > 0) {
            listState.animateScrollToItem(0)
        }
    }

    LaunchedEffect(state.selectedDayIndex) {
        dayStripState.animateScrollToItem(state.selectedDayIndex.coerceAtLeast(0))
    }

    if (showDatePicker) {
        val initialSelected = state.selectedDay?.startEpochSec?.times(1000L) ?: System.currentTimeMillis()
        val pickerState = rememberDatePickerState(initialSelectedDateMillis = initialSelected)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        pickerState.selectedDateMillis?.let(onSelectCustomDate)
                        showDatePicker = false
                    },
                ) {
                    Text("Go to Date", color = AnimaColors.PrimaryAccent, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text("Cancel", color = AnimaColors.TextSecondary)
                }
            },
            colors = DatePickerDefaults.colors(containerColor = Color(0xFF141418)),
        ) {
            DatePicker(
                state = pickerState,
                colors = DatePickerDefaults.colors(
                    containerColor = Color(0xFF141418),
                    titleContentColor = AnimaColors.TextPrimary,
                    headlineContentColor = AnimaColors.TextPrimary,
                    weekdayContentColor = AnimaColors.TextMuted,
                    dayContentColor = AnimaColors.TextPrimary,
                    selectedDayContainerColor = AnimaColors.PrimaryAccent,
                    selectedDayContentColor = AnimaColors.OnPrimary,
                    todayDateBorderColor = AnimaColors.PrimaryAccent,
                    todayContentColor = AnimaColors.PrimaryAccent,
                ),
            )
        }
    }

    val dayCounts = remember(state.entries, state.days) { state.dayEpisodeCounts }
    val dayWatchlistSet = remember(state.entries, state.watchlistIds, state.days) { state.dayHasWatchlist }
    val selectedDay = state.selectedDay
    val visibleEntries = state.selectedDayEntries
    val isShowingToday = selectedDay?.isToday == true && !state.isCustomDateWindow

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AnimaColors.Background)
            .windowInsetsPadding(WindowInsets.statusBars),
    ) {
        // Header with quick Search, Calendar Picker & Today Reset
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Airing Schedule",
                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                    color = AnimaColors.TextPrimary,
                )
                val countSuffix = if (!state.isLoading && state.searchQuery.isBlank()) {
                    " · ${visibleEntries.size} release${if (visibleEntries.size == 1) "" else "s"}"
                } else {
                    ""
                }
                Text(
                    text = if (state.searchQuery.isNotBlank()) {
                        "Filtering 14-day schedule (${visibleEntries.size})"
                    } else {
                        "${selectedDay?.fullLabel.orEmpty()}$countSuffix"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = AnimaColors.TextSecondary,
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (!isShowingToday) {
                    Box(
                        modifier = Modifier
                            .defaultMinSize(minHeight = 36.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.12f))
                            .border(0.6.dp, Color.White.copy(alpha = 0.25f), CircleShape)
                            .clickable(onClick = onJumpToToday)
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "Today",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = AnimaColors.TextPrimary,
                        )
                    }
                }
                ScheduleGlassIconButton(
                    iconRes = if (state.isSearchVisible) R.drawable.ic_close else R.drawable.ic_search,
                    description = "Search Schedule",
                    active = state.isSearchVisible,
                    onClick = onToggleSearch,
                )
                ScheduleGlassIconButton(
                    iconRes = R.drawable.ic_calendar,
                    description = "Pick Date",
                    active = state.isCustomDateWindow,
                    onClick = { showDatePicker = true },
                )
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
                        text = "Search airing anime or genre across 14 days...",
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

        // 14-Day Interactive Calendar Strip
        LazyRow(
            state = dayStripState,
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(bottom = 10.dp),
        ) {
            items(state.days, key = { it.dayIndex }) { day ->
                ScheduleDateChip(
                    day = day,
                    selected = state.selectedDayIndex == day.dayIndex,
                    episodeCount = dayCounts[day.dayIndex] ?: 0,
                    hasWatchlistShow = day.dayIndex in dayWatchlistSet,
                    onClick = { onSelectDay(day.dayIndex) },
                )
            }
        }

        // Smart Filter & View Options Ribbon
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            modifier = Modifier.padding(bottom = 10.dp),
        ) {
            items(ScheduleFilter.entries, key = { it.name }) { filter ->
                val selected = state.filter == filter
                val label = when (filter) {
                    ScheduleFilter.MY_LIST -> {
                        val wlCount = state.rawSelectedDayEntries.count { it.anime.id in state.watchlistIds }
                        if (wlCount > 0) "My List ($wlCount)" else "My List"
                    }
                    else -> filter.label
                }
                ScheduleFilterChip(
                    label = label,
                    selected = selected,
                    onClick = { onSelectFilter(filter) },
                )
            }
            item(key = "group_toggle") {
                ScheduleFilterChip(
                    label = if (state.groupByTimeOfDay) "By Time" else "Timeline",
                    selected = state.groupByTimeOfDay,
                    onClick = onToggleGroupByTime,
                )
            }
            item(key = "clock_toggle") {
                ScheduleFilterChip(
                    label = if (state.use24HourTime) "24h" else "12h",
                    selected = false,
                    onClick = onToggleTimeFormat,
                )
            }
        }

        val listBottomPadding = bottomContentPadding.calculateBottomPadding() + 24.dp
        when {
            state.isLoading -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = listBottomPadding),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(6, key = { "sched_s_$it" }) {
                        ScheduleRowShimmer()
                    }
                }
            }

            state.errorMessage != null && state.entries.isEmpty() -> {
                ScheduleStatusMessage(
                    message = state.errorMessage,
                    onRetry = onRefresh,
                )
            }

            else -> {
                PullToRefreshBox(
                    isRefreshing = state.isRefreshing,
                    onRefresh = onRefresh,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    if (visibleEntries.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = if (state.filter == ScheduleFilter.MY_LIST) {
                                        "No My List anime airing on ${selectedDay?.shortLabel ?: "this day"}"
                                    } else if (state.searchQuery.isNotBlank()) {
                                        "No matching releases for \"${state.searchQuery}\""
                                    } else {
                                        "No scheduled episodes on ${selectedDay?.fullLabel ?: "this date"}"
                                    },
                                    style = MaterialTheme.typography.titleSmall,
                                    color = AnimaColors.TextSecondary,
                                )
                                if (state.filter != ScheduleFilter.ALL) {
                                    MonochromePill(
                                        text = "Show All Releases",
                                        tone = PillTone.Selected,
                                        onClick = { onSelectFilter(ScheduleFilter.ALL) },
                                    )
                                }
                            }
                        }
                    } else {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(
                                start = 16.dp,
                                end = 16.dp,
                                top = 2.dp,
                                bottom = listBottomPadding,
                            ),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            if (isShowingToday && state.filter == ScheduleFilter.ALL && state.searchQuery.isBlank()) {
                                val spotlight = state.nextUpcomingWatchlistEntry ?: state.nextUpcomingEntry
                                if (spotlight != null && spotlight.airingAtUnix in (selectedDay.startEpochSec..selectedDay.endEpochSec)) {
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
                            }

                            if (state.groupByTimeOfDay) {
                                val grouped = state.groupedSelectedDayEntries
                                grouped.forEach { (slot, slotEntries) ->
                                    item(key = "hdr_${slot.name}", contentType = "slot_header") {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(top = 6.dp, bottom = 2.dp),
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

@Composable
private fun ScheduleGlassIconButton(
    iconRes: Int,
    description: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(if (active) AnimaColors.PrimaryAccent.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.08f))
            .border(
                0.65.dp,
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
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun ScheduleDateChip(
    day: ScheduleDayTab,
    selected: Boolean,
    episodeCount: Int,
    hasWatchlistShow: Boolean,
    onClick: () -> Unit,
) {
    val bgBrush = if (selected) {
        Brush.verticalGradient(listOf(AnimaColors.PrimaryAccent, AnimaColors.PrimaryAccent.copy(alpha = 0.90f)))
    } else {
        Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.10f), Color.White.copy(alpha = 0.05f)))
    }
    Column(
        modifier = Modifier
            .width(62.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(bgBrush)
            .border(
                width = if (selected) 1.dp else 0.6.dp,
                color = if (selected) AnimaColors.PrimaryAccent else Color.White.copy(alpha = 0.16f),
                shape = RoundedCornerShape(14.dp),
            )
            .clickable(role = Role.Tab, onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = day.shortLabel.uppercase(),
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
            color = if (selected) AnimaColors.OnPrimary else if (day.isToday) AnimaColors.SemanticAiring else AnimaColors.TextMuted,
            maxLines = 1,
        )
        Text(
            text = day.dayOfMonth.ifBlank { day.shortLabel },
            style = MaterialTheme.typography.titleMedium.copy(
                fontWeight = FontWeight.Bold,
                fontFeatureSettings = "tnum",
            ),
            color = if (selected) AnimaColors.OnPrimary else AnimaColors.TextPrimary,
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (hasWatchlistShow) {
                Box(
                    modifier = Modifier
                        .size(5.dp)
                        .clip(CircleShape)
                        .background(if (selected) AnimaColors.OnPrimary else AnimaColors.SemanticAiring),
                )
            }
            Text(
                text = if (episodeCount > 0) "$episodeCount ep" else "—",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp, fontFeatureSettings = "tnum"),
                color = if (selected) AnimaColors.OnPrimary.copy(alpha = 0.78f) else AnimaColors.TextMuted,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun ScheduleFilterChip(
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

@Composable
private fun ScheduleStatusMessage(
    message: String,
    onRetry: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = message,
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
