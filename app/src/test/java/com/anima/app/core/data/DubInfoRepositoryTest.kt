package com.anima.app.core.data

import com.anima.app.core.model.AnimeStatus
import com.anima.app.core.model.CanonicalIds
import com.anima.app.core.model.DubCatalogSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DubInfoRepositoryTest {

    @Test
    fun parsesMalDubsJsonIncludingDubbedAndIncompleteSafely() {
        val sample = """{"dubbed":[1,20,16498],"incomplete":[21,"52991","bad"]}"""
        val set = DubInfoParser.parseMalDubsJson(sample)

        assertEquals(setOf(1, 20, 16498, 21, 52991), set)
        assertTrue(DubInfoParser.parseMalDubsJson("not json {{{").isEmpty())
        assertTrue(DubInfoParser.parseMalDubsJson("").isEmpty())
    }

    @Test
    fun parsesAniScheduleFeedAndScheduleIgnoringUnairedEntries() {
        val feedJson = """
            [
              {"id": 140842, "idMal": 50250, "episode": {"aired": 8}},
              {"id": 140842, "idMal": 50250, "episode": {"aired": 10}},
              {"id": 999, "episode": {"aired": 4}}
            ]
        """.trimIndent()
        val schedJson = """
            [
              {"episodeNumber": 11, "unaired": false, "media": {"media": {"id": 140842, "idMal": 50250}}},
              {"episodeNumber": 12, "unaired": true, "media": {"media": {"id": 140842, "idMal": 50250}}},
              {"episodeNumber": 3, "unaired": true, "media": {"media": {"id": 777, "idMal": 777}}}
            ]
        """.trimIndent()

        val feedIdx = DubInfoParser.parseAniScheduleEpisodeFeedJson(feedJson)
        val schedIdx = DubInfoParser.parseAniScheduleScheduleJson(schedJson)
        val merged = DubInfoParser.mergeAniScheduleIndices(feedIdx, schedIdx)

        assertEquals(11, merged.latestByAnilistId[140842])
        assertEquals(11, merged.latestByMalId[50250])
        assertEquals(4, merged.latestByAnilistId[999])
        assertFalse(777 in merged.latestByAnilistId)
    }

    @Test
    fun evaluatesFinishedVsReleasingDubCutoffAndDisableToggle() {
        val snapshot = DubCatalogSnapshot(
            enabled = true,
            dubbedMalIds = setOf(16498, 50250),
            scheduleLatestDubByAnilistId = mapOf(140842 to 11),
            scheduleLatestDubByMalId = mapOf(50250 to 11),
        )
        val ongoingIds = CanonicalIds(primary = "anilist:140842", anilist = 140842, mal = 50250)
        val finishedIds = CanonicalIds(primary = "anilist:16498", anilist = 16498, mal = 16498)
        val subOnlyIds = CanonicalIds(primary = "anilist:888", anilist = 888, mal = 888)

        // FINISHED anime uses O(1) MAL-Dubs HashSet
        assertTrue(DubInfoParser.evaluateEpisodeDubAvailable(snapshot, finishedIds, AnimeStatus.FINISHED, 1))
        assertTrue(DubInfoParser.evaluateEpisodeDubAvailable(snapshot, finishedIds, AnimeStatus.FINISHED, 25))
        assertFalse(DubInfoParser.evaluateEpisodeDubAvailable(snapshot, subOnlyIds, AnimeStatus.FINISHED, 1))

        // RELEASING ongoing show with 2-week dub gap only marks <= latestDubEpisode (11)
        assertTrue(DubInfoParser.evaluateEpisodeDubAvailable(snapshot, ongoingIds, AnimeStatus.RELEASING, 1))
        assertTrue(DubInfoParser.evaluateEpisodeDubAvailable(snapshot, ongoingIds, AnimeStatus.RELEASING, 11))
        assertFalse(DubInfoParser.evaluateEpisodeDubAvailable(snapshot, ongoingIds, AnimeStatus.RELEASING, 12))
        assertFalse(DubInfoParser.evaluateEpisodeDubAvailable(snapshot, ongoingIds, AnimeStatus.RELEASING, 13))

        // Toggle OFF disables all dub badges immediately
        val disabledSnapshot = snapshot.copy(enabled = false)
        assertFalse(DubInfoParser.evaluateEpisodeDubAvailable(disabledSnapshot, finishedIds, AnimeStatus.FINISHED, 1))
        assertFalse(DubInfoParser.evaluateEpisodeDubAvailable(disabledSnapshot, ongoingIds, AnimeStatus.RELEASING, 1))
    }
}
