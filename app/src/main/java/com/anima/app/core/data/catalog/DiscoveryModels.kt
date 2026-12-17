package com.anima.app.core.data

import androidx.compose.runtime.Immutable
import com.anima.app.core.model.AnimeCard
import com.anima.app.core.model.AnimeFormat
import com.anima.app.core.model.AnimeIdentity
import com.anima.app.core.model.AnimeMeta
import com.anima.app.core.model.AnimeSeason
import com.anima.app.core.model.AnimeStatus
import com.anima.app.core.model.CanonicalIds
import com.anima.app.core.model.CatalogFilter
import com.anima.app.core.model.CatalogSort
import com.anima.app.core.model.DiagnosticEvent
import com.anima.app.core.model.EpisodeExternalIds
import com.anima.app.core.model.EpisodeKind
import com.anima.app.core.model.EpisodeRef
import com.anima.app.core.model.FillerStatus
import com.anima.app.core.model.SkipMarker
import kotlinx.serialization.Serializable

enum class WatchlistStatus(
    val wireValue: String,
    val label: String,
) {
    WATCHING("WATCHING", "Watching"),
    PLANNING("PLANNING", "Planning"),
    COMPLETED("COMPLETED", "Completed"),
    PAUSED("PAUSED", "Paused"),
    DROPPED("DROPPED", "Dropped"),
    ;

    companion object {
        fun fromWire(value: String?): WatchlistStatus = when (value?.trim()?.uppercase()) {
            "WATCHING" -> WATCHING
            "PLANNING", "PLAN_TO_WATCH" -> PLANNING
            "COMPLETED" -> COMPLETED
            "PAUSED", "ON_HOLD" -> PAUSED
            "DROPPED" -> DROPPED
            else -> PLANNING
        }
    }
}

@Immutable
@Serializable
data class HomeFeeds(
    val heroSpotlight: List<AnimeCard> = emptyList(),
    val heroSpotlightEpochDay: Long = 0L,
    val trending: List<AnimeCard> = emptyList(),
    val seasonal: List<AnimeCard> = emptyList(),
    val popular: List<AnimeCard> = emptyList(),
    val movies: List<AnimeCard> = emptyList(),
    val topRated: List<AnimeCard> = emptyList(),
    val upcoming: List<AnimeCard> = emptyList(),
    val fetchedAtEpochMs: Long = 0L,
    val diagnostics: List<DiagnosticEvent> = emptyList(),
) {
    val isEmpty: Boolean
        get() = heroSpotlight.isEmpty() &&
            trending.isEmpty() &&
            seasonal.isEmpty() &&
            popular.isEmpty() &&
            movies.isEmpty() &&
            topRated.isEmpty() &&
            upcoming.isEmpty()
}

@Immutable
data class ContinueWatchingItem(
    val entry: WatchHistoryEntity,
    val targetEpisodeNumber: Int = entry.episodeNumber,
    val isUpNext: Boolean = false,
    val backdropUrl: String? = null,
    val episodeThumbnailUrl: String? = null,
    val totalEpisodes: Int? = null,
    val hasDub: Boolean = false,
    val score: Double? = null,
) {
    val primaryId: String get() = entry.primaryId
    val title: String get() = entry.title
    val category: String get() = entry.category
    val artworkUrl: String?
        get() = episodeThumbnailUrl?.takeIf { it.isNotBlank() }
            ?: backdropUrl?.takeIf { it.isNotBlank() }
            ?: entry.posterUrl?.takeIf { it.isNotBlank() }
    val isLandscapeArtwork: Boolean
        get() = !episodeThumbnailUrl.isNullOrBlank() || !backdropUrl.isNullOrBlank()
    val progressFraction: Float
        get() = when {
            isUpNext -> 0f
            entry.durationMs > 0L -> (entry.positionMs.toFloat() / entry.durationMs.toFloat()).coerceIn(0f, 1f)
            entry.completed -> 1f
            entry.positionMs > 0L -> 0.05f
            else -> 0f
        }
}

