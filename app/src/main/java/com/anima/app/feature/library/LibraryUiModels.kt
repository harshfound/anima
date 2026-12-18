package com.anima.app.feature.library

import androidx.compose.runtime.Immutable
import com.anima.app.core.data.DownloadEntity
import com.anima.app.core.data.WatchHistoryEntity
import com.anima.app.core.data.WatchlistEntity
import com.anima.app.core.model.AnimeCard
import com.anima.app.core.model.AnimeFormat
import com.anima.app.core.model.AnimeTitles
import com.anima.app.core.model.CanonicalIds
import com.anima.app.core.model.DownloadStatus
import com.anima.app.core.model.WatchlistStatus
import java.util.Locale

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

internal data class LibraryFilterParams(
    val tab: LibraryTab,
    val isGridView: Boolean,
    val sort: LibrarySort,
    val statusFilter: WatchlistStatus?,
    val searchQuery: String,
    val isSearchVisible: Boolean,
)

internal object LibraryStateMapper {

    fun project(
        params: LibraryFilterParams,
        watchlist: List<WatchlistEntity>,
        history: List<WatchHistoryEntity>,
        downloads: List<DownloadEntity>,
    ): LibraryUiState {
        val counts = LibraryTab.entries.associateWith { tab ->
            when (tab) {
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
            .filter { entry -> params.statusFilter == null || WatchlistStatus.fromWire(entry.status) == params.statusFilter }
            .filter { entry -> query.isBlank() || entry.title.contains(query, ignoreCase = true) }
            .let { seq ->
                when (params.sort) {
                    LibrarySort.UPDATED -> seq.sortedByDescending { it.updatedAtEpochMs }
                    LibrarySort.TITLE -> seq.sortedBy { it.title.lowercase(Locale.US) }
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

        val activeDownloads = matchingDownloads.filter { DownloadStatus.fromWire(it.status) != DownloadStatus.COMPLETED }
        val completedGroups = matchingDownloads
            .filter { DownloadStatus.fromWire(it.status) == DownloadStatus.COMPLETED }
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

        return LibraryUiState(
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
            activeDownloadingCount = downloads.count {
                val st = DownloadStatus.fromWire(it.status)
                st == DownloadStatus.DOWNLOADING || st == DownloadStatus.QUEUED
            },
            pausedOrFailedCount = downloads.count {
                val st = DownloadStatus.fromWire(it.status)
                st == DownloadStatus.PAUSED || st == DownloadStatus.FAILED
            },
        )
    }
}

fun WatchlistEntity.toAnimeCard(): AnimeCard {
    val parsedFormat = format?.let { raw ->
        runCatching { AnimeFormat.valueOf(raw.uppercase(Locale.US)) }.getOrNull()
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
