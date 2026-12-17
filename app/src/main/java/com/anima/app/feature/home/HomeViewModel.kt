package com.anima.app.feature.home

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.anima.app.core.data.CatalogRepository
import com.anima.app.core.data.ContinueWatchingItem
import com.anima.app.core.data.HomeFeeds
import com.anima.app.core.data.WatchlistEntity
import com.anima.app.core.data.WatchlistStatus
import com.anima.app.core.model.AnimeCard
import com.anima.app.core.model.CanonicalIds
import kotlinx.coroutines.CancellationException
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
    private val catalogRepository: CatalogRepository,
) : ViewModel() {

    private val feedsState = MutableStateFlow<HomeFeeds?>(null)
    private val loadingState = MutableStateFlow(true)
    private val refreshingState = MutableStateFlow(false)
    private val errorState = MutableStateFlow<String?>(null)

    private val _effects = Channel<HomeEffect>(Channel.BUFFERED)
    val effects = _effects.receiveAsFlow()

    private var feedsJob: Job? = null

    val state: StateFlow<HomeUiState> = combine(
        feedsState,
        catalogRepository.observeContinueWatchingItems(limit = 20),
        catalogRepository.observeWatchlist(),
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
        loadFeeds(forceRefresh = true)
    }

    fun prefetchDetail(canonicalId: String, ids: CanonicalIds? = null) {
        viewModelScope.launch {
            try {
                catalogRepository.prefetchAnime(canonicalId, ids)
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                // Best-effort hover/scroll prefetch.
            }
        }
    }

    fun toggleSpotlightLibrary(anime: AnimeCard) {
        viewModelScope.launch {
            val alreadySaved = anime.id in state.value.savedAnimeIds
            if (alreadySaved) {
                catalogRepository.removeFromWatchlist(anime.id)
                _effects.trySend(HomeEffect.ShowMessage("Removed ${anime.displayTitle} from My List"))
            } else {
                catalogRepository.upsertWatchlist(anime, WatchlistStatus.WATCHING)
                _effects.trySend(HomeEffect.ShowMessage("Added ${anime.displayTitle} to My List"))
            }
        }
    }

    fun removeContinueWatching(item: ContinueWatchingItem) {
        viewModelScope.launch {
            catalogRepository.clearWatchHistoryEntry(item.primaryId)
            _effects.trySend(HomeEffect.ShowMessage("Removed ${item.title} from Continue Watching"))
        }
    }

    fun markContinueWatchingCompleted(item: ContinueWatchingItem) {
        viewModelScope.launch {
            catalogRepository.markContinueWatchingCompleted(item)
            _effects.trySend(
                HomeEffect.ShowMessage("Marked ${item.title} Ep ${item.targetEpisodeNumber} completed"),
            )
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

            catalogRepository.observeHomeFeeds(forceRefresh = forceRefresh)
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
        }
    }
}
