package com.anima.app.feature.library

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.anima.app.core.data.CatalogRepository
import com.anima.app.core.data.DownloadEntity
import com.anima.app.core.data.WatchHistoryEntity
import com.anima.app.core.data.WatchlistEntity
import com.anima.app.core.data.WatchlistStatus
import com.anima.app.core.download.AnimaDownloadStore
import com.anima.app.core.model.AnimeCard
import com.anima.app.core.model.AnimeFormat
import com.anima.app.core.model.AnimeTitles
import com.anima.app.core.model.CanonicalIds
import com.anima.app.core.model.DownloadStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class LibraryTab(val label: String) {
    WATCHLIST("My List"),
    DOWNLOADS("Downloads"),
    HISTORY("History"),
}

@Immutable
data class DownloadedAnimeGroup(
    val animePrimaryId: String,
    val animeTitle: String,
    val posterUrl: String?,
    val totalBytes: Long,
    val episodes: List<DownloadEntity>,
)

enum class LibrarySort(val label: String) {
    UPDATED("Recent"),
    TITLE("Title A–Z"),
    SCORE("Top Score"),
    PROGRESS("Progress"),
}

@Immutable
data class LibraryUiState(
    val selectedTab: LibraryTab = LibraryTab.WATCHLIST,
    val isGridView: Boolean = true,
    val sort: LibrarySort = LibrarySort.UPDATED,
    val statusFilter: WatchlistStatus? = null,
    val searchQuery: String = "",
    val isSearchVisible: Boolean = false,
    val watchlistEntries: List<WatchlistEntity> = emptyList(),
    val statusCounts: Map<WatchlistStatus, Int> = emptyMap(),
    val filteredWatchlist: List<WatchlistEntity> = emptyList(),
    val filteredCards: List<AnimeCard> = emptyList(),
    val tabCounts: Map<LibraryTab, Int> = emptyMap(),
    val historyEntries: List<WatchHistoryEntity> = emptyList(),
    val activeDownloads: List<DownloadEntity> = emptyList(),
    val downloadedGroups: List<DownloadedAnimeGroup> = emptyList(),
    val totalDownloadedBytes: Long = 0L,
    val totalCompletedEpisodes: Int = 0,
    val activeDownloadingCount: Int = 0,
    val pausedOrFailedCount: Int = 0,
)

