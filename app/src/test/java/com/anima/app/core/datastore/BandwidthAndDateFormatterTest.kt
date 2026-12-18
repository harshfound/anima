package com.anima.app.core.datastore

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.longPreferencesKey
import com.anima.app.core.common.DateFormatters
import com.anima.app.core.common.Formatters
import com.anima.app.core.common.cleanSynopsisCopy
import com.anima.app.core.common.sanitizeId
import com.anima.app.core.data.EpisodeReleaseEvaluator
import com.anima.app.core.data.SeedCardCache
import com.anima.app.core.model.AiringCountdown
import com.anima.app.core.model.AnimeCard
import com.anima.app.core.model.AnimeMeta
import com.anima.app.core.model.AnimeStatus
import com.anima.app.core.model.CanonicalIds
import com.anima.app.core.model.EpisodeMeta
import com.anima.app.core.model.FillerStatus
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BandwidthAndDateFormatterTest {

    private class FakeTransportMonitor(
        var wifi: Boolean,
        var validated: Boolean = true,
    ) : NetworkTransportMonitor {
        override fun isCurrentlyUnmeteredWifi(): Boolean = wifi
        override fun hasValidatedInternet(): Boolean = validated
    }

    @Test
    fun `PlaybackBandwidthStore tracks wifi and cellular independently and clamps bounds`() = runBlocking {
        val tempDir = Files.createTempDirectory("anima-bw-test").toFile()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val file = File(tempDir, "bandwidth.preferences_pb")
            val dataStore = PreferenceDataStoreFactory.create(scope = scope) { file }
            val monitor = FakeTransportMonitor(wifi = true)
            val store = PlaybackBandwidthStore(dataStore = dataStore, transportMonitor = monitor, scope = scope)

            assertEquals(8_500_000L, store.readInitialBitrateEstimate())
            store.saveBitrateEstimate(100_000_000L) // clamped to 40 Mbps
            assertEquals(40_000_000L, store.readInitialBitrateEstimate())

            monitor.wifi = false
            assertEquals(4_000_000L, store.readInitialBitrateEstimate())
            store.saveBitrateEstimate(120_000L) // clamped to 600 Kbps
            assertEquals(600_000L, store.readInitialBitrateEstimate())

            val wifiKey = longPreferencesKey("bitrate_wifi_bps")
            val cellularKey = longPreferencesKey("bitrate_cellular_bps")
            withTimeout(2_000L) {
                dataStore.data.first { prefs ->
                    prefs[wifiKey] == 40_000_000L && prefs[cellularKey] == 600_000L
                }
            }

            // Hydrate a second store instance against the same DataStore to verify persistence.
            val reloaded = PlaybackBandwidthStore(dataStore = dataStore, transportMonitor = monitor, scope = scope)
            withTimeout(2_000L) {
                while (reloaded.readInitialBitrateEstimate() != 600_000L) {
                    yield()
                }
                monitor.wifi = true
                while (reloaded.readInitialBitrateEstimate() != 40_000_000L) {
                    yield()
                }
            }
            assertEquals(40_000_000L, reloaded.readInitialBitrateEstimate())
        } finally {
            scope.cancel()
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `DateFormatters parses UTC ISO formats and formats countdowns deterministically`() {
        val msZ = DateFormatters.parseIsoUtcEpochMs("2025-10-05T14:30:00Z")
        val msMillis = DateFormatters.parseIsoUtcEpochMs("2025-10-05T14:30:00.123Z")
        val msDayOnly = DateFormatters.parseIsoUtcEpochMs("2025-10-05")
        assertNotNull(msZ)
        assertNotNull(msMillis)
        assertNotNull(msDayOnly)
        assertNull(DateFormatters.parseIsoUtcEpochMs("   "))
        assertNull(DateFormatters.parseIsoUtcEpochMs("not-a-date"))

        assertEquals("Oct 5", DateFormatters.formatUtcMonthDay(msZ!!))
        assertNull(DateFormatters.formatAiringCountdown(0L))
        assertEquals("Airs in 1m", DateFormatters.formatAiringCountdown(25L))
        assertEquals("Airs in 2h 5m", DateFormatters.formatAiringCountdown(7_500L))
        assertEquals("Airs in 1d 2h", DateFormatters.formatAiringCountdown(93_600L))
    }

    @Test
    fun `EpisodeReleaseEvaluator detects upcoming airing episodes and resolves filler priority`() {
        val nowMs = 1_750_000_000_000L
        val nowSec = nowMs / 1000L
        val meta = AnimeMeta(
            id = "anilist:100",
            title = "Test Anime",
            status = AnimeStatus.RELEASING,
            nextAiring = AiringCountdown(
                episode = 12,
                airingAtUnix = nowSec + 3_720L,
                timeUntilAiringSeconds = 3_720L,
            ),
        )
        val released = EpisodeReleaseEvaluator.computeReleaseStatus(
            base = EpisodeMeta(id = "ep11", number = 11),
            meta = meta,
            nowEpochMs = nowMs,
        )
        assertTrue(released.first)
        assertNull(released.second)

        val upcoming = EpisodeReleaseEvaluator.computeReleaseStatus(
            base = EpisodeMeta(id = "ep12", number = 12),
            meta = meta,
            nowEpochMs = nowMs,
        )
        assertFalse(upcoming.first)
        assertEquals("Airs in 1h 2m", upcoming.second)

        val baseEp = EpisodeMeta(id = "ep5", number = 5, isFiller = false, fillerStatus = FillerStatus.CANON)
        val overlayFiller = EpisodeMeta(id = "ep5", number = 5, isFiller = true, fillerStatus = FillerStatus.FILLER)
        assertEquals(FillerStatus.FILLER, EpisodeReleaseEvaluator.resolveFillerStatus(baseEp, overlayFiller))
    }

    @Test
    fun `SeedCardCache evicts oldest entries past capacity and merges canonical IDs`() {
        val cache = SeedCardCache(maxEntries = 3)
        cache.putAll(
            listOf(
                AnimeCard(id = "anilist:1", ids = CanonicalIds(primary = "anilist:1", anilist = 1, mal = 11), title = "One"),
                AnimeCard(id = "anilist:2", ids = CanonicalIds(primary = "anilist:2", anilist = 2), title = "Two"),
                AnimeCard(id = "anilist:3", ids = CanonicalIds(primary = "anilist:3", anilist = 3), title = "Three"),
                AnimeCard(id = "anilist:4", ids = CanonicalIds(primary = "anilist:4", anilist = 4), title = "Four"),
            ),
        )
        assertNull(cache.findSeedMeta("anilist:1", CanonicalIds(primary = "anilist:1")))
        val hit = cache.findSeedMeta("anilist:4", CanonicalIds(primary = "anilist:4", mal = 44))
        assertNotNull(hit)
        assertEquals("Four", hit?.title)
        assertEquals(44, hit?.ids?.mal)
    }

    @Test
    fun `Formatters handles byte sizes playback times meta lines and compact counts`() {
        assertEquals("0 B", Formatters.formatBytes(-50L))
        assertEquals("0 B", Formatters.formatBytes(0L))
        assertEquals("512 B", Formatters.formatBytes(512L))
        assertEquals("2.0 KB", Formatters.formatBytes(2_048L))
        assertEquals("1.5 MB", Formatters.formatBytes(1_572_864L))
        assertEquals("2.00 GB", Formatters.formatBytes(2L * 1024L * 1024L * 1024L))

        assertEquals("~0 MB", Formatters.formatApproximateStreamSize(0L))
        assertEquals("0 MB", Formatters.formatApproximateStreamSize(-1L, approximate = false))
        assertEquals("~1 MB", Formatters.formatApproximateStreamSize(12_000L))
        assertEquals("~1.50 GB", Formatters.formatApproximateStreamSize(1_610_612_736L))

        assertEquals("2024 · TV · 12 Eps", Formatters.formatMetaLine(2024, "TV", 12))
        assertEquals("TV MOVIE", Formatters.formatMetaLine(null, "TV_MOVIE", 0))
        assertNull(Formatters.formatMetaLine(null, "UNKNOWN", null))

        assertEquals("00:00", Formatters.formatPlaybackTime(-500L))
        assertEquals("04:05", Formatters.formatPlaybackTime(245_000L))
        assertEquals("1:01:05", Formatters.formatPlaybackTime(3_665_000L))

        assertEquals("0", Formatters.formatCompactCount(-3))
        assertEquals("999", Formatters.formatCompactCount(999))
        assertEquals("1.5K", Formatters.formatCompactCount(1_500))
        assertEquals("2.4M", Formatters.formatCompactCount(2_400_000))
    }

    @Test
    fun `StringExt sanitizes IDs safely and cleans synopsis text`() {
        assertEquals("anilist_21_ep-1.2", "anilist:21/ep-1.2".sanitizeId())
        assertEquals("fallback", "   ".sanitizeId(fallback = "fallback"))
        assertEquals("anilist", "anilist:12345".sanitizeId(maxLength = 7))

        assertNull(cleanSynopsisCopy("   "))
        assertEquals(
            "Line one.\n\nLine two.",
            cleanSynopsisCopy("  Line one.\n\n\n\nLine two. (Source: AniList)  "),
        )
    }
}
