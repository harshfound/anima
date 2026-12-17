package com.anima.app.core.data

import com.anima.app.core.model.AiringCountdown
import com.anima.app.core.model.AnimeFormat
import com.anima.app.core.model.AnimeMeta
import com.anima.app.core.model.AnimeStatus
import com.anima.app.core.model.CanonicalIds
import com.anima.app.core.model.EpisodeExternalIds
import com.anima.app.core.model.EpisodeGuide
import com.anima.app.core.model.EpisodeKind
import com.anima.app.core.model.EpisodeMeta
import com.anima.app.core.model.FillerStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EpisodeGuideMergerTest {

    private val merger = EpisodeGuideMerger()

    @Test
    fun chunkingBuildsFiftyEpisodeRangeChips() {
        val ids = CanonicalIds(primary = "anilist:21", anilist = 21, mal = 21)
        val episodes = (1..125).map { epNum ->
            EpisodeMeta(
                id = "anilist:21:ep:$epNum",
                number = epNum,
                absoluteNumber = epNum,
                title = "Episode $epNum",
                durationSeconds = 1440,
            )
        }
        val baseGuide = EpisodeGuide(
            animeId = ids.primary,
            ids = ids,
            totalRegular = episodes.size,
            episodes = episodes,
        )

        val result = merger.merge(ids = ids, baseGuide = baseGuide)

        assertEquals(125, result.totalRegular)
        assertEquals(3, result.ranges.size)
        assertEquals("1–50", result.ranges[0].label)
        assertEquals(50, result.ranges[0].count)
        assertEquals("51–100", result.ranges[1].label)
        assertEquals(50, result.ranges[1].count)
        assertEquals("101–125", result.ranges[2].label)
        assertEquals(25, result.ranges[2].count)
        assertEquals(51, result.episodesInRange(1).first().number)
        assertEquals(125, result.episodesInRange(2).last().number)
    }

    @Test
    fun additiveAnimeFillerOverlayPreservesAniZipTitlesAndThumbnails() {
        val ids = CanonicalIds(primary = "anilist:20", anilist = 20, mal = 20)
        val anizipGuide = EpisodeGuide(
            animeId = ids.primary,
            ids = ids,
            totalRegular = 3,
            episodes = listOf(
                EpisodeMeta(
                    id = "anilist:20:ep:1",
                    number = 1,
                    absoluteNumber = 1,
                    title = "Enter: Naruto Uzumaki!",
                    synopsis = "AniZip synopsis 1",
                    thumbnail = "https://img.anizip/ep1.jpg",
                    airDate = "2002-10-03",
                    durationSeconds = 1400,
                    rating = 84.0,
                    externalIds = EpisodeExternalIds(tvdb = 101, anidb = 201),
                ),
                EpisodeMeta(
                    id = "anilist:20:ep:26",
                    number = 26,
                    absoluteNumber = 26,
                    title = "Special Report: Live from the Forest of Death!",
                    synopsis = "AniZip synopsis 26",
                    thumbnail = "https://img.anizip/ep26.jpg",
                    durationSeconds = 1400,
                ),
                EpisodeMeta(
                    id = "anilist:20:ep:99",
                    number = 99,
                    absoluteNumber = 99,
                    title = "The Hidden Leaf Tea Party",
                    synopsis = "AniZip synopsis 99",
                    thumbnail = "https://img.anizip/ep99.jpg",
                    durationSeconds = 1400,
                ),
            ),
        )

        val fillerOverlay = EpisodeGuide(
            animeId = ids.primary,
            ids = ids,
            totalRegular = 3,
            episodes = listOf(
                EpisodeMeta(
                    id = "filler:1",
                    number = 1,
                    title = "WRONG FILLER TITLE THAT MUST NOT OVERWRITE",
                    synopsis = "WRONG SYNOPSIS",
                    thumbnail = "https://wrong.example/thumb.jpg",
                    fillerStatus = FillerStatus.CANON,
                ),
                EpisodeMeta(
                    id = "filler:26",
                    number = 26,
                    title = "Recap filler name",
                    isRecap = true,
                    fillerStatus = FillerStatus.RECAP,
                ),
                EpisodeMeta(
                    id = "filler:99",
                    number = 99,
                    title = "Filler 99",
                    isFiller = true,
                    fillerStatus = FillerStatus.FILLER,
                ),
            ),
        )

        val merged = merger.merge(ids = ids, baseGuide = anizipGuide, fillerGuide = fillerOverlay)

        assertEquals(3, merged.regularEpisodes.size)
        val ep1 = merged.regularEpisodes[0]
        assertEquals("Enter: Naruto Uzumaki!", ep1.title)
        assertEquals("AniZip synopsis 1", ep1.synopsis)
        assertEquals("https://img.anizip/ep1.jpg", ep1.thumbnail)
        assertEquals(FillerStatus.CANON, ep1.fillerStatus)
        assertFalse(ep1.isFiller)
        assertEquals(101, ep1.externalIds?.tvdb)

        val ep26 = merged.regularEpisodes[1]
        assertEquals("Special Report: Live from the Forest of Death!", ep26.title)
        assertEquals("https://img.anizip/ep26.jpg", ep26.thumbnail)
        assertTrue(ep26.isRecap)
        assertEquals(FillerStatus.RECAP, ep26.fillerStatus)

        val ep99 = merged.regularEpisodes[2]
        assertEquals("The Hidden Leaf Tea Party", ep99.title)
        assertEquals("https://img.anizip/ep99.jpg", ep99.thumbnail)
        assertTrue(ep99.isFiller)
        assertEquals(FillerStatus.FILLER, ep99.fillerStatus)
    }

    @Test
    fun joinsWatchHistoryProgressAndSynthesizesMovieFallback() {
        val seriesIds = CanonicalIds(primary = "anilist:154587", anilist = 154587, mal = 52991)
        val baseGuide = EpisodeGuide(
            animeId = seriesIds.primary,
            ids = seriesIds,
            totalRegular = 4,
            episodes = (1..4).map { num ->
                EpisodeMeta(id = "ep:$num", number = num, title = "Episode $num")
            },
        )
        val history = WatchHistoryEntity(
            primaryId = seriesIds.primary,
            anilistId = 154587,
            malId = 52991,
            title = "Frieren",
            episodeNumber = 2,
            positionMs = 600_000L,
            durationMs = 1_200_000L,
            completed = false,
            updatedAtEpochMs = 10_000L,
        )

        val mergedSeries = merger.merge(ids = seriesIds, baseGuide = baseGuide, watchHistory = history)
        assertTrue(mergedSeries.regularEpisodes[0].isWatched)
        assertTrue(mergedSeries.regularEpisodes[1].isInProgress)
        assertEquals(0.5f, mergedSeries.regularEpisodes[1].progressFraction, 0.01f)
        assertFalse(mergedSeries.regularEpisodes[2].isWatched)
        assertEquals(2, mergedSeries.resumeEpisodeNumber)
        assertEquals(600_000L, mergedSeries.resumePositionMs)

        val movieIds = CanonicalIds(primary = "anilist:999", anilist = 999)
        val movieMeta = AnimeMeta(
            id = movieIds.primary,
            ids = movieIds,
            title = "Your Name.",
            format = AnimeFormat.MOVIE,
            banner = "https://img.example/banner.jpg",
            durationMinutes = 106,
        )
        val mergedMovie = merger.merge(ids = movieIds, baseGuide = null, meta = movieMeta)
        assertEquals(1, mergedMovie.regularEpisodes.size)
        assertEquals(EpisodeKind.MOVIE, mergedMovie.regularEpisodes.first().kind)
        assertEquals("Your Name.", mergedMovie.regularEpisodes.first().title)
        assertEquals(6360, mergedMovie.regularEpisodes.first().durationSeconds)
    }

    @Test
    fun storyArcGroupingPreservesNamedTmdbArcs() {
        val ids = CanonicalIds(primary = "anilist:21", anilist = 21, mal = 21)
        val episodes = listOf(
            EpisodeMeta(id = "ep:1", number = 1, seasonNumber = 1, seasonName = "East Blue", title = "I'm Luffy!"),
            EpisodeMeta(id = "ep:2", number = 2, seasonNumber = 1, seasonName = "East Blue", title = "Enter the Great Swordsman!"),
            EpisodeMeta(id = "ep:62", number = 62, seasonNumber = 2, seasonName = "Entering into the Grand Line", title = "The First Line of Defense?"),
            EpisodeMeta(id = "ep:1089", number = 1089, seasonNumber = 22, seasonName = "Egghead", title = "Entering a New Chapter!"),
            EpisodeMeta(id = "ep:1090", number = 1090, seasonNumber = 22, seasonName = "Egghead", title = "A New Island!"),
        )
        val baseGuide = EpisodeGuide(
            animeId = ids.primary,
            ids = ids,
            totalRegular = episodes.size,
            episodes = episodes,
        )

        val result = merger.merge(ids = ids, baseGuide = baseGuide)

        assertEquals(3, result.ranges.size)
        assertEquals("East Blue (1–2)", result.ranges[0].label)
        assertEquals(2, result.ranges[0].count)
        assertEquals("Entering into the Grand Line (62)", result.ranges[1].label)
        assertEquals(1, result.ranges[1].count)
        assertEquals("Egghead (1089–1090)", result.ranges[2].label)
        assertEquals(2, result.ranges[2].count)
        assertEquals("Egghead", result.episodesInRange(2).first().seasonName)
    }

    @Test
    fun releasingAndFutureEpisodesAreMarkedUnreleasedWithCountdown() {
        val ids = CanonicalIds(primary = "anilist:999", anilist = 999)
        val nowMs = 1_700_000_000_000L
        val releasingMeta = AnimeMeta(
            id = ids.primary,
            ids = ids,
            title = "Weekly Show",
            status = AnimeStatus.RELEASING,
            nextAiring = AiringCountdown(
                episode = 5,
                airingAtUnix = (nowMs / 1000L) + 86_400L * 2L + 3_600L * 3L,
                timeUntilAiringSeconds = 86_400L * 2L + 3_600L * 3L,
            ),
        )
        val guide = EpisodeGuide(
            animeId = ids.primary,
            ids = ids,
            episodes = listOf(
                EpisodeMeta(id = "ep:4", number = 4, title = "Aired", airDate = "2023-11-01"),
                EpisodeMeta(id = "ep:5", number = 5, title = "Next Week", airDate = "2023-11-16"),
                EpisodeMeta(id = "ep:6", number = 6, title = "Two Weeks", airDateUtc = "2099-01-01T00:00:00Z"),
            ),
        )

        val result = merger.merge(
            ids = ids,
            baseGuide = guide,
            meta = releasingMeta,
            nowEpochMs = nowMs,
        )

        val ep4 = result.regularEpisodes.first { it.number == 4 }
        val ep5 = result.regularEpisodes.first { it.number == 5 }
        val ep6 = result.regularEpisodes.first { it.number == 6 }

        assertTrue(ep4.isReleased)
        assertFalse(ep5.isReleased)
        assertEquals("Airs in 2d 3h", ep5.releaseNote)
        assertFalse(ep6.isReleased)
        assertEquals("Airs Jan 1", ep6.releaseNote)
    }
}
