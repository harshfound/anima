package com.anima.app.core.subtitle

import com.anima.app.core.model.StreamFormat
import com.anima.app.core.model.StreamPresentation
import com.anima.app.core.model.StreamSource
import com.anima.app.core.model.SubtitleFormat
import com.anima.app.core.model.SubtitleTrack
import com.anima.app.core.playback.PlayerTrackDefaults
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import com.anima.app.core.playback.SubtitleOption
import com.anima.app.core.playback.SubtitleTrackKind

class SubtitleEngineTest {

    @Test
    fun `rankAndDeduplicate applies zero-loss boundStreamId external forced and format ranking`() {
        val externalSrt = SubtitleTrack(
            url = "https://ext.test/en.srt",
            language = "en",
            label = "English",
            format = SubtitleFormat.SRT,
            isExternal = true,
            addonId = "opensubtitles",
        )
        val directForcedAss = SubtitleTrack(
            url = "https://direct.test/signs.ass",
            language = "en",
            label = "Signs & Songs",
            format = SubtitleFormat.ASS,
            isForced = true,
            isExternal = false,
            addonId = "provider_a",
        )
        val boundVtt = SubtitleTrack(
            url = "https://bound.test/en.vtt",
            language = "eng",
            label = "English",
            format = SubtitleFormat.VTT,
            isForced = false,
            isExternal = false,
            boundStreamId = "stream_1",
            addonId = "provider_a",
        )

        val subRanked = SubtitleEngine.rankAndDeduplicate(
            tracks = listOf(externalSrt, directForcedAss, boundVtt),
            preferredLanguage = "en",
            activeStreamId = "stream_1",
            isDubMode = false,
            preferLibass = true,
        )
        assertEquals(
            listOf("https://bound.test/en.vtt", "https://direct.test/signs.ass", "https://ext.test/en.srt"),
            subRanked.map { it.url },
        )

        // In DUB mode without bound stream, forced Signs & Songs wins over full external track
        val dubRanked = SubtitleEngine.rankAndDeduplicate(
            tracks = listOf(
                externalSrt,
                directForcedAss,
                SubtitleTrack(
                    url = "https://direct.test/full.ass",
                    language = "en",
                    label = "English Full",
                    format = SubtitleFormat.ASS,
                    isForced = false,
                    isExternal = false,
                    addonId = "provider_a",
                ),
            ),
            preferredLanguage = "en",
            activeStreamId = null,
            isDubMode = true,
            preferLibass = true,
        )
        assertEquals("https://direct.test/signs.ass", dubRanked.first().url)
    }

    @Test
    fun `filterPickerOptionsByLanguage filters to preferred language with Off preserved`() {
        val options = listOf(
            SubtitleOption(id = PlayerTrackDefaults.SUBTITLE_OFF_ID, label = "Off", language = "", isOff = true),
            SubtitleOption(id = "en_ass", label = "English • Full", language = "en", format = SubtitleFormat.ASS),
            SubtitleOption(id = "es_vtt", label = "Spanish • Full", language = "es", format = SubtitleFormat.VTT),
            SubtitleOption(id = "fr_srt", label = "French • Full", language = "fr", format = SubtitleFormat.SRT),
        )

        val filteredEn = SubtitleEngine.filterPickerOptionsByLanguage(options, preferredLanguage = "en")
        assertEquals(listOf(PlayerTrackDefaults.SUBTITLE_OFF_ID, "en_ass"), filteredEn.map { it.id })

        val otherEn = SubtitleEngine.extractOtherLanguageOptions(options, preferredLanguage = "en")
        assertEquals(listOf("fr_srt", "es_vtt"), otherEn.map { it.id })

        // Falls back cleanly if user chose a language that has zero available tracks
        val fallbackJa = SubtitleEngine.filterPickerOptionsByLanguage(options, preferredLanguage = "ja")
        assertEquals(4, fallbackJa.size)
        assertTrue(SubtitleEngine.extractOtherLanguageOptions(options, preferredLanguage = "ja").isEmpty())
    }

    @Test
    fun `hardsub guard auto-disables soft subtitles when burnedInSubLang matches user preference`() {
        val hardEn = StreamSource(
            url = "https://cdn.test/hard.m3u8",
            format = StreamFormat.HLS,
            addonId = "provider_c",
            server = "Primary",
            presentation = StreamPresentation.HARDSUB,
            burnedInSubLang = "en",
        )
        val soft = hardEn.copy(presentation = StreamPresentation.SOFTSUB, burnedInSubLang = null)

        assertTrue(SubtitleEngine.shouldAutoDisableSoftSubtitles(hardEn, preferredSubtitleLang = "en"))
        assertFalse(SubtitleEngine.shouldAutoDisableSoftSubtitles(hardEn, preferredSubtitleLang = "es"))
        assertFalse(SubtitleEngine.shouldAutoDisableSoftSubtitles(soft, preferredSubtitleLang = "en"))
    }

    @Test
    fun `formatPickerLabel preserves original names and builds concise provider server provenance`() {
        val stream = StreamSource(
            streamId = "s1",
            url = "https://cdn.example/master.m3u8",
            addonId = "provider_a",
            server = "raw_internal_id",
            serverGroup = "Region A",
            displayName = "Fast CDN",
        )
        val sdhTrack = SubtitleTrack(
            url = "https://subs.example/sdh.ass",
            language = "en",
            label = "English (SDH)",
            format = SubtitleFormat.ASS,
            addonId = "provider_a",
            boundStreamId = "s1",
        )
        val signsTrack = SubtitleTrack(
            url = "https://subs.example/signs.ass",
            language = "en",
            label = "Signs & Songs",
            format = SubtitleFormat.ASS,
            isForced = true,
            addonId = "provider_a",
            boundStreamId = "s1",
        )

        assertEquals("English (SDH)", SubtitleEngine.formatPickerLabel(sdhTrack))
        assertEquals(SubtitleTrackKind.SDH, SubtitleEngine.classifyTrackKind(sdhTrack))

        assertEquals("English (Signs & Songs)", SubtitleEngine.formatPickerLabel(signsTrack))
        assertEquals(SubtitleTrackKind.SIGNS_AND_SONGS, SubtitleEngine.classifyTrackKind(signsTrack))

        val origin = SubtitleEngine.formatOriginLabel(
            track = sdhTrack,
            boundStream = stream,
            addonNamesById = mapOf("provider_a" to "Stream Provider"),
        )
        assertEquals("Stream Provider · Region A · Fast CDN · ASS", origin)
    }
}
