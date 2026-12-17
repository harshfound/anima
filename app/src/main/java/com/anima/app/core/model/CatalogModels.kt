package com.anima.app.core.model

import androidx.compose.runtime.Immutable
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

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
