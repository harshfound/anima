package com.anima.app.core.playback

import com.anima.app.core.data.AnimePlaybackPrefsEntity
import com.anima.app.core.model.AudioCategory
import com.anima.app.core.model.StreamFormat
import com.anima.app.core.model.StreamPresentation
import com.anima.app.core.model.StreamSource
import com.anima.app.core.model.SubtitleFormat
import com.anima.app.core.model.SubtitleTrack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamSelectorTest {

    private fun src(
        server: String,
        addonId: String = "provider_a",
        url: String = "https://cdn.test/$server.m3u8",
        quality: String = "1080p",
        category: AudioCategory = AudioCategory.SUB,
        presentation: StreamPresentation = StreamPresentation.SOFTSUB,
        audioLangs: List<String> = emptyList(),
        healthScore: Int = 500,
        latencyMs: Long? = null,
        expiresAtMs: Long? = null,
        streamId: String = "${addonId}_$server",
        inlinePlaylist: String? = null,
    ) = StreamSource(
        streamId = streamId,
        url = url,
        format = StreamFormat.HLS,
        quality = quality,
        addonId = addonId,
        server = server,
        category = category,
        presentation = presentation,
        audioLangs = audioLangs,
        inlinePlaylist = inlinePlaylist,
        expiresAtMs = expiresAtMs,
        healthScore = healthScore,
        latencyMs = latencyMs,
    )

    @Test
    fun `filterByCategory strictly separates SUB and DUB without mixing`() {
        val softSubJa = src("Node1", presentation = StreamPresentation.SOFTSUB, audioLangs = listOf("ja"))
        val hardSubJa = src("Node2", presentation = StreamPresentation.HARDSUB, audioLangs = listOf("ja"))
        val dubEn = src("VidDub", category = AudioCategory.DUB, presentation = StreamPresentation.DUB, audioLangs = listOf("en"))
        val dualAudio = src(
            "DualSrv",
            category = AudioCategory.SUB,
            presentation = StreamPresentation.DUAL_AUDIO,
            audioLangs = listOf("ja", "en"),
        )
        val rawJa = src("RawSrv", category = AudioCategory.RAW, presentation = StreamPresentation.RAW, audioLangs = listOf("ja"))

        val all = listOf(softSubJa, hardSubJa, dubEn, dualAudio, rawJa)

        val subResults = StreamSelector.filterByCategory(all, AudioCategory.SUB)
        assertEquals(listOf("Node1", "Node2", "DualSrv"), subResults.map { it.server })
        assertFalse(subResults.any { it.server == "VidDub" || it.server == "RawSrv" })

        val dubResults = StreamSelector.filterByCategory(all, AudioCategory.DUB)
        assertEquals(listOf("VidDub", "DualSrv"), dubResults.map { it.server })
        assertFalse(dubResults.any { it.server == "Node1" || it.server == "Node2" || it.server == "RawSrv" })
    }

    @Test
    fun `deduplicateStreams preserves distinct servers sharing a CDN URL or inline playlist`() {
        val sharedUrl = "https://shared-cdn.test/master.m3u8"
        val srv1 = src(server = "Node1", addonId = "provider_a", url = sharedUrl, streamId = "s1")
        val srv2 = src(server = "Node2", addonId = "provider_b", url = sharedUrl, streamId = "s2")
        val dupSrv1 = src(server = "Node1", addonId = "provider_a", url = sharedUrl, healthScore = 900, streamId = "s1b")

        val deduped = StreamSelector.deduplicateStreams(listOf(srv1, srv2, dupSrv1))
        assertEquals(2, deduped.size)
        assertEquals(900, deduped.first { it.server == "Node1" }.healthScore)
        assertEquals("Node2", deduped[1].server)
    }

    @Test
    fun `rankSources honors per-anime preferences, quality, healthScore, priority, and failover expiry`() {
        val a1 = src("ServerA", addonId = "provider_a", quality = "720p", healthScore = 400, latencyMs = 300)
        val a2 = src("ServerB", addonId = "provider_b", quality = "1080p", healthScore = 950, latencyMs = 150)
        val expired = src("ServerExp", addonId = "provider_c", quality = "1080p", healthScore = 999, expiresAtMs = 1_000L)

        val prefs = AnimePlaybackPrefsEntity(
            primaryId = "anilist:1",
            addonId = "provider_a",
            server = "ServerA",
            updatedAtEpochMs = 1L,
        )

        val ranked = StreamSelector.rankSources(
            sources = listOf(a2, a1, expired),
            preferredQuality = "1080p",
            animePrefs = prefs,
            addonPriorityById = mapOf("provider_a" to 10, "provider_b" to 14, "provider_c" to 12),
        )
        assertEquals("ServerA", ranked.first().server)

        val failed = mutableSetOf(StreamSelector.streamIdentityKey(a1))
        val failover = StreamSelector.selectNextFailoverSource(ranked, failed, nowMs = 5_000L)
        assertEquals("ServerB", failover?.server) // expired ServerExp skipped automatically!

        failed.add(StreamSelector.streamIdentityKey(a2))
        assertNull(StreamSelector.selectNextFailoverSource(ranked, failed, nowMs = 5_000L))
    }

    @Test
    fun `buildConsumerBadges produces crisp consumer labels without technical jargon`() {
        val s = src(server = "Node-1", addonId = "provider_a", quality = "1080p", streamId = "s_1")
        val sub = SubtitleTrack(
            url = "https://subs.test/en.ass",
            language = "en",
            label = "English",
            format = SubtitleFormat.ASS,
            boundStreamId = "s_1",
        )
        val badges = StreamSelector.buildConsumerBadges(s, listOf(sub)).map { it.text }
        assertTrue(badges.containsAll(listOf("1080p", "SUB", "Softsub", "Subs • ASS")))

        val dub = src(
            server = "Node-2",
            addonId = "provider_a",
            quality = "Auto",
            category = AudioCategory.DUB,
            presentation = StreamPresentation.DUB,
            audioLangs = listOf("en"),
            streamId = "s_dub",
        )
        val unboundSub = sub.copy(boundStreamId = null)
        val dubBadges = StreamSelector.buildConsumerBadges(dub, listOf(unboundSub)).map { it.text }
        assertEquals(listOf("Auto", "DUB"), dubBadges)

        val dual = src(
            server = "Node-3",
            addonId = "provider_b",
            quality = "1080p",
            category = AudioCategory.SUB,
            presentation = StreamPresentation.DUAL_AUDIO,
            audioLangs = listOf("ja", "en"),
            streamId = "s_dual",
        )
        val dualBadges = StreamSelector.buildConsumerBadges(dual, emptyList()).map { it.text }
        assertEquals(listOf("1080p", "DUAL AUDIO"), dualBadges)
    }
}
