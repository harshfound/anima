package com.anima.app.core.data

import com.anima.app.core.model.AnimeFormat
import com.anima.app.core.model.CanonicalIds
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HdArtworkResolverTest {

    @Test
    fun backdropScoringPrefersTextlessHighVotedTmdbOverTaggedAndFallbacks() {
        val assets = listOf(
            TmdbImageAsset(filePath = "/tagged.jpg", iso6391 = "en", voteAverage = 9.9),
            TmdbImageAsset(filePath = "/textless_low.jpg", iso6391 = null, voteAverage = 5.1),
            TmdbImageAsset(filePath = "/textless_best.jpg", iso6391 = "", voteAverage = 8.7),
            TmdbImageAsset(filePath = "/vector.svg", iso6391 = null, voteAverage = 10.0),
        )

        val picked = ArtworkScoring.selectBestBackdrop(
            tmdbBackdrops = assets,
            metahubBackdropUrl = "https://images.metahub.space/background/medium/tt1234567/img",
            anilistBanner = "https://s4.anilist.co/banner.jpg",
        )

        assertEquals("https://image.tmdb.org/t/p/w1280/textless_best.jpg", picked)
    }

    @Test
    fun logoScoringSkipsSvgAndPrefersEnglishPngThenMetahub() {
        val svgAndJaOnly = listOf(
            TmdbImageAsset(filePath = "/logo.svg", iso6391 = "en", voteAverage = 10.0),
            TmdbImageAsset(filePath = "/ja.png", iso6391 = "ja", voteAverage = 8.0),
        )
        assertEquals(
            "https://image.tmdb.org/t/p/w500/ja.png",
            ArtworkScoring.selectBestLogo(svgAndJaOnly, metahubLogoUrl = null, existingLogoUrl = null),
        )

        val enAndJa = svgAndJaOnly + TmdbImageAsset(filePath = "/en_clear.png", iso6391 = "en", voteAverage = 7.5)
        assertEquals(
            "https://image.tmdb.org/t/p/w500/en_clear.png",
            ArtworkScoring.selectBestLogo(enAndJa, metahubLogoUrl = "https://metahub/logo", existingLogoUrl = null),
        )

        assertEquals(
            "https://metahub/logo",
            ArtworkScoring.selectBestLogo(emptyList(), metahubLogoUrl = "https://metahub/logo", existingLogoUrl = null),
        )
    }

    @Test
    fun posterScoringPrefersEnglishOrTextlessThenMetahubThenAniList() {
        val posters = listOf(
            TmdbImageAsset(filePath = "/ja_high.jpg", iso6391 = "ja", voteAverage = 9.5),
            TmdbImageAsset(filePath = "/en_best.jpg", iso6391 = "en", voteAverage = 8.2),
            TmdbImageAsset(filePath = "/textless_mid.jpg", iso6391 = null, voteAverage = 7.9),
        )

        assertEquals(
            "https://image.tmdb.org/t/p/w500/en_best.jpg",
            ArtworkScoring.selectBestPoster(posters, metahubPosterUrl = "https://metahub/p", anilistPoster = "https://anilist/p"),
        )
        assertEquals(
            "https://metahub/p",
            ArtworkScoring.selectBestPoster(emptyList(), metahubPosterUrl = "https://metahub/p", anilistPoster = "https://anilist/p"),
        )
        assertEquals(
            "https://anilist/p",
            ArtworkScoring.selectBestPoster(emptyList(), metahubPosterUrl = null, anilistPoster = "https://anilist/p"),
        )
    }

    @Test
    fun resolveDegradesGracefullyWithoutTmdbKeyAndProbesMetahubAndUses7DayCache() = runTest {
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.startsWith("/mappings?anilist_id=1535") -> MockResponse().setResponseCode(200).setBody(
                        """{"mappings":{"anilist_id":1535,"mal_id":1535,"kitsu_id":1376,"themoviedb_id":13916,"imdb_id":"tt0877057"}}""",
                    )
                    request.method == "HEAD" && path.contains("/background/medium/tt0877057/img") ->
                        MockResponse().setResponseCode(200)
                    request.method == "HEAD" && path.contains("/logo/medium/tt0877057/img") ->
                        MockResponse().setResponseCode(200)
                    request.method == "HEAD" && path.contains("/poster/medium/tt0877057/img") ->
                        MockResponse().setResponseCode(404)
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        server.start()
        try {
            val baseUrl = server.url("").toString().trimEnd('/')
            val cacheDao = FakeArtworkCacheDao()
            var nowMs = 1_000_000L

            val resolver = HdArtworkResolver(
                artworkCacheDao = cacheDao,
                baseOkHttpClient = OkHttpClient(),
                userTmdbKeyProvider = { "" },
                builtInTmdbKey = "",
                clockMs = { nowMs },
                aniZipBaseUrl = baseUrl,
                tmdbBaseUrl = baseUrl,
                metahubBaseUrl = baseUrl,
            )

            val first = resolver.resolve(
                ids = CanonicalIds(primary = "anilist:1535", anilist = 1535),
                format = AnimeFormat.TV,
                existingPoster = "https://s4.anilist.co/deathnote.jpg",
                existingBanner = "https://s4.anilist.co/deathnote_banner.jpg",
            )!!

            assertFalse(first.fromCache)
            assertEquals("tt0877057", first.ids.imdb)
            assertEquals(13916, first.ids.tmdb)
            assertEquals("$baseUrl/background/medium/tt0877057/img", first.backdropUrl)
            assertEquals("$baseUrl/logo/medium/tt0877057/img", first.logoUrl)
            // Metahub poster returned 404, so AniList fallback poster is preserved safely
            assertEquals("https://s4.anilist.co/deathnote.jpg", first.posterUrl)

            val requestsAfterFirst = server.requestCount
            nowMs += 3L * 24L * 60L * 60L * 1000L // +3 days (< 7 day TTL)

            val second = resolver.resolve(
                ids = CanonicalIds(primary = "anilist:1535", anilist = 1535),
                format = AnimeFormat.TV,
                existingPoster = "https://s4.anilist.co/deathnote.jpg",
            )!!

            assertTrue(second.fromCache)
            assertEquals(requestsAfterFirst, server.requestCount)
            assertEquals(first.logoUrl, second.logoUrl)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun resolveWithTmdbKeyUsesTmdbW1280AndW500Assets() = runTest {
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.startsWith("/tv/13916/images") -> {
                        assertEquals("Bearer eyJhbGciOiJIUzI1NiJ9.dummy_v4_token_value_over_48_chars_1234567890", request.getHeader("Authorization"))
                        MockResponse().setResponseCode(200).setBody(
                            """
                            {
                              "backdrops": [
                                {"file_path": "/tagged_bg.jpg", "iso_639_1": "en", "vote_average": 9.8},
                                {"file_path": "/clean_bg.jpg", "iso_639_1": null, "vote_average": 8.1}
                              ],
                              "logos": [
                                {"file_path": "/logo.svg", "iso_639_1": "en", "vote_average": 9.9},
                                {"file_path": "/logo_en.png", "iso_639_1": "en", "vote_average": 8.4}
                              ],
                              "posters": [
                                {"file_path": "/poster_en.jpg", "iso_639_1": "en", "vote_average": 7.7}
                              ]
                            }
                            """.trimIndent(),
                        )
                    }
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        server.start()
        try {
            val baseUrl = server.url("").toString().trimEnd('/')
            val resolver = HdArtworkResolver(
                artworkCacheDao = FakeArtworkCacheDao(),
                baseOkHttpClient = OkHttpClient(),
                userTmdbKeyProvider = { "eyJhbGciOiJIUzI1NiJ9.dummy_v4_token_value_over_48_chars_1234567890" },
                aniZipBaseUrl = baseUrl,
                tmdbBaseUrl = baseUrl,
                metahubBaseUrl = baseUrl,
            )

            val resolved = resolver.resolve(
                ids = CanonicalIds(primary = "anilist:1535", anilist = 1535, kitsu = 1376, tmdb = 13916, imdb = "tt0877057"),
                format = AnimeFormat.TV,
            )!!

            assertEquals("https://image.tmdb.org/t/p/w1280/clean_bg.jpg", resolved.backdropUrl)
            assertEquals("https://image.tmdb.org/t/p/w500/logo_en.png", resolved.logoUrl)
            assertEquals("https://image.tmdb.org/t/p/w500/poster_en.jpg", resolved.posterUrl)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun resolveSwallowsAllErrorsSafelyWhenServerDown() = runTest {
        val resolver = HdArtworkResolver(
            artworkCacheDao = FakeArtworkCacheDao(),
            baseOkHttpClient = OkHttpClient(),
            userTmdbKeyProvider = { "" },
            aniZipBaseUrl = "http://127.0.0.1:1",
            tmdbBaseUrl = "http://127.0.0.1:1",
            metahubBaseUrl = "http://127.0.0.1:1",
        )
        val res = resolver.resolve(
            ids = CanonicalIds(primary = "anilist:999999", anilist = 999999),
            existingPoster = "https://fallback.jpg",
        )!!
        assertEquals("https://fallback.jpg", res.posterUrl)
        assertNull(res.logoUrl)
    }

    @Test
    fun resolveFallsBackToRangeGetWhenHeadReturns405AndRetriesMissingLogoAfter2Hours() = runTest {
        var logoAvailable = false
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.startsWith("/mappings?anilist_id=1535") -> MockResponse().setResponseCode(200).setBody(
                        """{"mappings":{"anilist_id":1535,"imdb_id":"tt0877057"}}""",
                    )
                    path.contains("/logo/medium/tt0877057/img") -> when {
                        !logoAvailable -> MockResponse().setResponseCode(404)
                        request.method == "HEAD" -> MockResponse().setResponseCode(405)
                        request.getHeader("Range") == "bytes=0-0" ->
                            MockResponse().setResponseCode(206).addHeader("Content-Type", "image/png")
                        else -> MockResponse().setResponseCode(404)
                    }
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        server.start()
        try {
            val baseUrl = server.url("").toString().trimEnd('/')
            val cacheDao = FakeArtworkCacheDao()
            var nowMs = 1_000_000L
            val resolver = HdArtworkResolver(
                artworkCacheDao = cacheDao,
                baseOkHttpClient = OkHttpClient(),
                userTmdbKeyProvider = { "" },
                builtInTmdbKey = "",
                clockMs = { nowMs },
                aniZipBaseUrl = baseUrl,
                tmdbBaseUrl = baseUrl,
                metahubBaseUrl = baseUrl,
            )

            val first = resolver.resolve(
                ids = CanonicalIds(primary = "anilist:1535", anilist = 1535),
                format = AnimeFormat.TV,
            )!!
            assertNull(first.logoUrl)

            // Retry after 2h10m should re-probe and recover via GET Range=0-0 on HEAD 405
            logoAvailable = true
            nowMs += 130L * 60L * 1000L
            val recovered = resolver.resolve(
                ids = CanonicalIds(primary = "anilist:1535", anilist = 1535),
                format = AnimeFormat.TV,
            )!!
            assertEquals("$baseUrl/logo/medium/tt0877057/img", recovered.logoUrl)
            assertFalse(recovered.fromCache)
        } finally {
            server.shutdown()
        }
    }
}
