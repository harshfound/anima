package com.anima.app.core.playback

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.TrackGroup
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.Tracks
import com.anima.app.core.model.SubtitleFormat
import com.anima.app.core.model.SubtitleTrack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import com.anima.app.core.subtitle.AssDelayShifter

class PlayerTrackMapperTest {

    @Test
    fun mapTracksHandlesEmptyTracksAndDuplicateNullTrackIdsSafely() {
        val emptyMapped = PlayerTrackMapper.mapTracks(
            tracks = Tracks.EMPTY,
            selectionParams = TrackSelectionParameters.DEFAULT,
            subtitleTrackMeta = emptyMap(),
            preferredSubtitleLang = "en",
            effectiveLibassEnabled = true,
        )
        assertEquals(1, emptyMapped.qualities.size)
        assertTrue(emptyMapped.audioTracks.isEmpty())
        assertEquals(1, emptyMapped.pickerSubtitles.size)
        assertTrue(emptyMapped.pickerSubtitles.first().isOff)

        // Two audio tracks & two subtitle tracks sharing the exact same raw format.id ("0") and null language/label
        val aud1 = Format.Builder()
            .setId("0")
            .setSampleMimeType(MimeTypes.AUDIO_AAC)
            .build()
        val aud2 = Format.Builder()
            .setId("0")
            .setSampleMimeType(MimeTypes.AUDIO_AC3)
            .setChannelCount(6)
            .build()
        val sub1 = Format.Builder()
            .setId("0")
            .setSampleMimeType("text/x-ass")
            .build()
        val sub2 = Format.Builder()
            .setId("0")
            .setSampleMimeType(MimeTypes.TEXT_VTT)
            .setLanguage("en")
            .build()

        val tracks = Tracks(
            listOf(
                Tracks.Group(TrackGroup("a0", aud1), false, intArrayOf(C.FORMAT_HANDLED), booleanArrayOf(true)),
                Tracks.Group(TrackGroup("a1", aud2), false, intArrayOf(C.FORMAT_HANDLED), booleanArrayOf(false)),
                Tracks.Group(TrackGroup("s0", sub1), false, intArrayOf(C.FORMAT_HANDLED), booleanArrayOf(true)),
                Tracks.Group(TrackGroup("s1", sub2), false, intArrayOf(C.FORMAT_HANDLED), booleanArrayOf(false)),
            ),
        )

        val mapped = PlayerTrackMapper.mapTracks(
            tracks = tracks,
            selectionParams = TrackSelectionParameters.DEFAULT,
            subtitleTrackMeta = mapOf(
                "0" to SubtitleTrack(url = "https://subs.example/sub.ass", label = "English (ASS)", language = "en", format = SubtitleFormat.ASS),
            ),
            preferredSubtitleLang = "en",
            effectiveLibassEnabled = true,
        )

        // IDs must be strictly unique even when format.id collides
        assertEquals(2, mapped.audioTracks.size)
        assertEquals(2, mapped.audioTracks.map { it.id }.toSet().size)
        assertTrue(mapped.audioTracks.any { it.label.contains("Unknown Track") })

        assertEquals(2, mapped.rawTextOptions.size)
        assertEquals(2, mapped.rawTextOptions.map { it.id }.toSet().size)
        assertTrue(mapped.rawTextOptions.first().isAss)
        assertTrue(mapped.assTrackSelected)
        assertFalse(mapped.isTextDisabled)
    }

