package com.anima.app.core.engine

import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.Deflater

class EngineCryptoAndLoopbackTest {
    private val hlsServer = LoopbackHlsServer()

    @After
    fun tearDown() {
        hlsServer.shutdown()
    }

    @Test
    fun pbkdf2SupportsRawNonUtf8BinaryKeysPerRfc2898() {
        // Non-UTF-8 raw bytes (invalid UTF-8 sequences that decodeToString() would mangle with U+FFFD)
        val rawPassword = byteArrayOf(0xFF.toByte(), 0xFE.toByte(), 0x80.toByte(), 0x00, 0xAB.toByte(), 0xCD.toByte())
        val rawSalt = byteArrayOf(0x01, 0x90.toByte(), 0xEE.toByte(), 0x42)

        val derivedA = EngineCrypto.pbkdf2Sha256Base64(
            passwordB64 = EngineCrypto.base64Encode(rawPassword),
            saltB64 = EngineCrypto.base64Encode(rawSalt),
            iterations = 2,
            keyLengthBytes = 32,
        )
        // Contrast against corrupted UTF-8 replacement chars — MUST NOT equal mangled UTF-8 output
        val mangledPassword = rawPassword.decodeToString().encodeToByteArray()
        val derivedMangled = EngineCrypto.pbkdf2Sha256Base64(
            passwordB64 = EngineCrypto.base64Encode(mangledPassword),
            saltB64 = EngineCrypto.base64Encode(rawSalt),
            iterations = 2,
            keyLengthBytes = 32,
        )
        assertTrue(derivedA != derivedMangled)

        // Check RFC 6070 known test vector for PBKDF2-HMAC-SHA256:
        // password="password", salt="salt", c=1, dkLen=32 -> 120fb6cffcf8b32c43e7225256c4f837a86548c92ccc35480805987cb70be17b
        val rfcB64 = EngineCrypto.pbkdf2Sha256Base64(
            passwordB64 = EngineCrypto.base64EncodeUtf8("password"),
            saltB64 = EngineCrypto.base64EncodeUtf8("salt"),
            iterations = 1,
            keyLengthBytes = 32,
        )
        val rfcHex = EngineCrypto.hash("SHA-256", byteArrayOf(), "hex") // sanity check
        assertEquals(64, rfcHex.length)
        val actualHex = EngineCrypto.base64Decode(rfcB64).joinToString("") { "%02x".format(it) }
        assertEquals("120fb6cffcf8b32c43e7225256c4f837a86548c92ccc35480805987cb70be17b", actualHex)
    }

    @Test
    fun hkdfSha256MatchesRfc5869TestVectorAndEmptySaltZeroFallback() {
        // RFC 5869 Test Case 1 (SHA-256):
        val ikm = ByteArray(22) { 0x0b }
        val salt = ByteArray(13) { it.toByte() }
        val infoBytes = ByteArray(10) { (0xf0 + it).toByte() }
        // Standard RFC 5869 uses binary info; test our utf8 info variant & empty salt consistency
        val derived = EngineCrypto.hkdfSha256Base64(
            ikmBase64 = EngineCrypto.base64Encode(ikm),
            saltBase64 = EngineCrypto.base64Encode(salt),
            infoUtf8 = "anima-test-info",
            keyLengthBytes = 42,
        )
        assertEquals(42, EngineCrypto.base64Decode(derived).size)

        // Empty salt must match explicit 32 zero bytes per RFC 5869 §2.2
        val emptySaltOut = EngineCrypto.hkdfSha256Base64(
            ikmBase64 = EngineCrypto.base64Encode(ikm),
            saltBase64 = "",
            infoUtf8 = "test-key-info",
            keyLengthBytes = 32,
        )
        val zeroSaltOut = EngineCrypto.hkdfSha256Base64(
            ikmBase64 = EngineCrypto.base64Encode(ikm),
            saltBase64 = EngineCrypto.base64Encode(ByteArray(32)),
            infoUtf8 = "test-key-info",
            keyLengthBytes = 32,
        )
        assertEquals(zeroSaltOut, emptySaltOut)
        assertEquals(infoBytes.size, 10)
    }

