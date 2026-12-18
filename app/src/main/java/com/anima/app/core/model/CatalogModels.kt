package com.anima.app.core.model

import androidx.compose.runtime.Immutable
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.util.Locale

@Serializable
enum class CatalogSort {
    @SerialName("TRENDING")
    TRENDING,

    @SerialName("POPULARITY")
    POPULARITY,

    @SerialName("SCORE")
    SCORE,

    @SerialName("UPDATED")
    UPDATED,

    @SerialName("START_DATE")
    START_DATE,

    @SerialName("FAVOURITES")
    FAVOURITES,
}

@Serializable
enum class CatalogKind {
    @SerialName("trending")
    TRENDING,

    @SerialName("seasonal")
    SEASONAL,

    @SerialName("popular")
    POPULAR,

    @SerialName("top_rated")
    TOP_RATED,

    @SerialName("upcoming")
    UPCOMING,

    @SerialName("recent")
    RECENT,

    @SerialName("movies")
    MOVIES,

    @SerialName("genre")
    GENRE,

    @SerialName("search")
    SEARCH,

    @SerialName("custom")
    CUSTOM,
}

@Immutable
@Serializable
data class CatalogFilter(
    val query: String? = null,
    val season: AnimeSeason? = null,
    val year: Int? = null,
    val format: AnimeFormat? = null,
    val status: AnimeStatus? = null,
    val genre: String? = null,
    val genres: List<String> = emptyList(),
    val sort: CatalogSort? = null,
    val sfw: Boolean? = null,
)

@Immutable
@Serializable
data class CatalogDescriptor(
    val id: String,
    val title: String,
    val kind: CatalogKind = CatalogKind.CUSTOM,
    val supportsPagination: Boolean = true,
    val supportedFacets: List<String> = emptyList(),
    val defaultPageSize: Int = 20,
)

@Immutable
@Serializable
data class CatalogPage(
    val catalogId: String,
    val title: String? = null,
    val items: List<AnimeCard> = emptyList(),
    val page: Int = 1,
    val hasNextPage: Boolean = false,
    val totalEstimate: Int? = null,
)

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
        fun fromWire(value: String?): WatchlistStatus = when (value?.trim()?.uppercase(Locale.ROOT)) {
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

data class AniScheduleParsedIndex(
    val latestByAnilistId: Map<Int, Int> = emptyMap(),
    val latestByMalId: Map<Int, Int> = emptyMap(),
)

data class DubCatalogSnapshot(
    val enabled: Boolean = true,
    val dubbedMalIds: Set<Int> = emptySet(),
    val scheduleLatestDubByAnilistId: Map<Int, Int> = emptyMap(),
    val scheduleLatestDubByMalId: Map<Int, Int> = emptyMap(),
    val malDubsUpdatedAtMs: Long = 0L,
    val scheduleUpdatedAtMs: Long = 0L,
)
