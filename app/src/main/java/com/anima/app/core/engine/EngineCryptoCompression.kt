package com.anima.app.core.engine

import okio.ByteString.Companion.decodeBase64
import okio.ByteString.Companion.toByteString
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import java.util.zip.Inflater
import java.util.zip.InflaterInputStream
import java.util.zip.ZipException

/**
 * Lossless binary compression, XOR, and Base64 (`NO_WRAP`) primitives for `AnimaHost`.
 */
internal object EngineCryptoCompression {
    private const val BUFFER_SIZE = 8192

    fun xor(bytes: ByteArray, key: ByteArray): ByteArray {
        require(key.isNotEmpty()) { "XOR key must not be empty" }
        val out = ByteArray(bytes.size)
        val keyLen = key.size
        for (i in bytes.indices) {
            out[i] = (bytes[i].toInt() xor key[i % keyLen].toInt()).toByte()
        }
        return out
    }

    fun xor(bytes: ByteArray, keyUtf8: String): ByteArray =
        xor(bytes, keyUtf8.encodeToByteArray())

    fun gzip(bytes: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(bytes.size)
        GZIPOutputStream(out).use { gzip -> gzip.write(bytes) }
        return out.toByteArray()
    }

    fun gunzip(bytes: ByteArray): ByteArray {
        GZIPInputStream(ByteArrayInputStream(bytes)).use { gzip ->
            return readAllBytes(gzip, bytes.size * 2)
        }
    }

    fun gunzipBase64ToUtf8(bytesBase64: String): String =
        gunzip(base64Decode(bytesBase64)).decodeToString()

    fun xorAndGunzipToUtf8(bytes: ByteArray, keyUtf8: String): String =
        gunzip(xor(bytes, keyUtf8)).decodeToString()

    fun xorAndGunzipBase64ToUtf8(bytesBase64: String, keyUtf8: String): String =
        xorAndGunzipToUtf8(base64Decode(bytesBase64), keyUtf8)

    fun encodeGzipAndXor(text: String, keyUtf8: String): ByteArray =
        xor(gzip(text.encodeToByteArray()), keyUtf8)

    fun inflateBase64ToUtf8(bytesBase64: String): String {
        val raw = base64Decode(bytesBase64)
        return try {
            val zlibInflater = Inflater(false)
            try {
                InflaterInputStream(ByteArrayInputStream(raw), zlibInflater).use { stream ->
                    readAllBytes(stream, raw.size * 2).decodeToString()
                }
            } finally {
                zlibInflater.end()
            }
        } catch (_: ZipException) {
            val rawInflater = Inflater(true)
            try {
                InflaterInputStream(ByteArrayInputStream(raw), rawInflater).use { stream ->
                    readAllBytes(stream, raw.size * 2).decodeToString()
                }
            } finally {
                rawInflater.end()
            }
        }
    }

    fun base64Encode(bytes: ByteArray): String = bytes.toByteString().base64()

    fun base64UrlEncode(bytes: ByteArray): String =
        bytes.toByteString().base64Url().trimEnd('=')

    fun base64Decode(encoded: String): ByteArray {
        val sanitized = encoded.trim()
        return sanitized.decodeBase64()?.toByteArray()
            ?: throw IllegalArgumentException("Invalid Base64 input")
    }

    fun base64EncodeUtf8(utf8: String): String = base64Encode(utf8.encodeToByteArray())

    fun base64DecodeToUtf8(base64: String): String = base64Decode(base64).decodeToString()

    private fun readAllBytes(input: InputStream, initialCapacity: Int): ByteArray {
        val out = ByteArrayOutputStream(initialCapacity.coerceAtLeast(64))
        val buffer = ByteArray(BUFFER_SIZE)
        while (true) {
            val read = input.read(buffer)
            if (read == -1) break
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }
}
