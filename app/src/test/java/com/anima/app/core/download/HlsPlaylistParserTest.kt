package com.anima.app.core.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HlsPlaylistParserTest {

    @Test
    fun parsesMasterPlaylistVariantsAndDemuxedAudioGroups() {
        val master = """
            #EXTM3U
            #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="aud_grp",NAME="Japanese",LANGUAGE="ja",DEFAULT=YES,URI="audio/ja.m3u8"
            #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="aud_grp",NAME="English",LANGUAGE="en",DEFAULT=NO,URI="audio/en.m3u8"
            #EXT-X-STREAM-INF:BANDWIDTH=1200000,RESOLUTION=1280x720,AUDIO="aud_grp"
            720p/index.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=3500000,RESOLUTION=1920x1080,AUDIO="aud_grp"
            1080p/index.m3u8
        """.trimIndent()

        assertTrue(HlsPlaylistParser.isMasterPlaylist(master))
        val parsed = HlsPlaylistParser.parseMasterPlaylist("https://cdn.example.com/hls/master.m3u8", master)
        assertEquals(2, parsed.variants.size)
        assertEquals(2, parsed.audioRenditions.size)

        val picked1080 = HlsPlaylistParser.pickBestVariant(parsed.variants, "1080p")!!
        assertEquals(1080, picked1080.height)
        assertEquals("https://cdn.example.com/hls/1080p/index.m3u8", picked1080.url)

        val picked720 = HlsPlaylistParser.pickBestVariant(parsed.variants, "720p")!!
        assertEquals(720, picked720.height)

        val enAudio = HlsPlaylistParser.pickAudioRendition(parsed.audioRenditions, picked1080.audioGroupId, preferEnglish = true)!!
        assertEquals("https://cdn.example.com/hls/audio/en.m3u8", enAudio.uri)
        val jaAudio = HlsPlaylistParser.pickAudioRendition(parsed.audioRenditions, picked1080.audioGroupId, preferEnglish = false)!!
        assertEquals("https://cdn.example.com/hls/audio/ja.m3u8", jaAudio.uri)
    }

    @Test
    fun parsesMediaPlaylistWithAes128ExtXMapAndDisguisedExtensions() {
        val media = """
            #EXTM3U
            #EXT-X-TARGETDURATION:6
            #EXT-X-MEDIA-SEQUENCE:10
            #EXT-X-MAP:URI="init.mp4"
            #EXT-X-KEY:METHOD=AES-128,URI="https://keys.example.com/k1.bin"
            #EXTINF:6.0,
            chunk_10.webp
            #EXTINF:5.5,
            ../opaque/seg_11.css
        """.trimIndent()

        val parsed = HlsPlaylistParser.parseMediaPlaylist("https://cdn.example.com/v1/stream/child.m3u8", media)
        assertEquals(10L, parsed.mediaSequence)
        assertEquals(2, parsed.segments.size)
        assertEquals(11.5, parsed.totalDurationSec, 0.01)

        val seg0 = parsed.segments[0]
        assertEquals(10L, seg0.sequenceNumber)
        assertEquals("https://cdn.example.com/v1/stream/chunk_10.webp", seg0.url)
        assertNotNull(seg0.map)
        assertEquals("https://cdn.example.com/v1/stream/init.mp4", seg0.map?.uri)
        assertEquals("AES-128", seg0.key?.method)

        val seg1 = parsed.segments[1]
        assertEquals(11L, seg1.sequenceNumber)
        assertEquals("https://cdn.example.com/v1/opaque/seg_11.css", seg1.url)

        // RFC 8216 IV for sequenceNumber=11 (big-endian 16 bytes ending in 0x0B)
        val iv11 = HlsPlaylistParser.deriveAes128Iv(ivHex = null, sequenceNumber = 11L)
        assertEquals(16, iv11.size)
        assertEquals(11.toByte(), iv11[15])

        val explicitIv = HlsPlaylistParser.deriveAes128Iv("0x0000000000000000000000000000002a", 0L)
        assertEquals(42.toByte(), explicitIv[15])

        // Size calculation from bandwidth
        assertEquals(4_000_000L * 1440 / 8, HlsPlaylistParser.estimateBytesFromBandwidth(1440.0, 4_000_000L))
    }
}
