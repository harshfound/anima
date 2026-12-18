package com.anima.app.feature.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.anima.app.core.common.suspendRunCatching
import com.anima.app.core.data.DownloadEntity
import com.anima.app.core.data.WatchProgressRepository
import com.anima.app.core.data.WatchlistEntity
import com.anima.app.core.download.AnimaDownloadStore
import com.anima.app.core.model.DownloadStatus
import com.anima.app.core.model.WatchlistStatus
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class LibraryViewModel(
    private val watchProgressRepository: WatchProgressRepository,
    private val downloadStore: AnimaDownloadStore? = null,
) : ViewModel() {

    private val selectedTab = MutableStateFlow(LibraryTab.WATCHLIST)
    private val isGridView = MutableStateFlow(true)
    private val sortOption = MutableStateFlow(LibrarySort.UPDATED)
    private val statusFilter = MutableStateFlow<WatchlistStatus?>(null)
    private val searchQuery = MutableStateFlow("")
    private val isSearchVisible = MutableStateFlow(false)

    private val watchlistMutexes = ConcurrentHashMap<String, Mutex>()
    private val pendingHistoryIds = mutableSetOf<String>()
    private var isClearingHistory = false
    private var isClearingDownloads = false

    val state: StateFlow<LibraryUiState> = combine(
        combine(
            selectedTab,
            isGridView,
            sortOption,
            statusFilter,
            combine(searchQuery, isSearchVisible, ::Pair),
        ) { tab, grid, sort, filter, (query, searchOpen) ->
            LibraryFilterParams(tab, grid, sort, filter, query, searchOpen)
        },
        combine(
            watchProgressRepository.observeWatchlist(),
            watchProgressRepository.observeWatchHistory(),
            downloadStore?.observeAll() ?: flowOf(emptyList()),
            ::Triple,
        ),
    ) { params, (watchlist, history, downloads) ->
        LibraryStateMapper.project(params, watchlist, history, downloads)
    }.flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = LibraryUiState(),
        )

    fun selectTab(tab: LibraryTab) {
        selectedTab.value = tab
    }

    fun toggleViewMode() {
        isGridView.value = !isGridView.value
    }

    fun cycleSort() {
        val entries = LibrarySort.entries
        sortOption.value = entries[(entries.indexOf(sortOption.value) + 1) % entries.size]
    }

    fun selectStatusFilter(status: WatchlistStatus?) {
        statusFilter.value = if (statusFilter.value == status) null else status
    }

    fun toggleSearchVisibility() {
        val next = !isSearchVisible.value
        isSearchVisible.value = next
        if (!next) searchQuery.value = ""
    }

    fun updateSearchQuery(query: String) {
        searchQuery.value = query
    }

    fun updateWatchlistStatus(entry: WatchlistEntity, status: WatchlistStatus) {
        viewModelScope.launch {
            watchlistMutex(entry.primaryId).withLock {
                val latest = latestWatchlistEntry(entry)
                suspendRunCatching {
                    watchProgressRepository.upsertWatchlist(
                        card = latest.toAnimeCard(),
                        status = status,
                        episodesWatched = latest.episodesWatched,
                        ratingScore = latest.ratingScore,
                    )
                }
            }
        }
    }

    fun stepEpisodesWatched(entry: WatchlistEntity, delta: Int) {
        viewModelScope.launch {
            watchlistMutex(entry.primaryId).withLock {
                val latest = latestWatchlistEntry(entry)
                val maxEp = latest.totalEpisodes?.takeIf { it > 0 } ?: 9_999
                val nextEp = (latest.episodesWatched + delta).coerceIn(0, maxEp)
                val currentStatus = WatchlistStatus.fromWire(latest.status)
                val nextStatus = when {
                    latest.totalEpisodes != null && latest.totalEpisodes > 0 && nextEp >= latest.totalEpisodes ->
                        WatchlistStatus.COMPLETED
                    currentStatus == WatchlistStatus.PLANNING && nextEp > 0 ->
                        WatchlistStatus.WATCHING
                    else -> currentStatus
                }
                suspendRunCatching {
                    watchProgressRepository.upsertWatchlist(
                        card = latest.toAnimeCard(),
                        status = nextStatus,
                        episodesWatched = nextEp,
                        ratingScore = latest.ratingScore,
                    )
                }
            }
        }
    }

    fun removeFromWatchlist(primaryId: String) {
        viewModelScope.launch {
            watchlistMutex(primaryId).withLock {
                suspendRunCatching { watchProgressRepository.removeFromWatchlist(primaryId) }
            }
        }
    }

    fun removeHistoryEntry(primaryId: String) {
        if (!pendingHistoryIds.add(primaryId)) return
        viewModelScope.launch {
            try {
                suspendRunCatching { watchProgressRepository.clearWatchHistoryEntry(primaryId) }
            } finally {
                pendingHistoryIds.remove(primaryId)
            }
        }
    }

    fun clearHistory() {
        if (isClearingHistory) return
        isClearingHistory = true
        viewModelScope.launch {
            try {
                suspendRunCatching { watchProgressRepository.clearWatchHistory() }
            } finally {
                isClearingHistory = false
            }
        }
    }

    fun togglePauseOrRetryDownload(entity: DownloadEntity) {
        val store = downloadStore ?: return
        when (DownloadStatus.fromWire(entity.status)) {
            DownloadStatus.DOWNLOADING, DownloadStatus.QUEUED -> store.pauseDownload(entity.downloadId)
            DownloadStatus.PAUSED -> store.resumeDownload(entity.downloadId)
            DownloadStatus.FAILED -> store.retryDownload(entity.downloadId)
            DownloadStatus.COMPLETED -> Unit
        }
    }

    fun pauseAllDownloads() {
        downloadStore?.pauseAllDownloads()
    }

    fun resumeAllDownloads() {
        downloadStore?.resumeAllDownloads()
    }

    fun deleteDownload(downloadId: String) {
        downloadStore?.cancelAndDeleteDownload(downloadId)
    }

    fun deleteAnimeDownloads(animePrimaryId: String) {
        downloadStore?.deleteAnimeDownloads(animePrimaryId)
    }

    fun clearAllDownloads() {
        if (isClearingDownloads) return
        isClearingDownloads = true
        viewModelScope.launch {
            try {
                suspendRunCatching { downloadStore?.clearAllDownloads() }
            } finally {
                isClearingDownloads = false
            }
        }
    }

    private fun watchlistMutex(primaryId: String): Mutex =
        watchlistMutexes.getOrPut(primaryId) { Mutex() }

    private fun latestWatchlistEntry(fallback: WatchlistEntity): WatchlistEntity =
        state.value.watchlistEntries.firstOrNull { it.primaryId == fallback.primaryId } ?: fallback
}