@Immutable
data class MergedEpisode(
    val id: String,
    val number: Int,
    val absoluteNumber: Int? = null,
    val seasonNumber: Int? = null,
    val seasonName: String? = null,
    val seasonEpisodeNumber: Int? = null,
    val kind: EpisodeKind = EpisodeKind.REGULAR,
    val title: String? = null,
    val localizedTitles: Map<String, String> = emptyMap(),
    val synopsis: String? = null,
    val thumbnail: String? = null,
    val airDate: String? = null,
    val airDateUtc: String? = null,
    val durationSeconds: Int? = null,
    val rating: Double? = null,
    val isFiller: Boolean = false,
    val isRecap: Boolean = false,
    val fillerStatus: FillerStatus = FillerStatus.UNKNOWN,
    val skipMarkers: List<SkipMarker> = emptyList(),
    val externalIds: EpisodeExternalIds? = null,
    val watchPositionMs: Long = 0L,
    val watchDurationMs: Long = 0L,
    val isWatched: Boolean = false,
    val isInProgress: Boolean = false,
    val isDubAvailable: Boolean = false,
    val isReleased: Boolean = true,
    val releaseNote: String? = null,
) {
    val displayTitle: String
        get() = title?.takeIf { it.isNotBlank() } ?: "Episode $number"

    val progressFraction: Float
        get() = when {
            isWatched -> 1.0f
            watchDurationMs > 0L -> (watchPositionMs.toFloat() / watchDurationMs.toFloat()).coerceIn(0f, 1f)
            else -> 0.0f
        }

    fun toEpisodeRef(): EpisodeRef = EpisodeRef(
        number = number,
        absoluteNumber = absoluteNumber,
        seasonNumber = seasonNumber,
        seasonEpisodeNumber = seasonEpisodeNumber,
        kind = kind,
        durationSeconds = durationSeconds,
    )
}

@Immutable
data class EpisodeRange(
    val index: Int,
    val startEpisode: Int,
    val endEpisode: Int,
    val label: String = if (startEpisode == endEpisode) "$startEpisode" else "$startEpisode–$endEpisode",
    val count: Int,
)

@Immutable
data class EpisodePage(
    val range: EpisodeRange,
    val episodes: List<MergedEpisode>,
)

@Immutable
data class EpisodeGuideResult(
    val primaryId: String,
    val ids: CanonicalIds,
    val regularEpisodes: List<MergedEpisode> = emptyList(),
    val specialEpisodes: List<MergedEpisode> = emptyList(),
    val ranges: List<EpisodeRange> = emptyList(),
    val pages: List<EpisodePage> = emptyList(),
    val resumeEpisodeNumber: Int? = null,
    val resumePositionMs: Long = 0L,
    val totalRegular: Int = regularEpisodes.size,
    val totalSpecials: Int = specialEpisodes.size,
) {
    fun episodesInRange(rangeIndex: Int): List<MergedEpisode> =
        pages.getOrNull(rangeIndex)?.episodes ?: emptyList()

    fun findEpisode(episodeNumber: Int, includeSpecials: Boolean = false): MergedEpisode? =
        regularEpisodes.firstOrNull { it.number == episodeNumber }
            ?: if (includeSpecials) specialEpisodes.firstOrNull { it.number == episodeNumber } else null
}

@Immutable
data class ComposedAnimeDetail(
    val primaryId: String,
    val ids: CanonicalIds,
    val meta: AnimeMeta,
    val episodeGuide: EpisodeGuideResult,
    val identity: AnimeIdentity,
    val diagnostics: List<DiagnosticEvent> = emptyList(),
)

@Immutable
data class SwrResource<T>(
    val data: T? = null,
    val isFromCache: Boolean = false,
    val isRefreshing: Boolean = false,
    val error: Throwable? = null,
    val diagnostics: List<DiagnosticEvent> = emptyList(),
)

@Immutable
data class CatalogSearchFilter(
    val query: String? = null,
    val season: AnimeSeason? = null,
    val year: Int? = null,
    val format: AnimeFormat? = null,
    val status: AnimeStatus? = null,
    val genre: String? = null,
    val genres: List<String> = emptyList(),
    val sort: CatalogSort? = null,
    val sfw: Boolean? = null,
    val page: Int = 1,
    val limit: Int = 24,
) {
    fun toCatalogFilter(): CatalogFilter = CatalogFilter(
        query = query?.trim()?.takeIf { it.isNotEmpty() },
        season = season,
        year = year,
        format = format,
        status = status,
        genre = genre?.trim()?.takeIf { it.isNotEmpty() },
        genres = genres.map { it.trim() }.filter { it.isNotEmpty() },
        sort = sort,
        sfw = sfw,
    )
}
