package com.anima.app.feature.explore

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.anima.app.core.common.suspendRunCatching
import com.anima.app.core.data.CatalogSearchService
import com.anima.app.core.model.AnimeCard
import com.anima.app.core.model.AnimeFormat
import com.anima.app.core.model.AnimeSeason
import com.anima.app.core.model.CatalogSearchFilter
import com.anima.app.core.model.CatalogSort
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

@Immutable
data class ExploreFilterState(
    val query: String = "",
    val genre: String? = null,
    val year: Int? = null,
    val season: AnimeSeason? = null,
    val format: AnimeFormat? = null,
    val sort: CatalogSort = CatalogSort.POPULARITY,
) {
    val activeFilterCount: Int
        get() = listOfNotNull(genre, year, season, format).size +
            if (sort != CatalogSort.POPULARITY) 1 else 0
}

@Immutable
data class ExploreUiState(
    val filter: ExploreFilterState = ExploreFilterState(),
    val results: List<AnimeCard> = emptyList(),
    val recentSearches: List<String> = emptyList(),
    val isLoading: Boolean = true,
    val isFilterSheetOpen: Boolean = false,
    val errorMessage: String? = null,
)

@OptIn(FlowPreview::class)
class ExploreViewModel(
    private val catalogSearchService: CatalogSearchService,
) : ViewModel() {

    private val filterFlow = MutableStateFlow(ExploreFilterState())
    private val retryTrigger = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private val recentSearchMutex = Mutex()
    private val _state = MutableStateFlow(ExploreUiState())
    val state: StateFlow<ExploreUiState> = _state.asStateFlow()

    init {
        loadRecentSearches()
        viewModelScope.launch {
            val debouncedFilters = filterFlow
                .debounce { filter -> if (filter.query.isBlank()) 80L else 300L }
                .distinctUntilChanged()
            val retryFilters = retryTrigger.map { filterFlow.value }
            merge(debouncedFilters, retryFilters)
                .collectLatest { filter ->
                    executeSearch(filter)
                }
        }
    }

    fun onQueryChange(query: String) {
        updateFilter { it.copy(query = query) }
    }

    fun submitSearchQuery(query: String = filterFlow.value.query) {
        val trimmed = query.trim()
        if (trimmed.length >= 2) {
            saveRecentSearch(trimmed)
        }
    }

    fun applyRecentSearch(query: String) {
        updateFilter { it.copy(query = query) }
        saveRecentSearch(query)
    }

    fun removeRecentSearch(query: String) {
        viewModelScope.launch {
            recentSearchMutex.withLock {
                val updated = _state.value.recentSearches.filterNot { it.equals(query, ignoreCase = true) }
                persistRecentSearchesLocked(updated)
            }
        }
    }

    fun clearRecentSearches() {
        viewModelScope.launch {
            recentSearchMutex.withLock {
                persistRecentSearchesLocked(emptyList())
            }
        }
    }

    fun toggleGenre(genre: String) {
        updateFilter { it.copy(genre = if (it.genre == genre) null else genre) }
    }

    fun toggleYear(year: Int) {
        updateFilter { it.copy(year = if (it.year == year) null else year) }
    }

    fun toggleSeason(season: AnimeSeason) {
        updateFilter { it.copy(season = if (it.season == season) null else season) }
    }

    fun toggleFormat(format: AnimeFormat) {
        updateFilter { it.copy(format = if (it.format == format) null else format) }
    }

    fun selectSort(sort: CatalogSort) {
        updateFilter { it.copy(sort = sort) }
    }

    fun applyPreset(
        sort: CatalogSort,
        format: AnimeFormat? = null,
        season: AnimeSeason? = null,
        year: Int? = null,
    ) {
        updateFilter {
            ExploreFilterState(
                query = "",
                genre = null,
                year = year,
                season = season,
                format = format,
                sort = sort,
            )
        }
    }

    fun clearFilters() {
        updateFilter {
            it.copy(
                genre = null,
                year = null,
                season = null,
                format = null,
                sort = CatalogSort.POPULARITY,
            )
        }
    }

    fun setFilterSheetOpen(open: Boolean) {
        _state.update { it.copy(isFilterSheetOpen = open) }
    }

    fun retry() {
        retryTrigger.tryEmit(Unit)
    }

    private fun updateFilter(transform: (ExploreFilterState) -> ExploreFilterState) {
        val next = transform(filterFlow.value)
        filterFlow.value = next
        _state.update { it.copy(filter = next) }
    }

    private suspend fun executeSearch(filter: ExploreFilterState) {
        _state.update { it.copy(isLoading = true, errorMessage = null) }
        val trimmedQuery = filter.query.trim()

        suspendRunCatching {
            catalogSearchService.searchAnime(
                filter = CatalogSearchFilter(
                    query = trimmedQuery.takeIf { it.isNotEmpty() },
                    genre = filter.genre,
                    year = filter.year,
                    season = filter.season,
                    format = filter.format,
                    sort = filter.sort,
                    limit = 30,
                ),
            )
        }.onSuccess { env ->
            val list = env.data.items
            if (trimmedQuery.length >= 3 && list.isNotEmpty()) {
                saveRecentSearch(trimmedQuery)
            }
            _state.update { it.copy(results = list, isLoading = false) }
        }.onFailure { err ->
            _state.update { it.copy(isLoading = false, errorMessage = err.message ?: "Search failed") }
        }
    }

    private fun loadRecentSearches() {
        viewModelScope.launch {
            suspendRunCatching { catalogSearchService.getRecentSearches() }
                .onSuccess { list -> _state.update { it.copy(recentSearches = list) } }
        }
    }

    private fun saveRecentSearch(query: String) {
        viewModelScope.launch {
            recentSearchMutex.withLock {
                val current = _state.value.recentSearches
                val updated = (listOf(query) + current.filterNot { it.equals(query, ignoreCase = true) })
                    .take(MAX_RECENT_SEARCHES)
                persistRecentSearchesLocked(updated)
            }
        }
    }

    private suspend fun persistRecentSearchesLocked(items: List<String>) {
        _state.update { it.copy(recentSearches = items) }
        suspendRunCatching { catalogSearchService.saveRecentSearches(items) }
    }

    private companion object {
        const val MAX_RECENT_SEARCHES = 10
    }
}
