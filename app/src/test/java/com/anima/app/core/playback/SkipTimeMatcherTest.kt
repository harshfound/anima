package com.anima.app.core.playback

import com.anima.app.core.model.SkipKind
import com.anima.app.core.model.SkipMarker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SkipTimeMatcherTest {

    @Test
    fun `mergeSkipMarkers deduplicates overlapping windows and ignores invalid bounds`() {
        val streamSkips = listOf(
            SkipMarker(kind = SkipKind.INTRO, startSeconds = 88.0, endSeconds = 178.0),
            SkipMarker(kind = SkipKind.RECAP, startSeconds = 10.0, endSeconds = 5.0),
            SkipMarker(kind = SkipKind.OUTRO, startSeconds = 1320.0, endSeconds = 1410.0),
        )
        val dedicated = listOf(
            SkipMarker(kind = SkipKind.INTRO, startSeconds = 90.0, endSeconds = 180.0),
            SkipMarker(kind = SkipKind.RECAP, startSeconds = 0.0, endSeconds = 45.0),
        )

        val merged = SkipTimeMatcher.mergeSkipMarkers(streamSkips, dedicated)
        assertEquals(3, merged.size)
        assertEquals(SkipKind.RECAP, merged[0].kind)
        assertEquals(90.0, merged[1].startSeconds, 0.001)
        assertEquals(SkipKind.OUTRO, merged[2].kind)
    }

    @Test
    fun `findActiveSkip and shouldAutoSkip evaluate skip windows correctly`() {
        val intro = SkipMarker(kind = SkipKind.INTRO, startSeconds = 90.0, endSeconds = 180.0)
        val mixedOutro = SkipMarker(kind = SkipKind.MIXED_OUTRO, startSeconds = 1300.0, endSeconds = 1400.0)
        val list = listOf(intro, mixedOutro)

        assertEquals(SkipKind.INTRO, SkipTimeMatcher.findActiveSkip(list, 90_000L)?.kind)
        assertNull(SkipTimeMatcher.findActiveSkip(list, 180_000L))
        assertNull(SkipTimeMatcher.findActiveSkip(list, 120_000L, setOf(SkipKind.INTRO)))

        assertTrue(SkipTimeMatcher.shouldAutoSkip(intro, autoSkipIntro = true, autoSkipOutro = false))
        assertTrue(SkipTimeMatcher.shouldAutoSkip(mixedOutro, autoSkipIntro = false, autoSkipOutro = true))
    }

    @Test
    fun `isEpisodeCompleted marks watched at 85 percent or upon entering outro`() {
        val outro = SkipMarker(kind = SkipKind.OUTRO, startSeconds = 1280.0, endSeconds = 1370.0)
        val intro = SkipMarker(kind = SkipKind.INTRO, startSeconds = 90.0, endSeconds = 180.0)

        assertFalse(SkipTimeMatcher.isEpisodeCompleted(positionMs = 1_000_000L, durationMs = 1_440_000L, activeSkip = intro))
        assertTrue(SkipTimeMatcher.isEpisodeCompleted(positionMs = 1_224_000L, durationMs = 1_440_000L, activeSkip = null)) // 85%
        assertTrue(SkipTimeMatcher.isEpisodeCompleted(positionMs = 1_100_000L, durationMs = 1_440_000L, activeSkip = outro))
    }
}
