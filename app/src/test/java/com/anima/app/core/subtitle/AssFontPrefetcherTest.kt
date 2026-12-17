package com.anima.app.core.subtitle

import com.anima.app.core.network.AnimaHttpClient
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AssFontPrefetcherTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `prefetchAndRegister downloads ASS font using declared headers only and caches on disk`() = runTest {
        val server = MockWebServer()
        val fontBytes = byteArrayOf(0x00, 0x01, 0x00, 0x00, 0x4D, 0x49, 0x52, 0x55)
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(Buffer().write(fontBytes)),
        )
        server.start()

        try {
            val cacheDir = tempFolder.newFolder("ass_fonts")
            val prefetcher = AssFontPrefetcher(cacheDir, AnimaHttpClient())
            val loaded = mutableListOf<Pair<String, ByteArray>>()
            val url = server.url("/fonts/AnimeTitle.ttf").toString()

            prefetcher.prefetchAndRegister(
                fontUrls = listOf(url),
                headers = mapOf("Referer" to "https://subs.example.com/"),
                onFontLoaded = { name, bytes -> loaded += name to bytes },
            )

            assertEquals(1, loaded.size)
            assertEquals("AnimeTitle.ttf", loaded[0].first)
            assertArrayEquals(fontBytes, loaded[0].second)
            val req = server.takeRequest()
            assertEquals("https://subs.example.com/", req.getHeader("Referer"))
            assertNull(req.getHeader("Origin"))

            val prefetcher2 = AssFontPrefetcher(cacheDir, AnimaHttpClient())
            val loadedFromCache = mutableListOf<Pair<String, ByteArray>>()
            prefetcher2.prefetchAndRegister(
                fontUrls = listOf(url),
                headers = emptyMap(),
                onFontLoaded = { name, bytes -> loadedFromCache += name to bytes },
            )
            assertEquals(1, loadedFromCache.size)
            assertArrayEquals(fontBytes, loadedFromCache[0].second)
            assertEquals(1, server.requestCount)
        } finally {
            server.shutdown()
        }
    }
}
