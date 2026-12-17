package com.anima.app.core.playback

import com.anima.app.core.model.StreamSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DataUriCodecAndSanitizerTest {

    @Test
    fun dataUriCodecDecodesBase64AndRejectsDataSchemeFromHttpCheck() {
        val m3u8 = "#EXTM3U\n#EXT-X-TARGETDURATION:10\nhttps://cdn.example/seg1.ts\n#EXT-X-ENDLIST\n"
        val encoded = okio.ByteString.of(*m3u8.toByteArray(Charsets.UTF_8)).base64()
        val dataUri = "data:application/vnd.apple.mpegurl;base64,$encoded"

        assertTrue(DataUriCodec.isDataUri(dataUri))
        assertFalse(DataUriCodec.isHttpUrl(dataUri))
        assertEquals(m3u8, DataUriCodec.decodeText(dataUri))

        assertTrue(DataUriCodec.isHttpUrl("https://example.com/master.m3u8"))
        assertFalse(DataUriCodec.isDataUri("https://example.com/master.m3u8"))
        assertNull(DataUriCodec.decodeText("https://example.com/master.m3u8"))
    }

    @Test
    fun streamLabelSanitizerPreservesAddonSuppliedDisplayNameAndServerGroupVerbatim() {
        val groupedStream = StreamSource(
            url = "https://cdn.example/master.m3u8",
            addonId = "provider_a",
            server = "raw-node-v2-e8a9c41f",
            serverGroup = "Group A",
            displayName = "Edge-1",
        )
        assertEquals("Edge-1", StreamLabelSanitizer.formatServerName(groupedStream))
        assertEquals("Group A · Edge-1", StreamLabelSanitizer.formatStreamTitle(groupedStream))

        val parenStream = StreamSource(
            url = "https://cdn.example/node.m3u8",
            addonId = "provider_b",
            server = "node_beta",
            displayName = "Primary Server (cdn.example)",
        )
        assertEquals("Primary Server (cdn.example)", StreamLabelSanitizer.formatStreamTitle(parenStream))

        // Only falls back to cleaning raw server string when add-on displayName is absent
        assertEquals(
            "cdn.example",
            StreamLabelSanitizer.sanitizeFallbackServer("https://cdn.example/master"),
        )
        assertEquals(
            "Provider A",
            StreamLabelSanitizer.addonDisplayName("Provider A", "provider_a"),
        )
    }
}
