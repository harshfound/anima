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
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anima.app.core.designsystem.components.AnimaFilterChip
import com.anima.app.core.designsystem.components.AnimaGlassIconButton
import com.anima.app.core.designsystem.components.AnimaIcons
import com.anima.app.core.designsystem.theme.AnimaColors
import java.util.Locale

@Composable
internal fun ScheduleHeaderBar(
    state: ScheduleUiState,
    isShowingToday: Boolean,
    onJumpToToday: () -> Unit,
    onToggleSearch: () -> Unit,
    onOpenDatePicker: () -> Unit,
) {
    val selectedDay = state.selectedDay
    val visibleCount = state.selectedDayEntries.size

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
                " · $visibleCount release${if (visibleCount == 1) "" else "s"}"
            } else {
                ""
            }
            Text(
                text = if (state.searchQuery.isNotBlank()) {
                    "Filtering 14-day schedule ($visibleCount)"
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
                        .defaultMinSize(minHeight = 44.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.12f))
                        .border(0.6.dp, Color.White.copy(alpha = 0.25f), CircleShape)
                        .clickable(onClick = onJumpToToday)
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "Today",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = AnimaColors.TextPrimary,
                    )
                }
            }
            AnimaGlassIconButton(
                iconRes = if (state.isSearchVisible) AnimaIcons.Close else AnimaIcons.Search,
                contentDescription = "Search Schedule",
                active = state.isSearchVisible,
                onClick = onToggleSearch,
            )
            AnimaGlassIconButton(
                iconRes = AnimaIcons.Calendar,
                contentDescription = "Pick Date",
                active = state.isCustomDateWindow,
                onClick = onOpenDatePicker,
            )
        }
    }
}

@Composable
internal fun ScheduleSearchBar(
    visible: Boolean,
    query: String,
    onQueryChange: (String) -> Unit,
) {
    AnimatedVisibility(
        visible = visible,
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
                .padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            if (query.isEmpty()) {
                Text(
                    text = "Search airing anime or genre across 14 days...",
                    style = MaterialTheme.typography.bodySmall,
                    color = AnimaColors.TextMuted,
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = AnimaColors.TextPrimary),
                cursorBrush = SolidColor(AnimaColors.PrimaryAccent),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
internal fun ScheduleControlsStrip(
    state: ScheduleUiState,
    dayStripState: LazyListState,
    onSelectDay: (Int) -> Unit,
    onSelectFilter: (ScheduleFilter) -> Unit,
    onToggleGroupByTime: () -> Unit,
    onToggleTimeFormat: () -> Unit,
) {
    LazyRow(
        state = dayStripState,
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.padding(bottom = 10.dp),
    ) {
        items(items = state.days, key = { it.dayIndex }, contentType = { "schedule_day_chip" }) { day ->
            ScheduleDateChip(
                day = day,
                selected = state.selectedDayIndex == day.dayIndex,
                episodeCount = state.dayEpisodeCounts[day.dayIndex] ?: 0,
                hasWatchlistShow = day.dayIndex in state.dayHasWatchlist,
                onClick = { onSelectDay(day.dayIndex) },
            )
        }
    }

    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        modifier = Modifier.padding(bottom = 10.dp),
    ) {
        items(items = ScheduleFilter.entries, key = { it.name }, contentType = { "schedule_filter_chip" }) { filter ->
            val label = when (filter) {
                ScheduleFilter.MY_LIST -> {
                    val wlCount = state.selectedDayWatchlistCount
                    if (wlCount > 0) "My List ($wlCount)" else "My List"
                }
                else -> filter.label
            }
            AnimaFilterChip(
                label = label,
                selected = state.filter == filter,
                onClick = { onSelectFilter(filter) },
            )
        }
        item(key = "group_toggle", contentType = "schedule_toggle_chip") {
            AnimaFilterChip(
                label = if (state.groupByTimeOfDay) "By Time" else "Timeline",
                selected = state.groupByTimeOfDay,
                onClick = onToggleGroupByTime,
            )
        }
        item(key = "clock_toggle", contentType = "schedule_toggle_chip") {
            AnimaFilterChip(
                label = if (state.use24HourTime) "24h" else "12h",
                selected = false,
                onClick = onToggleTimeFormat,
            )
        }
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
            text = day.shortLabel.uppercase(Locale.US),
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
            color = if (selected) AnimaColors.OnPrimary else if (day.isToday) AnimaColors.SemanticAiring else AnimaColors.TextMuted,
            maxLines = 1,
        )
        Text(
            text = day.dayOfMonth.ifBlank { day.shortLabel },
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
            color = if (selected) AnimaColors.OnPrimary else AnimaColors.TextPrimary,
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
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
