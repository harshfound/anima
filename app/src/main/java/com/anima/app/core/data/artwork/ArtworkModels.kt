package com.anima.app.core.data

import com.anima.app.core.model.CanonicalIds
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class TmdbImageAsset(
    @SerialName("file_path")
    val filePath: String = "",
    @SerialName("iso_639_1")
    val iso6391: String? = null,
    @SerialName("vote_average")
    val voteAverage: Double = 0.0,
    val width: Int = 0,
    val height: Int = 0,
)

@Serializable
data class TmdbImagesResponse(
    val backdrops: List<TmdbImageAsset> = emptyList(),
    val logos: List<TmdbImageAsset> = emptyList(),
    val posters: List<TmdbImageAsset> = emptyList(),
)

@Serializable
data class AniZipMappingsEnvelope(
    val mappings: AniZipMappingsFields? = null,
)

@Serializable
data class AniZipMappingsFields(
    @SerialName("anilist_id")
    val anilistId: Int? = null,
    @SerialName("mal_id")
    val malId: Int? = null,
    @SerialName("kitsu_id")
    val kitsuId: Int? = null,
    @SerialName("themoviedb_id")
    val tmdbId: Int? = null,
    @SerialName("tvdb_id")
    val tvdbId: Int? = null,
    @SerialName("imdb_id")
    val imdbId: String? = null,
)

data class ResolvedArtwork(
    val ids: CanonicalIds,
    val posterUrl: String?,
    val backdropUrl: String?,
    val logoUrl: String?,
    val fromCache: Boolean = false,
)
