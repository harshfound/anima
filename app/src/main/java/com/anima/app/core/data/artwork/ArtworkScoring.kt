package com.anima.app.core.data

object ArtworkScoring {
    private const val TMDB_W1280_BASE = "https://image.tmdb.org/t/p/w1280"
    private const val TMDB_W500_BASE = "https://image.tmdb.org/t/p/w500"
    private val IMDB_REGEX = Regex("^tt\\d+$", RegexOption.IGNORE_CASE)

    fun metahubBackdropUrl(imdbId: String?): String? =
        imdbId?.trim()?.takeIf { IMDB_REGEX.matches(it) }?.let {
            "https://images.metahub.space/background/medium/$it/img"
        }

    fun metahubLogoUrl(imdbId: String?): String? =
        imdbId?.trim()?.takeIf { IMDB_REGEX.matches(it) }?.let {
            "https://images.metahub.space/logo/medium/$it/img"
        }

    fun metahubPosterUrl(imdbId: String?): String? =
        imdbId?.trim()?.takeIf { IMDB_REGEX.matches(it) }?.let {
            "https://images.metahub.space/poster/medium/$it/img"
        }

    fun selectBestBackdrop(
        tmdbBackdrops: List<TmdbImageAsset>,
        metahubBackdropUrl: String?,
        anilistBanner: String?,
    ): String? {
        val bestTmdb = tmdbBackdrops
            .asSequence()
            .filter { it.filePath.isNotBlank() && !it.filePath.endsWith(".svg", ignoreCase = true) }
            .maxByOrNull { asset ->
                val langScore = when {
                    asset.iso6391.isNullOrBlank() -> 1_000.0
                    asset.iso6391.equals("en", ignoreCase = true) -> 300.0
                    else -> 0.0
                }
                val resBonus = if (asset.width >= 1280) 50.0 else 0.0
                langScore + resBonus + (asset.voteAverage * 10.0)
            }
            ?.let { "$TMDB_W1280_BASE${it.filePath}" }

        return bestTmdb
            ?: metahubBackdropUrl?.takeIf { it.isNotBlank() }
            ?: anilistBanner?.takeIf { it.isNotBlank() }
    }

    fun selectBestLogo(
        tmdbLogos: List<TmdbImageAsset>,
        metahubLogoUrl: String?,
        existingLogoUrl: String? = null,
    ): String? {
        val bestTmdb = tmdbLogos
            .asSequence()
            .filter { it.filePath.isNotBlank() && !it.filePath.endsWith(".svg", ignoreCase = true) }
            .maxByOrNull { asset ->
                val langScore = when {
                    asset.iso6391.equals("en", ignoreCase = true) -> 1_000.0
                    asset.iso6391.isNullOrBlank() -> 400.0
                    else -> 0.0
                }
                langScore + (asset.voteAverage * 10.0)
            }
            ?.let { "$TMDB_W500_BASE${it.filePath}" }

        return bestTmdb
            ?: metahubLogoUrl?.takeIf { it.isNotBlank() }
            ?: existingLogoUrl?.takeIf { it.isNotBlank() }
    }

    fun selectBestPoster(
        tmdbPosters: List<TmdbImageAsset>,
        metahubPosterUrl: String?,
        anilistPoster: String?,
    ): String? {
        val bestTmdb = tmdbPosters
            .asSequence()
            .filter { it.filePath.isNotBlank() && !it.filePath.endsWith(".svg", ignoreCase = true) }
            .maxByOrNull { asset ->
                val langScore = when {
                    asset.iso6391.equals("en", ignoreCase = true) -> 1_000.0
                    asset.iso6391.isNullOrBlank() -> 950.0
                    else -> 0.0
                }
                langScore + (asset.voteAverage * 10.0)
            }
            ?.let { "$TMDB_W500_BASE${it.filePath}" }

        return bestTmdb
            ?: metahubPosterUrl?.takeIf { it.isNotBlank() }
            ?: anilistPoster?.takeIf { it.isNotBlank() }
    }
}
