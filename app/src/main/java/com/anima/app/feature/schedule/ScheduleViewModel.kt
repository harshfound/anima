package com.anima.app.feature.schedule

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.anima.app.core.data.CatalogRepository
import com.anima.app.core.data.WatchlistStatus
import com.anima.app.core.model.AnimeCard
import com.anima.app.core.model.ScheduleEntry
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class ScheduleFilter(val label: String) {
    ALL("All"),
    MY_LIST("My List"),
    UPCOMING("Upcoming"),
    AIRED("Aired"),
    DUB_READY("Dub"),
}

@Immutable
data class ScheduleUiState(
    val days: List<ScheduleDayTab> = ScheduleTimeFormatter.buildScheduleDays(),
    val selectedDayIndex: Int = 1, // Today in Yesterday..+12 horizon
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
) {
    val selectedDay: ScheduleDayTab?
        get() = days.getOrNull(selectedDayIndex)

    val dayEpisodeCounts: Map<Int, Int>
        get() = days.associate { day ->
            day.dayIndex to entries.count { it.airingAtUnix in day.startEpochSec..day.endEpochSec }
        }

    val dayHasWatchlist: Set<Int>
        get() = days.filter { day ->
            entries.any { it.airingAtUnix in day.startEpochSec..day.endEpochSec && it.anime.id in watchlistIds }
        }.map { it.dayIndex }.toSet()

    val rawSelectedDayEntries: List<ScheduleEntry>
        get() {
            val day = selectedDay ?: return emptyList()
            return entries.filter { it.airingAtUnix in day.startEpochSec..day.endEpochSec }
        }

    val selectedDayEntries: List<ScheduleEntry>
        get() {
            val query = searchQuery.trim()
            val base = if (query.isNotBlank()) {
                entries.filter { entry ->
                    entry.anime.displayTitle.contains(query, ignoreCase = true) ||
                        entry.anime.genres.any { it.contains(query, ignoreCase = true) }
                }
            } else {
                rawSelectedDayEntries
            }
            return when (filter) {
                ScheduleFilter.ALL -> base
                ScheduleFilter.MY_LIST -> base.filter { it.anime.id in watchlistIds }
                ScheduleFilter.UPCOMING -> base.filter { it.airingAtUnix > nowEpochSec }
                ScheduleFilter.AIRED -> base.filter { it.airingAtUnix <= nowEpochSec }
                ScheduleFilter.DUB_READY -> base.filter { it.anime.hasDub }
            }
        }

    val groupedSelectedDayEntries: Map<ScheduleTimeSlot, List<ScheduleEntry>>
        get() {
            val grouped = linkedMapOf<ScheduleTimeSlot, MutableList<ScheduleEntry>>()
            ScheduleTimeSlot.entries.forEach { grouped[it] = mutableListOf() }
            selectedDayEntries.forEach { entry ->
                grouped[ScheduleTimeFormatter.timeSlotFor(entry.airingAtUnix)]?.add(entry)
            }
            return grouped.filterValues { it.isNotEmpty() }
        }

    val nextUpcomingEntry: ScheduleEntry?
        get() = entries
            .filter { it.airingAtUnix > nowEpochSec }
            .minByOrNull { it.airingAtUnix }

    val nextUpcomingWatchlistEntry: ScheduleEntry?
        get() = entries
            .filter { it.airingAtUnix > nowEpochSec && it.anime.id in watchlistIds }
            .minByOrNull { it.airingAtUnix }
}