    @Test
    fun assDelayShifterShiftsDialogueTimestampsPositiveAndClampsNegativeAtZero() {
        val sampleAss = """
            [Script Info]
            Title: Test
            [Events]
            Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
            Dialogue: 0,0:00:01.50,0:00:04.00,Default,,0,0,0,,Hello world
            Dialogue: 0,0:00:10.00,0:00:12.50,Default,,0,0,0,,Next line
        """.trimIndent().toByteArray(Charsets.UTF_8)

        val delayed = String(
            AssDelayShifter.shiftAssDialogues(sampleAss, 0, sampleAss.size, delayMs = 2_500L),
            Charsets.UTF_8,
        )
        assertTrue(delayed.contains("Dialogue: 0,0:00:04.00,0:00:06.50,Default"))
        assertTrue(delayed.contains("Dialogue: 0,0:00:12.50,0:00:15.00,Default"))

        val advanced = String(
            AssDelayShifter.shiftAssDialogues(sampleAss, 0, sampleAss.size, delayMs = -3_000L),
            Charsets.UTF_8,
        )
        assertTrue(advanced.contains("Dialogue: 0,0:00:00.00,0:00:01.00,Default"))
        assertTrue(advanced.contains("Dialogue: 0,0:00:07.00,0:00:09.50,Default"))
    }

    @Test
    fun mapTracksDeduplicatesIdenticalResolutionsByHighestBitrate() {
        val v1080Low = Format.Builder()
            .setSampleMimeType(MimeTypes.VIDEO_H264)
            .setWidth(1920)
            .setHeight(1080)
            .setPeakBitrate(3_000_000)
            .build()
        val v1080High = Format.Builder()
            .setSampleMimeType(MimeTypes.VIDEO_H264)
            .setWidth(1920)
            .setHeight(1080)
            .setPeakBitrate(6_000_000)
            .build()
        val v720 = Format.Builder()
            .setSampleMimeType(MimeTypes.VIDEO_H264)
            .setWidth(1280)
            .setHeight(720)
            .setPeakBitrate(2_000_000)
            .build()

        val tracks = Tracks(
            listOf(
                Tracks.Group(
                    TrackGroup("v0", v1080Low, v1080High, v720),
                    false,
                    intArrayOf(C.FORMAT_HANDLED, C.FORMAT_HANDLED, C.FORMAT_HANDLED),
                    booleanArrayOf(false, false, false),
                ),
            ),
        )

        val mapped = PlayerTrackMapper.mapTracks(
            tracks = tracks,
            selectionParams = TrackSelectionParameters.DEFAULT,
            subtitleTrackMeta = emptyMap(),
            preferredSubtitleLang = "en",
            effectiveLibassEnabled = true,
        )

        assertEquals(listOf("Auto", "1080p", "720p"), mapped.qualities.map { it.label })
        val option1080 = mapped.qualities.first { it.label == "1080p" }
        assertEquals(6_000_000, option1080.bitrate)
    }

    @Test
    fun mapTracksSeparatesPreferredAndOtherLanguageSubtitles() {
        val tracks = Tracks.EMPTY
        val externalSubs = listOf(
            SubtitleTrack(url = "https://subs.example/en.ass", label = "English", language = "en", format = SubtitleFormat.ASS),
            SubtitleTrack(url = "https://subs.example/es.vtt", label = "Spanish", language = "es", format = SubtitleFormat.VTT),
            SubtitleTrack(url = "https://subs.example/fr.srt", label = "French", language = "fr", format = SubtitleFormat.SRT),
        )

        val mapped = PlayerTrackMapper.mapTracks(
            tracks = tracks,
            selectionParams = TrackSelectionParameters.DEFAULT,
            subtitleTrackMeta = emptyMap(),
            allExternalSubtitles = externalSubs,
            preferredSubtitleLang = "en",
            effectiveLibassEnabled = true,
        )

        assertEquals(2, mapped.pickerSubtitles.size)
        assertTrue(mapped.pickerSubtitles.first().isOff)
        assertTrue(mapped.pickerSubtitles[1].label.startsWith("English"))
        assertEquals(2, mapped.otherPickerSubtitles.size)
        assertTrue(mapped.otherPickerSubtitles.any { it.language == "es" })
        assertTrue(mapped.otherPickerSubtitles.any { it.language == "fr" })
    }
}
