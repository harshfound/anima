package com.anima.app.feature.explore

import com.anima.app.core.model.AnimeFormat
import com.anima.app.core.model.AnimeSeason
import com.anima.app.core.model.CatalogSort

object ExploreFilterCatalog {
    val genres = listOf(
        "Action",
        "Adventure",
        "Comedy",
        "Drama",
        "Fantasy",
        "Horror",
        "Mecha",
        "Music",
        "Mystery",
        "Psychological",
        "Romance",
        "Sci-Fi",
        "Slice of Life",
        "Sports",
        "Supernatural",
        "Thriller",
    )

    val seasons = listOf(
        AnimeSeason.WINTER to "Winter",
        AnimeSeason.SPRING to "Spring",
        AnimeSeason.SUMMER to "Summer",
        AnimeSeason.FALL to "Fall",
    )

    val formats = listOf(
        AnimeFormat.TV to "TV",
        AnimeFormat.MOVIE to "Movie",
        AnimeFormat.OVA to "OVA",
        AnimeFormat.ONA to "ONA",
        AnimeFormat.SPECIAL to "Special",
    )

    val years: List<Int> = (2026 downTo 1995).toList()

    val sorts = listOf(
        CatalogSort.POPULARITY to "Popular",
        CatalogSort.TRENDING to "Trending",
        CatalogSort.SCORE to "Top Rated",
        CatalogSort.START_DATE to "Newest",
    )
}
