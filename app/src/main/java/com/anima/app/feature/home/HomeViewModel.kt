package com.anima.app.feature.home

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.anima.app.core.common.suspendRunCatching
import com.anima.app.core.data.AnimeDetailService
import com.anima.app.core.data.CatalogRepository
import com.anima.app.core.data.ContinueWatchingItem
import com.anima.app.core.data.HomeCatalogService
import com.anima.app.core.data.WatchProgressRepository
import com.anima.app.core.data.WatchlistEntity
import com.anima.app.core.model.AnimeCard
import com.anima.app.core.model.CanonicalIds
import com.anima.app.core.model.HomeFeeds
import com.anima.app.core.model.WatchlistStatus
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@Immutable
data class HomeUiState(
    val feeds: HomeFeeds? = null,
    val continueWatching: List<ContinueWatchingItem> = emptyList(),
    val savedAnimeIds: Set<String> = emptySet(),
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val errorMessage: String? = null,
)

sealed interface HomeEffect {
    data class ShowMessage(val message: String) : HomeEffect
}

class HomeViewModel(
    private val homeCatalogService: HomeCatalogService,
    private val animeDetailService: AnimeDetailService,
    private val watchProgressRepository: WatchProgressRepository,
    private val catalogRepository: CatalogRepository,
) : ViewModel() {

    private val feedsState = MutableStateFlow<HomeFeeds?>(null)
    private val loadingState = MutableStateFlow(true)
    private val refreshingState = MutableStateFlow(false)
    private val errorState = MutableStateFlow<String?>(null)

    private val _effects = Channel<HomeEffect>(Channel.BUFFERED)
    val effects = _effects.receiveAsFlow()

    private var feedsJob: Job? = null
    private val pendingLibraryIds = mutableSetOf<String>()
    private val pendingHistoryIds = mutableSetOf<String>()

    val state: StateFlow<HomeUiState> = combine(
        feedsState,
        catalogRepository.observeContinueWatchingItems(limit = 20),
        watchProgressRepository.observeWatchlist(),
        loadingState,
        refreshingState,
        errorState,
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val feeds = values[0] as HomeFeeds?
        @Suppress("UNCHECKED_CAST")
        val history = values[1] as List<ContinueWatchingItem>
        @Suppress("UNCHECKED_CAST")
        val watchlist = values[2] as List<WatchlistEntity>
        val isLoading = values[3] as Boolean
        val isRefreshing = values[4] as Boolean
        val error = values[5] as String?

        HomeUiState(
            feeds = feeds,
            continueWatching = history,
            savedAnimeIds = watchlist.mapTo(mutableSetOf()) { it.primaryId },
            isLoading = isLoading,
            isRefreshing = isRefreshing,
            errorMessage = error,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = HomeUiState(),
    )

    init {
        loadFeeds(forceRefresh = false)
    }

    fun refresh() {
        if (refreshingState.value && feedsJob?.isActive == true) return
        loadFeeds(forceRefresh = true)
    }

    fun prefetchDetail(canonicalId: String, ids: CanonicalIds? = null) {
        viewModelScope.launch {
            suspendRunCatching { animeDetailService.prefetchAnime(canonicalId, ids) }
        }
    }

    fun toggleSpotlightLibrary(anime: AnimeCard) {
        if (!pendingLibraryIds.add(anime.id)) return
        viewModelScope.launch {
            try {
                val alreadySaved = anime.id in state.value.savedAnimeIds
                suspendRunCatching {
                    if (alreadySaved) {
                        watchProgressRepository.removeFromWatchlist(anime.id)
                    } else {
                        watchProgressRepository.upsertWatchlist(anime, WatchlistStatus.WATCHING)
                    }
                }.onSuccess {
                    val msg = if (alreadySaved) {
                        "Removed ${anime.displayTitle} from My List"
                    } else {
                        "Added ${anime.displayTitle} to My List"
                    }
                    _effects.trySend(HomeEffect.ShowMessage(msg))
                }.onFailure { err ->
                    _effects.trySend(HomeEffect.ShowMessage(err.message ?: "Unable to update My List"))
                }
            } finally {
                pendingLibraryIds.remove(anime.id)
            }
        }
    }

    fun removeContinueWatching(item: ContinueWatchingItem) {
        if (!pendingHistoryIds.add(item.primaryId)) return
        viewModelScope.launch {
            try {
                suspendRunCatching {
                    watchProgressRepository.clearWatchHistoryEntry(item.primaryId)
                }.onSuccess {
                    _effects.trySend(HomeEffect.ShowMessage("Removed ${item.title} from Continue Watching"))
                }.onFailure { err ->
                    _effects.trySend(HomeEffect.ShowMessage(err.message ?: "Unable to remove item"))
                }
            } finally {
                pendingHistoryIds.remove(item.primaryId)
            }
        }
    }

    fun markContinueWatchingCompleted(item: ContinueWatchingItem) {
        if (!pendingHistoryIds.add(item.primaryId)) return
        viewModelScope.launch {
            try {
                suspendRunCatching {
                    catalogRepository.markContinueWatchingCompleted(item)
                }.onSuccess {
                    _effects.trySend(
                        HomeEffect.ShowMessage("Marked ${item.title} Ep ${item.targetEpisodeNumber} completed"),
                    )
                }.onFailure { err ->
                    _effects.trySend(HomeEffect.ShowMessage(err.message ?: "Unable to mark episode watched"))
                }
            } finally {
                pendingHistoryIds.remove(item.primaryId)
            }
        }
    }

    private fun loadFeeds(forceRefresh: Boolean) {
        feedsJob?.cancel()
        feedsJob = viewModelScope.launch {
            if (forceRefresh) {
                refreshingState.value = true
            } else if (feedsState.value == null) {
                loadingState.value = true
            }
            errorState.value = null

            try {
                homeCatalogService.observeHomeFeeds(forceRefresh = forceRefresh)
                    .collectLatest { swr ->
                        if (swr.data != null && !swr.data.isEmpty) {
                            feedsState.value = swr.data
                            loadingState.value = false
                        }
                        if (!swr.isRefreshing) {
                            loadingState.value = false
                            refreshingState.value = false
                        }
                        if (swr.error != null && swr.data == null && feedsState.value == null) {
                            errorState.value = swr.error.message ?: "Unable to load Home"
                        }
                    }
            } finally {
                refreshingState.value = false
                loadingState.value = false
            }
        }
    }
}
