package com.anima.app.feature.home

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.anima.app.core.data.CatalogRepository
import com.anima.app.core.data.ContinueWatchingItem
import com.anima.app.core.data.HomeFeeds
import com.anima.app.core.data.WatchlistEntity
import com.anima.app.core.data.WatchlistStatus
import com.anima.app.core.datastore.UserPreferencesStore
import com.anima.app.core.engine.AddonRepository
import com.anima.app.core.model.AddonResource
import com.anima.app.core.model.AnimeCard
import com.anima.app.core.model.AudioCategory
import com.anima.app.core.model.CanonicalIds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@Immutable
data class HomeUiState(
    val feeds: HomeFeeds? = null,
    val continueWatching: List<ContinueWatchingItem> = emptyList(),
    val savedAnimeIds: Set<String> = emptySet(),
    val watchlistStatuses: Map<String, WatchlistStatus> = emptyMap(),
    val preferredCategory: AudioCategory = AudioCategory.SUB,
    /** Null while unknown (not checked yet, or repository not wired). */
    val hasStreamSources: Boolean? = null,
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val errorMessage: String? = null,
)

sealed interface HomeEffect {
    data class ShowMessage(
        val message: String,
        val actionLabel: String? = null,
        val onAction: (() -> Unit)? = null,
    ) : HomeEffect
}

/**
 * [userPreferencesStore] and [addonRepository] are optional so existing DI
 * keeps compiling; wire both in UiModule to enable preference-aware Watch
 * and the no-sources banner. Until then the UI degrades honestly (SUB
 * default, banner hidden) instead of guessing.
 */
class HomeViewModel(
    private val catalogRepository: CatalogRepository,
    private val userPreferencesStore: UserPreferencesStore? = null,
    private val addonRepository: AddonRepository? = null,
) : ViewModel() {

    private val feedsState = MutableStateFlow<HomeFeeds?>(null)
    private val loadingState = MutableStateFlow(true)
    private val refreshingState = MutableStateFlow(false)
    private val errorState = MutableStateFlow<String?>(null)
    private val hasStreamSourcesState = MutableStateFlow<Boolean?>(null)

    private val _effects = Channel<HomeEffect>(Channel.BUFFERED)
    val effects = _effects.receiveAsFlow()

    private var feedsJob: Job? = null

    private val preferredCategoryFlow = userPreferencesStore?.preferencesFlow
        ?.map { it.preferredCategory }
        ?: flowOf(AudioCategory.SUB)

    val state: StateFlow<HomeUiState> = combine(
        feedsState,
        catalogRepository.observeContinueWatchingItems(limit = 20),
        catalogRepository.observeWatchlist(),
        loadingState,
        refreshingState,
        errorState,
        preferredCategoryFlow,
        hasStreamSourcesState,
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
        val preferredCategory = values[6] as AudioCategory
        val hasStreamSources = values[7] as Boolean?

        HomeUiState(
            feeds = feeds,
            continueWatching = history,
            savedAnimeIds = watchlist.mapTo(mutableSetOf()) { it.primaryId },
            watchlistStatuses = watchlist.associate {
                it.primaryId to WatchlistStatus.fromWire(it.status)
            },
            preferredCategory = preferredCategory,
            hasStreamSources = hasStreamSources,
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
        refreshStreamSourceState()
    }

    fun refresh() {
        loadFeeds(forceRefresh = true)
        refreshStreamSourceState()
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
            val previousStatus = state.value.watchlistStatuses[anime.id]
            if (previousStatus != null) {
                catalogRepository.removeFromWatchlist(anime.id)
                _effects.trySend(
                    HomeEffect.ShowMessage(
                        message = "Removed ${anime.displayTitle} from Library",
                        actionLabel = "Undo",
                        onAction = {
                            viewModelScope.launch {
                                catalogRepository.upsertWatchlist(anime, previousStatus)
                            }
                        },
                    ),
                )
            } else {
                // Saving means "plan to watch", not "already watching".
                catalogRepository.upsertWatchlist(anime, WatchlistStatus.PLANNING)
                _effects.trySend(
                    HomeEffect.ShowMessage(
                        message = "Added ${anime.displayTitle} to Library",
                        actionLabel = "Undo",
                        onAction = {
                            viewModelScope.launch {
                                catalogRepository.removeFromWatchlist(anime.id)
                            }
                        },
                    ),
                )
            }
        }
    }

    fun removeContinueWatching(item: ContinueWatchingItem) {
        viewModelScope.launch {
            catalogRepository.clearWatchHistoryEntry(item.primaryId)
            _effects.trySend(
                HomeEffect.ShowMessage("Removed ${item.title} from Continue Watching"),
            )
        }
    }

    fun markContinueWatchingCompleted(item: ContinueWatchingItem) {
        viewModelScope.launch {
            catalogRepository.markContinueWatchingCompleted(item)
            _effects.trySend(
                HomeEffect.ShowMessage(
                    "Marked ${item.title} Ep ${item.targetEpisodeNumber} completed",
                ),
            )
        }
    }

    private fun refreshStreamSourceState() {
        val repository = addonRepository ?: return
        viewModelScope.launch {
            hasStreamSourcesState.value = try {
                repository.getEnabledAddons(AddonResource.STREAMS).isNotEmpty()
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                null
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

            catalogRepository.observeHomeFeeds(forceRefresh = forceRefresh)
                .collectLatest { swr ->
                    if (swr.data != null) {
                        // Accept empty feeds too: the UI renders a proper
                        // empty state instead of a blank black screen.
                        feedsState.value = swr.data
                        loadingState.value = false
                    }
                    if (!swr.isRefreshing) {
                        loadingState.value = false
                        refreshingState.value = false
                    }
                    if (swr.error != null && swr.data == null && feedsState.value == null) {
                        // Plain language only; never surface raw exceptions.
                        errorState.value =
                            "Couldn't load your home feed. Check your connection and try again."
                    }
                }
        }
    }
}