class ScheduleViewModel(
    private val catalogRepository: CatalogRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(ScheduleUiState())
    val state: StateFlow<ScheduleUiState> = _state.asStateFlow()

    private var scheduleJob: Job? = null
    private var currentAnchorStartMs: Long = ScheduleTimeFormatter.todayStartEpochMs() - 86_400_000L

    init {
        observeWatchlist()
        loadSchedule(anchorStartMs = currentAnchorStartMs, selectIndex = 1, isCustomWindow = false, forceRefresh = false)
        startCountdownTicker()
    }

    fun selectDay(dayIndex: Int) {
        _state.update { it.copy(selectedDayIndex = dayIndex.coerceIn(0, (it.days.size - 1).coerceAtLeast(0))) }
    }

    fun selectCustomDate(utcDateMillis: Long) {
        val localMidnightMs = ScheduleTimeFormatter.utcPickerMillisToLocalDayStart(utcDateMillis)
        val todayMs = ScheduleTimeFormatter.todayStartEpochMs()
        // If picked day falls inside existing 14-day window, switch directly without network refetch
        val existingIdx = _state.value.days.indexOfFirst { tab ->
            val targetSec = localMidnightMs / 1000L
            targetSec in tab.startEpochSec..tab.endEpochSec
        }
        if (existingIdx >= 0) {
            _state.update { it.copy(selectedDayIndex = existingIdx) }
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
        val defaultAnchor = ScheduleTimeFormatter.todayStartEpochMs() - 86_400_000L
        if (!state.value.isCustomDateWindow && currentAnchorStartMs == defaultAnchor) {
            val todayIdx = state.value.days.indexOfFirst { it.isToday }.takeIf { it >= 0 } ?: 1
            _state.update { it.copy(selectedDayIndex = todayIdx, searchQuery = "", isSearchVisible = false) }
            return
        }
        currentAnchorStartMs = defaultAnchor
        loadSchedule(anchorStartMs = defaultAnchor, selectIndex = 1, isCustomWindow = false, forceRefresh = false)
    }

    fun selectFilter(filter: ScheduleFilter) {
        _state.update { it.copy(filter = filter) }
    }

    fun toggleSearchVisibility() {
        _state.update { cur ->
            val next = !cur.isSearchVisible
            cur.copy(isSearchVisible = next, searchQuery = if (!next) "" else cur.searchQuery)
        }
    }

    fun updateSearchQuery(query: String) {
        _state.update { it.copy(searchQuery = query) }
    }

    fun toggleGroupByTime() {
        _state.update { it.copy(groupByTimeOfDay = !it.groupByTimeOfDay) }
    }

    fun toggleTimeFormat() {
        _state.update { it.copy(use24HourTime = !it.use24HourTime) }
    }

    fun toggleBookmark(anime: AnimeCard) {
        viewModelScope.launch {
            if (anime.id in _state.value.watchlistIds) {
                catalogRepository.removeFromWatchlist(anime.id)
            } else {
                catalogRepository.upsertWatchlist(anime, WatchlistStatus.WATCHING)
            }
        }
    }

    fun refresh() {
        loadSchedule(
            anchorStartMs = currentAnchorStartMs,
            selectIndex = _state.value.selectedDayIndex,
            isCustomWindow = _state.value.isCustomDateWindow,
            forceRefresh = true,
        )
    }

    private fun observeWatchlist() {
        viewModelScope.launch {
            catalogRepository.observeWatchlist().collectLatest { items ->
                val ids = items.mapTo(HashSet(items.size)) { it.primaryId }
                _state.update { it.copy(watchlistIds = ids) }
            }
        }
    }

    private fun loadSchedule(
        anchorStartMs: Long,
        selectIndex: Int,
        isCustomWindow: Boolean,
        forceRefresh: Boolean,
    ) {
        val days = ScheduleTimeFormatter.buildScheduleDays(anchorStartMs = anchorStartMs, dayCount = 14)
        val horizonStart = days.first().startEpochSec
        val horizonEnd = days.last().endEpochSec

        scheduleJob?.cancel()
        scheduleJob = viewModelScope.launch {
            _state.update {
                it.copy(
                    days = days,
                    selectedDayIndex = selectIndex.coerceIn(0, (days.size - 1).coerceAtLeast(0)),
                    isCustomDateWindow = isCustomWindow,
                    isLoading = it.entries.isEmpty() || isCustomWindow,
                    isRefreshing = forceRefresh,
                    errorMessage = null,
                )
            }
            catalogRepository.observeAiringSchedule(
                startUnix = horizonStart,
                endUnix = horizonEnd,
                limit = 50,
                forceRefresh = forceRefresh,
            ).collectLatest { swr ->
                _state.update { current ->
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
                _state.update { it.copy(nowEpochSec = System.currentTimeMillis() / 1000L) }
            }
        }
    }
}
