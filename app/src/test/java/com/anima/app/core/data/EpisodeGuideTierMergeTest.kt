package com.anima.app.core.data

import com.anima.app.core.model.AiringCountdown
import com.anima.app.core.model.AnimeFormat
import com.anima.app.core.model.AnimeMeta
import com.anima.app.core.model.AnimeStatus
import com.anima.app.core.model.CanonicalIds
import com.anima.app.core.model.EpisodeGuide
import com.anima.app.core.model.EpisodeMeta
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EpisodeGuideTierMergeTest {

    private val merger = EpisodeGuideMerger()

    @Test
    fun threeTierMergePreservesAniZipPatchesWithKitsuAndSynthesizesAiringGaps() {
        val ids = CanonicalIds(primary = "anilist:500", anilist = 500, kitsu = 900)
        val anizip = EpisodeGuide(
            animeId = ids.primary,
            ids = ids,
            totalRegular = 2,
            episodes = listOf(
                EpisodeMeta(
                    id = "ep:1",
                    number = 1,
                    title = "AniZip Pilot",
                    synopsis = "Rich AniZip overview",
                    thumbnail = "https://anizip/ep1.jpg",
                    durationSeconds = 1440,
                ),
                EpisodeMeta(
                    id = "ep:2",
                    number = 2,
                    title = "Episode 2", // generic/missing details
                    thumbnail = null,
                    synopsis = null,
                ),
            ),
        )
        val kitsu = EpisodeGuide(
            animeId = ids.primary,
            ids = ids,
            totalRegular = 3,
            episodes = listOf(
                EpisodeMeta(
                    id = "kitsu:1",
                    number = 1,
                    title = "Should Not Overwrite",
                    thumbnail = "https://kitsu/ep1.jpg",
                ),
                EpisodeMeta(
                    id = "kitsu:2",
                    number = 2,
                    title = "Kitsu Real Title",
                    synopsis = "Kitsu overview",
                    thumbnail = "https://kitsu/ep2.jpg",
                    durationSeconds = 1420,
                ),
                EpisodeMeta(
                    id = "kitsu:3",
                    number = 3,
                    title = "Kitsu Ep 3",
                    thumbnail = "https://kitsu/ep3.jpg",
                ),
            ),
        )

        val tiered = CatalogEpisodeHelper.mergeTieredEpisodeGuides(
            primary = anizip,
            secondary = kitsu,
            ids = ids,
        )!!

        assertEquals(3, tiered.episodes.size)
        // Tier 1 stays authoritative
        assertEquals("AniZip Pilot", tiered.episodes[0].title)
        assertEquals("https://anizip/ep1.jpg", tiered.episodes[0].thumbnail)
        // Tier 2 fills blank title/thumb/synopsis on Episode 2 + appends Episode 3
        assertEquals("Kitsu Real Title", tiered.episodes[1].title)
        assertEquals("https://kitsu/ep2.jpg", tiered.episodes[1].thumbnail)
        assertEquals("Kitsu Ep 3", tiered.episodes[2].title)

        // Tier 3 synthesizes Episodes 4..5 for an airing show up to aired episode 5 using Hero Backdrop
        val meta = AnimeMeta(
            id = ids.primary,
            ids = ids,
            title = "Ongoing Anime",
            format = AnimeFormat.TV,
            status = AnimeStatus.RELEASING,
            episodeCount = 12,
            banner = "https://tmdb/hero_backdrop_16_9.jpg",
            poster = "https://tmdb/poster.jpg",
            nextAiring = AiringCountdown(
                episode = 6,
                airingAtUnix = 1_800_000_000L,
                timeUntilAiringSeconds = 3600L,
            ),
        )

        val finalGuide = merger.merge(
            ids = ids,
            baseGuide = tiered,
            meta = meta,
            isEpisodeDubbed = { ep -> ep <= 3 },
        )

        assertEquals(5, finalGuide.regularEpisodes.size)
        assertEquals("Episode 4", finalGuide.regularEpisodes[3].displayTitle)
        assertEquals("https://tmdb/hero_backdrop_16_9.jpg", finalGuide.regularEpisodes[3].thumbnail)
        assertEquals("https://tmdb/hero_backdrop_16_9.jpg", finalGuide.regularEpisodes[4].thumbnail)
        assertTrue(finalGuide.regularEpisodes[2].isDubAvailable)
        assertFalse(finalGuide.regularEpisodes[3].isDubAvailable)
    }
}