class LibraryViewModel(
    private val catalogRepository: CatalogRepository,
    private val downloadStore: AnimaDownloadStore? = null,
) : ViewModel() {

    private val selectedTab = MutableStateFlow(LibraryTab.WATCHLIST)
    private val isGridView = MutableStateFlow(true)
    private val sortOption = MutableStateFlow(LibrarySort.UPDATED)
    private val statusFilter = MutableStateFlow<WatchlistStatus?>(null)
    private val searchQuery = MutableStateFlow("")
    private val isSearchVisible = MutableStateFlow(false)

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
            catalogRepository.observeWatchlist(),
            catalogRepository.observeWatchHistory(),
            downloadStore?.observeAll() ?: flowOf(emptyList()),
            ::Triple,
        ),
    ) { params, (watchlist, history, downloads) ->
        val counts = LibraryTab.entries.associateWith { t ->
            when (t) {
                LibraryTab.WATCHLIST -> watchlist.size
                LibraryTab.HISTORY -> history.size
                LibraryTab.DOWNLOADS -> downloads.size
            }
        }
        val statusCounts = WatchlistStatus.entries.associateWith { st ->
            watchlist.count { WatchlistStatus.fromWire(it.status) == st }
        }
        val query = params.searchQuery.trim()

        val filteredWatchlist = watchlist
            .asSequence()
            .filter { entry ->
                params.statusFilter == null || WatchlistStatus.fromWire(entry.status) == params.statusFilter
            }
            .filter { entry ->
                query.isBlank() || entry.title.contains(query, ignoreCase = true)
            }
            .let { seq ->
                when (params.sort) {
                    LibrarySort.UPDATED -> seq.sortedByDescending { it.updatedAtEpochMs }
                    LibrarySort.TITLE -> seq.sortedBy { it.title.lowercase() }
                    LibrarySort.SCORE -> seq.sortedByDescending { it.ratingScore ?: 0.0 }
                    LibrarySort.PROGRESS -> seq.sortedByDescending { entry ->
                        val total = entry.totalEpisodes?.takeIf { it > 0 } ?: 1
                        entry.episodesWatched.toFloat() / total.toFloat()
                    }
                }
            }
            .toList()

        val filteredHistory = if (query.isBlank()) {
            history
        } else {
            history.filter { it.title.contains(query, ignoreCase = true) }
        }

        val matchingDownloads = if (query.isBlank()) {
            downloads
        } else {
            downloads.filter {
                it.animeTitle.contains(query, ignoreCase = true) ||
                    (it.episodeTitle?.contains(query, ignoreCase = true) == true)
            }
        }

        val activeDownloads = matchingDownloads.filter {
            DownloadStatus.fromWire(it.status) != DownloadStatus.COMPLETED
        }
        val completedDownloads = matchingDownloads.filter {
            DownloadStatus.fromWire(it.status) == DownloadStatus.COMPLETED
        }
        val completedGroups = completedDownloads
            .groupBy { it.animePrimaryId }
            .map { (animeId, eps) ->
                val sortedEps = eps.sortedBy { it.episodeNumber }
                val first = sortedEps.first()
                DownloadedAnimeGroup(
                    animePrimaryId = animeId,
                    animeTitle = first.animeTitle,
                    posterUrl = first.posterUrl,
                    totalBytes = sortedEps.sumOf { it.bytesDownloaded },
                    episodes = sortedEps,
                )
            }
            .sortedByDescending { grp -> grp.episodes.maxOfOrNull { it.updatedAtEpochMs } ?: 0L }

        val activeDownloadingCount = downloads.count {
            val st = DownloadStatus.fromWire(it.status)
            st == DownloadStatus.DOWNLOADING || st == DownloadStatus.QUEUED
        }
        val pausedOrFailedCount = downloads.count {
            val st = DownloadStatus.fromWire(it.status)
            st == DownloadStatus.PAUSED || st == DownloadStatus.FAILED
        }

        LibraryUiState(
            selectedTab = params.tab,
            isGridView = params.isGridView,
            sort = params.sort,
            statusFilter = params.statusFilter,
            searchQuery = params.searchQuery,
            isSearchVisible = params.isSearchVisible,
            watchlistEntries = watchlist,
            statusCounts = statusCounts,
            filteredWatchlist = filteredWatchlist,
            filteredCards = filteredWatchlist.map { it.toAnimeCard() },
            tabCounts = counts,
            historyEntries = filteredHistory,
            activeDownloads = activeDownloads,
            downloadedGroups = completedGroups,
            totalDownloadedBytes = downloads.sumOf { it.bytesDownloaded },
            totalCompletedEpisodes = downloads.count { DownloadStatus.fromWire(it.status) == DownloadStatus.COMPLETED },
            activeDownloadingCount = activeDownloadingCount,
            pausedOrFailedCount = pausedOrFailedCount,
        )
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
        val nextIdx = (entries.indexOf(sortOption.value) + 1) % entries.size
        sortOption.value = entries[nextIdx]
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
            catalogRepository.upsertWatchlist(
                card = entry.toAnimeCard(),
                status = status,
                episodesWatched = entry.episodesWatched,
                ratingScore = entry.ratingScore,
            )
        }
    }

    fun stepEpisodesWatched(entry: WatchlistEntity, delta: Int) {
        viewModelScope.launch {
            val maxEp = entry.totalEpisodes?.takeIf { it > 0 } ?: 9_999
            val nextEp = (entry.episodesWatched + delta).coerceIn(0, maxEp)
            val currentStatus = WatchlistStatus.fromWire(entry.status)
            val nextStatus = when {
                entry.totalEpisodes != null && entry.totalEpisodes > 0 && nextEp >= entry.totalEpisodes -> WatchlistStatus.COMPLETED
                currentStatus == WatchlistStatus.PLANNING && nextEp > 0 -> WatchlistStatus.WATCHING
                else -> currentStatus
            }
            catalogRepository.upsertWatchlist(
                card = entry.toAnimeCard(),
                status = nextStatus,
                episodesWatched = nextEp,
                ratingScore = entry.ratingScore,
            )
        }
    }

    fun removeFromWatchlist(primaryId: String) {
        viewModelScope.launch {
            catalogRepository.removeFromWatchlist(primaryId)
        }
    }

    fun removeHistoryEntry(primaryId: String) {
        viewModelScope.launch {
            catalogRepository.clearWatchHistoryEntry(primaryId)
        }
    }

    fun clearHistory() {
        viewModelScope.launch {
            catalogRepository.clearWatchHistory()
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
        viewModelScope.launch {
            downloadStore?.clearAllDownloads()
        }
    }
}

private data class LibraryFilterParams(
    val tab: LibraryTab,
    val isGridView: Boolean,
    val sort: LibrarySort,
    val statusFilter: WatchlistStatus?,
    val searchQuery: String,
    val isSearchVisible: Boolean,
)

fun WatchlistEntity.toAnimeCard(): AnimeCard {
    val parsedFormat = format?.let { raw ->
        runCatching { AnimeFormat.valueOf(raw.uppercase()) }.getOrNull()
    } ?: AnimeFormat.UNKNOWN
    return AnimeCard(
        id = primaryId,
        ids = CanonicalIds(
            primary = primaryId,
            anilist = anilistId ?: primaryId.removePrefix("anilist:").toIntOrNull(),
            mal = malId,
            kitsu = kitsuId,
            imdb = imdbId,
        ),
        title = title,
        titles = AnimeTitles(primary = title),
        poster = posterUrl,
        banner = bannerUrl,
        format = parsedFormat,
        episodeCount = totalEpisodes,
        score = ratingScore,
    )
}
