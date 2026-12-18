package com.anima.app.feature.schedule

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.anima.app.core.common.DateFormatters
import com.anima.app.core.common.suspendRunCatching
import com.anima.app.core.data.CatalogSearchService
import com.anima.app.core.data.WatchProgressRepository
import com.anima.app.core.model.AnimeCard
import com.anima.app.core.model.ScheduleEntry
import com.anima.app.core.model.WatchlistStatus
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

@Immutable
data class ScheduleUiState(
    val days: List<ScheduleDayTab> = ScheduleCalendar.buildScheduleDays(),
    val selectedDayIndex: Int = 1,
    val isCustomDateWindow: Boolean = false,
    val entries: List<ScheduleEntry> = emptyList(),
    val watchlistIds: Set<String> = emptySet(),
    val filter: ScheduleFilter = ScheduleFilter.ALL,
    val searchQuery: String = "",
    val isSearchVisible: Boolean = false,
    val groupByTimeOfDay: Boolean = true,
    val use24HourTime: Boolean = false,
    val nowEpochSec: Long = System.currentTimeMillis() / 1000L,
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val errorMessage: String? = null,
    val dayEpisodeCounts: Map<Int, Int> = emptyMap(),
    val dayHasWatchlist: Set<Int> = emptySet(),
    val selectedDayWatchlistCount: Int = 0,
    val selectedDayEntries: List<ScheduleEntry> = emptyList(),
    val groupedSelectedDayEntries: Map<ScheduleTimeSlot, List<ScheduleEntry>> = emptyMap(),
    val spotlightEntry: ScheduleEntry? = null,
) {
    val selectedDay: ScheduleDayTab?
        get() = days.getOrNull(selectedDayIndex)

    fun withDerived(): ScheduleUiState {
        val counts = HashMap<Int, Int>(days.size)
        val hasWatchlist = HashSet<Int>(days.size)
        days.forEach { day ->
            var dayCount = 0
            var wlHit = false
            for (entry in entries) {
                if (entry.airingAtUnix in day.startEpochSec..day.endEpochSec) {
                    dayCount++
                    if (!wlHit && entry.anime.id in watchlistIds) wlHit = true
                }
            }
            counts[day.dayIndex] = dayCount
            if (wlHit) hasWatchlist.add(day.dayIndex)
        }

        val day = selectedDay
        val rawSelected = if (day == null) {
            emptyList()
        } else {
            entries.filter { it.airingAtUnix in day.startEpochSec..day.endEpochSec }
        }
        val selectedWlCount = rawSelected.count { it.anime.id in watchlistIds }

        val query = searchQuery.trim()
        val base = if (query.isNotBlank()) {
            entries.filter { entry ->
                entry.anime.displayTitle.contains(query, ignoreCase = true) ||
                    entry.anime.genres.any { it.contains(query, ignoreCase = true) }
            }
        } else {
            rawSelected
        }
        val visible = when (filter) {
            ScheduleFilter.ALL -> base
            ScheduleFilter.MY_LIST -> base.filter { it.anime.id in watchlistIds }
            ScheduleFilter.UPCOMING -> base.filter { it.airingAtUnix > nowEpochSec }
            ScheduleFilter.AIRED -> base.filter { it.airingAtUnix <= nowEpochSec }
            ScheduleFilter.DUB_READY -> base.filter { it.anime.hasDub }
        }

        val grouped = if (groupByTimeOfDay && visible.isNotEmpty()) {
            val buckets = linkedMapOf<ScheduleTimeSlot, MutableList<ScheduleEntry>>()
            ScheduleTimeSlot.entries.forEach { buckets[it] = mutableListOf() }
            visible.forEach { entry ->
                buckets[ScheduleCalendar.timeSlotFor(entry.airingAtUnix)]?.add(entry)
            }
            buckets.filterValues { it.isNotEmpty() }
        } else {
            emptyMap()
        }

        val nextWatchlist = entries
            .filter { it.airingAtUnix > nowEpochSec && it.anime.id in watchlistIds }
            .minByOrNull { it.airingAtUnix }
        val nextAny = entries
            .filter { it.airingAtUnix > nowEpochSec }
            .minByOrNull { it.airingAtUnix }
        val isShowingToday = day?.isToday == true && !isCustomDateWindow
        val nextUp = (nextWatchlist ?: nextAny)?.takeIf {
            isShowingToday && day != null && filter == ScheduleFilter.ALL && query.isEmpty() &&
                it.airingAtUnix in day.startEpochSec..day.endEpochSec
        }

        return copy(
            dayEpisodeCounts = counts,
            dayHasWatchlist = hasWatchlist,
            selectedDayWatchlistCount = selectedWlCount,
            selectedDayEntries = visible,
            groupedSelectedDayEntries = grouped,
            spotlightEntry = nextUp,
        )
    }
}

