package com.anima.app.core.playback

import com.anima.app.core.network.DomainCookieJar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerHeadersTest {

    @Test
    fun `splitExactHeaders normalizes case and isolates User-Agent without duplication`() {
        val split = PlayerHeaders.splitExactHeaders(
            declaredHeaders = mapOf(
                "referer" to "https://cdn.example/",
                "origin" to "https://cdn.example",
                "user-agent" to "CustomUA/134",
            ),
        )

        assertEquals("CustomUA/134", split.userAgent)
        assertEquals("https://cdn.example/", split.properties["Referer"])
        assertEquals("https://cdn.example", split.properties["Origin"])
        assertFalse(split.properties.containsKey("User-Agent"))
        assertEquals(1, split.allHeaders.keys.count { it.equals("Referer", ignoreCase = true) })
    }

    @Test
    fun `splitExactHeaders injects zero default Referer Origin or User-Agent on strict hosts`() {
        val strict = PlayerHeaders.splitExactHeaders(
            declaredHeaders = mapOf("Origin" to "https://strict-cdn.example"),
            uri = "https://strict-cdn.example/hls/master.m3u8",
        )
        assertNull(strict.userAgent)
        assertNull(strict.properties["Referer"])
        assertEquals(mapOf("Origin" to "https://strict-cdn.example"), strict.properties)
        assertTrue(strict.allHeaders == mapOf("Origin" to "https://strict-cdn.example"))

        val bare = PlayerHeaders.splitExactHeaders(
            declaredHeaders = emptyMap(),
            uri = "https://subs.example/subs/en.ass",
        )
        assertNull(bare.userAgent)
        assertTrue(bare.properties.isEmpty())
        assertTrue(bare.allHeaders.isEmpty())
    }

    @Test
    fun `splitExactHeaders attaches cf_clearance cookie and cleared UA only when DomainCookieJar holds it`() {
        val jar = DomainCookieJar(storageFile = null)
        jar.importRawCookieHeader("https://protected.example/video.m3u8", "cf_clearance=abc123")
        jar.setClearedUserAgent("https://protected.example/video.m3u8", "SolvedWebViewUA/135")

        val split = PlayerHeaders.splitExactHeaders(
            declaredHeaders = mapOf("Referer" to "https://protected.example/"),
            uri = "https://protected.example/video.m3u8",
            cookieJar = jar,
        )

        assertEquals("SolvedWebViewUA/135", split.userAgent)
        assertEquals("cf_clearance=abc123", split.properties["Cookie"])
        assertEquals("https://protected.example/", split.properties["Referer"])
    }
}