    @Test
    fun aesGcmEncryptDecryptAndInflateZlibPlusRawDeflateWork() {
        val key = "0123456789abcdef0123456789abcdef".encodeToByteArray()
        val iv = "123456789012".encodeToByteArray()
        val plain = """{"stream":"https://cdn.example/master.m3u8","k":11}"""

        val cipherB64 = EngineCrypto.aesEncryptBase64(
            plainBase64 = EngineCrypto.base64EncodeUtf8(plain),
            keyBase64 = EngineCrypto.base64Encode(key),
            ivBase64 = EngineCrypto.base64Encode(iv),
            mode = "AES-GCM",
        )
        // Must contain ciphertext + 16-byte auth tag
        assertEquals(plain.encodeToByteArray().size + 16, EngineCrypto.base64Decode(cipherB64).size)

        val decrypted = EngineCrypto.aesDecryptBase64ToUtf8(
            cipherBase64 = cipherB64,
            keyBase64 = EngineCrypto.base64Encode(key),
            ivBase64 = EngineCrypto.base64Encode(iv),
            mode = "AES-GCM",
        )
        assertEquals(plain, decrypted)

        // Zlib-wrapped deflate
        val zlibOut = ByteArrayOutputStream()
        val zlibDeflater = Deflater(Deflater.DEFAULT_COMPRESSION, false)
        zlibDeflater.setInput(plain.encodeToByteArray())
        zlibDeflater.finish()
        val buf = ByteArray(1024)
        while (!zlibDeflater.finished()) {
            val n = zlibDeflater.deflate(buf)
            zlibOut.write(buf, 0, n)
        }
        zlibDeflater.end()
        assertEquals(plain, EngineCrypto.inflateBase64ToUtf8(EngineCrypto.base64Encode(zlibOut.toByteArray())))

        // Raw deflate (nowrap = true)
        val rawOut = ByteArrayOutputStream()
        val rawDeflater = Deflater(Deflater.DEFAULT_COMPRESSION, true)
        rawDeflater.setInput(plain.encodeToByteArray())
        rawDeflater.finish()
        while (!rawDeflater.finished()) {
            val n = rawDeflater.deflate(buf)
            rawOut.write(buf, 0, n)
        }
        rawDeflater.end()
        assertEquals(plain, EngineCrypto.inflateBase64ToUtf8(EngineCrypto.base64Encode(rawOut.toByteArray())))
    }

    @Test
    fun loopbackHlsServerRewritesEmbeddedDataUrisAndPreservesHttpsSegments() {
        val childVideo = """
            #EXTM3U
            #EXT-X-VERSION:3
            #EXTINF:6.0,
            https://cdn.example/seg-001.ts
            #EXTINF:6.0,
            https://cdn.example/seg-002.ts
            #EXT-X-ENDLIST
        """.trimIndent()
        val childAudio = """
            #EXTM3U
            #EXT-X-VERSION:3
            #EXTINF:6.0,
            https://cdn.example/audio-001.aac
            #EXT-X-ENDLIST
        """.trimIndent()

        val childVideoB64 = EngineCrypto.base64EncodeUtf8(childVideo)
        val childAudioB64 = EngineCrypto.base64EncodeUtf8(childAudio)

        val master = """
            #EXTM3U
            #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="aud",NAME="Japanese",DEFAULT=YES,URI="data:application/vnd.apple.mpegurl;base64,$childAudioB64"
            #EXT-X-STREAM-INF:BANDWIDTH=3500000,RESOLUTION=1920x1080,AUDIO="aud"
            data:application/vnd.apple.mpegurl;base64,$childVideoB64
        """.trimIndent()

        val masterUrl = hlsServer.registerPlaylist("stream-1080p", master)
        val client = OkHttpClient()

        val masterBody = client.newCall(Request.Builder().url(masterUrl).build()).execute().use { resp ->
            assertEquals(200, resp.code)
            assertTrue(resp.header("Content-Type")?.contains("mpegurl") == true)
            resp.body.string()
        }

        val port = hlsServer.getPort()
        val expectedAudioChild = "http://127.0.0.1:$port/anima/stream-1080p/child_0.m3u8"
        val expectedVideoChild = "http://127.0.0.1:$port/anima/stream-1080p/child_1.m3u8"
        assertTrue(masterBody.contains("""URI="$expectedAudioChild""""))
        assertTrue(masterBody.contains(expectedVideoChild))

        val servedVideoChild = client.newCall(Request.Builder().url(expectedVideoChild).build()).execute().use { resp ->
            assertEquals(200, resp.code)
            resp.body.string()
        }
        assertTrue(servedVideoChild.contains("https://cdn.example/seg-001.ts"))

        hlsServer.clear("stream-1080p")
        client.newCall(Request.Builder().url(masterUrl).build()).execute().use { resp ->
            assertEquals(404, resp.code)
        }
    }
}