class ScheduleViewModel(
    private val catalogSearchService: CatalogSearchService,
    private val watchProgressRepository: WatchProgressRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(ScheduleUiState().withDerived())
    val state: StateFlow<ScheduleUiState> = _state.asStateFlow()

    private var scheduleJob: Job? = null
    private var currentAnchorStartMs: Long = DateFormatters.todayStartEpochMs() - 86_400_000L
    private val pendingBookmarkIds = mutableSetOf<String>()

    init {
        observeWatchlist()
        loadSchedule(anchorStartMs = currentAnchorStartMs, selectIndex = 1, isCustomWindow = false, forceRefresh = false)
        startCountdownTicker()
    }

    fun selectDay(dayIndex: Int) {
        updateState { it.copy(selectedDayIndex = dayIndex.coerceIn(0, (it.days.size - 1).coerceAtLeast(0))) }
    }

    fun selectCustomDate(utcDateMillis: Long) {
        val localMidnightMs = DateFormatters.utcPickerMillisToLocalDayStart(utcDateMillis)
        val todayMs = DateFormatters.todayStartEpochMs()
        val existingIdx = _state.value.days.indexOfFirst { tab ->
            val targetSec = localMidnightMs / 1000L
            targetSec in tab.startEpochSec..tab.endEpochSec
        }
        if (existingIdx >= 0) {
            updateState { it.copy(selectedDayIndex = existingIdx) }
            return
        }
        val anchorMs = localMidnightMs - 2 * 86_400_000L
        currentAnchorStartMs = anchorMs
        loadSchedule(
            anchorStartMs = anchorMs,
            selectIndex = 2,
            isCustomWindow = localMidnightMs != todayMs,
            forceRefresh = false,
        )
    }

    fun jumpToToday() {
        val defaultAnchor = DateFormatters.todayStartEpochMs() - 86_400_000L
        val cur = _state.value
        if (!cur.isCustomDateWindow && currentAnchorStartMs == defaultAnchor) {
            val todayIdx = cur.days.indexOfFirst { it.isToday }.takeIf { it >= 0 } ?: 1
            updateState { it.copy(selectedDayIndex = todayIdx, searchQuery = "", isSearchVisible = false) }
            return
        }
        currentAnchorStartMs = defaultAnchor
        loadSchedule(anchorStartMs = defaultAnchor, selectIndex = 1, isCustomWindow = false, forceRefresh = false)
    }

    fun selectFilter(filter: ScheduleFilter) {
        updateState { it.copy(filter = filter) }
    }

    fun toggleSearchVisibility() {
        updateState { cur ->
            val next = !cur.isSearchVisible
            cur.copy(isSearchVisible = next, searchQuery = if (!next) "" else cur.searchQuery)
        }
    }

    fun updateSearchQuery(query: String) {
        updateState { it.copy(searchQuery = query) }
    }

    fun toggleGroupByTime() {
        updateState { it.copy(groupByTimeOfDay = !it.groupByTimeOfDay) }
    }

    fun toggleTimeFormat() {
        updateState { it.copy(use24HourTime = !it.use24HourTime) }
    }

    fun toggleBookmark(anime: AnimeCard) {
        if (!pendingBookmarkIds.add(anime.id)) return
        viewModelScope.launch {
            try {
                suspendRunCatching {
                    if (anime.id in _state.value.watchlistIds) {
                        watchProgressRepository.removeFromWatchlist(anime.id)
                    } else {
                        watchProgressRepository.upsertWatchlist(anime, WatchlistStatus.WATCHING)
                    }
                }
            } finally {
                pendingBookmarkIds.remove(anime.id)
            }
        }
    }

    fun refresh() {
        val cur = _state.value
        loadSchedule(
            anchorStartMs = currentAnchorStartMs,
            selectIndex = cur.selectedDayIndex,
            isCustomWindow = cur.isCustomDateWindow,
            forceRefresh = true,
        )
    }

    private fun observeWatchlist() {
        viewModelScope.launch {
            watchProgressRepository.observeWatchlist().collectLatest { items ->
                val ids = items.mapTo(HashSet(items.size)) { it.primaryId }
                updateState { it.copy(watchlistIds = ids) }
            }
        }
    }

    private fun loadSchedule(
        anchorStartMs: Long,
        selectIndex: Int,
        isCustomWindow: Boolean,
        forceRefresh: Boolean,
    ) {
        val days = ScheduleCalendar.buildScheduleDays(anchorStartMs = anchorStartMs, dayCount = 14)
        val horizonStart = days.first().startEpochSec
        val horizonEnd = days.last().endEpochSec

        scheduleJob?.cancel()
        scheduleJob = viewModelScope.launch {
            updateState {
                it.copy(
                    days = days,
                    selectedDayIndex = selectIndex.coerceIn(0, (days.size - 1).coerceAtLeast(0)),
                    isCustomDateWindow = isCustomWindow,
                    isLoading = it.entries.isEmpty() || isCustomWindow,
                    isRefreshing = forceRefresh,
                    errorMessage = null,
                )
            }
            catalogSearchService.observeAiringSchedule(
                startUnix = horizonStart,
                endUnix = horizonEnd,
                limit = 50,
                forceRefresh = forceRefresh,
            ).collectLatest { swr ->
                updateState { current ->
                    val updatedEntries = swr.data?.entries ?: current.entries
                    current.copy(
                        entries = updatedEntries,
                        isLoading = updatedEntries.isEmpty() && swr.isRefreshing,
                        isRefreshing = swr.isRefreshing && updatedEntries.isNotEmpty(),
                        nowEpochSec = System.currentTimeMillis() / 1000L,
                        errorMessage = if (updatedEntries.isEmpty()) swr.error?.message else null,
                    )
                }
            }
        }
    }

    private fun startCountdownTicker() {
        viewModelScope.launch {
            while (isActive) {
                delay(30_000L)
                updateState { it.copy(nowEpochSec = System.currentTimeMillis() / 1000L) }
            }
        }
    }

    private inline fun updateState(transform: (ScheduleUiState) -> ScheduleUiState) {
        _state.update { current -> transform(current).withDerived() }
    }
}
