package com.anima.app.feature

import com.anima.app.core.data.WatchlistEntity
import com.anima.app.navigation.AnimaRoute
import com.anima.app.core.model.AnimeFormat
import com.anima.app.core.model.AudioCategory
import com.anima.app.core.common.DateFormatters
import com.anima.app.feature.library.LibraryTab
import com.anima.app.feature.library.toAnimeCard
import com.anima.app.feature.explore.ExploreFilterState
import com.anima.app.feature.schedule.ScheduleCalendar
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AnimaFeatureLogicTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `AnimaRoute Details and Player roundtrip through kotlinx serialization`() {
        val details = AnimaRoute.Details(animeId = "anilist:154587", sharedKeyPrefix = "trending")
        val encodedDetails = json.encodeToString(AnimaRoute.serializer(), details)
        assertEquals(details, json.decodeFromString(AnimaRoute.serializer(), encodedDetails))

        val route = AnimaRoute.Player(
            animeId = "anilist:21",
            episodeNumber = 12,
            episodeId = "ep-12",
            category = AudioCategory.DUB,
            resumePositionMs = 45_000L,
        )
        val encoded = json.encodeToString(AnimaRoute.serializer(), route)
        val decoded = json.decodeFromString(AnimaRoute.serializer(), encoded)
        assertEquals(route, decoded)
    }

    @Test
    fun `ScheduleCalendar and DateFormatters format schedule countdown and build 7-day tabs`() {
        val days = ScheduleCalendar.buildWeekDays(nowMs = 1_700_000_000_000L)
        assertEquals(7, days.size)
        assertEquals("Today", days.first().shortLabel)
        assertTrue(days.all { it.endEpochSec > it.startEpochSec })

        assertEquals("Aired", DateFormatters.formatScheduleCountdown(1000L, 1000L))
        assertEquals("in 2h 5m", DateFormatters.formatScheduleCountdown(1000L + 7_500L, 1000L))
        assertEquals("in 1d 2h", DateFormatters.formatScheduleCountdown(1000L + 93_600L, 1000L))
    }

    @Test
    fun `ExploreFilterState counts active filters accurately`() {
        val empty = ExploreFilterState()
        assertEquals(0, empty.activeFilterCount)

        val active = ExploreFilterState(
            query = "Frieren",
            genre = "Fantasy",
            year = 2023,
            format = AnimeFormat.TV,
        )
        assertEquals(3, active.activeFilterCount)
    }

    @Test
    fun `WatchlistEntity maps cleanly to AnimeCard`() {
        val entity = WatchlistEntity(
            primaryId = "anilist:154587",
            anilistId = 154587,
            title = "Frieren: Beyond Journey's End",
            posterUrl = "https://example.com/poster.jpg",
            format = "TV",
            status = "WATCHING",
            totalEpisodes = 28,
            ratingScore = 91.0,
            updatedAtEpochMs = 2000L,
        )
        val card = entity.toAnimeCard()
        assertEquals("anilist:154587", card.id)
        assertEquals(154587, card.ids.anilist)
        assertEquals("Frieren: Beyond Journey's End", card.displayTitle)
        assertEquals(AnimeFormat.TV, card.format)
        assertEquals(28, card.episodeCount)
        assertEquals(91.0, card.score ?: 0.0, 0.001)
        assertTrue(LibraryTab.entries.any { it == LibraryTab.WATCHLIST })
        assertTrue(LibraryTab.entries.any { it == LibraryTab.DOWNLOADS })
        assertTrue(LibraryTab.entries.any { it == LibraryTab.HISTORY })
    }

    @Test
    fun `ScheduleCalendar builds 14-day schedule horizon`() {
        val anchorMs = DateFormatters.todayStartEpochMs(1_700_000_000_000L) - 86_400_000L
        val days = ScheduleCalendar.buildScheduleDays(
            anchorStartMs = anchorMs,
            dayCount = 14,
            nowMs = 1_700_000_000_000L,
        )
        assertEquals(14, days.size)
        assertEquals("Yest", days[0].shortLabel)
        assertEquals("Today", days[1].shortLabel)
        assertTrue(days[1].isToday)
        assertEquals("Tmrw", days[2].shortLabel)
        assertTrue(days.all { it.dayOfMonth.isNotBlank() && it.monthShort.isNotBlank() })
    }
}
