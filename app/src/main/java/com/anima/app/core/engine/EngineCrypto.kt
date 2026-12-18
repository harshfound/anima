package com.anima.app.core.engine

import android.annotation.SuppressLint
import okio.ByteString.Companion.decodeBase64
import okio.ByteString.Companion.toByteString
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import java.util.zip.Inflater
import java.util.zip.InflaterInputStream
import java.util.zip.ZipException
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Hash, HMAC, RFC 2898 PBKDF2-HMAC-SHA256, RFC 5869 HKDF-SHA256, AES-CBC/GCM/CTR/ECB,
 * lossless binary compression, XOR, and Base64 (`NO_WRAP`) primitives for `AnimaHost` `v1.1.0`.
 */
internal object EngineCrypto {
    private const val GCM_TAG_BITS = 128
    private const val BUFFER_SIZE = 8192
    private val secureRandom = SecureRandom()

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

    fun gunzip(bytes: ByteArray): ByteArray =
        GZIPInputStream(ByteArrayInputStream(bytes)).use { gzip ->
            readAllBytes(gzip, bytes.size * 2)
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

    fun sha256Hex(bytes: ByteArray): String = hash("SHA-256", bytes, "hex")

    fun sha256Hex(text: String): String = sha256Hex(text.encodeToByteArray())

    fun hash(algorithm: String, bytes: ByteArray, encoding: String = "hex"): String {
        val normalized = when (algorithm.trim().uppercase(Locale.US)) {
            "SHA-256", "SHA256" -> "SHA-256"
            "SHA-1", "SHA1" -> "SHA-1"
            "MD5" -> "MD5"
            else -> algorithm
        }
        val digest = MessageDigest.getInstance(normalized).digest(bytes)
        return encodeDigest(digest, encoding)
    }

    fun hmacHex(algorithm: String, keyBytes: ByteArray, dataBytes: ByteArray): String =
        hmac(algorithm, keyBytes, dataBytes, encoding = "hex")

    fun hmac(
        algorithm: String,
        keyBytes: ByteArray,
        dataBytes: ByteArray,
        encoding: String = "hex",
    ): String {
        val normalizedAlg = when (algorithm.trim().uppercase(Locale.US)) {
            "SHA256", "SHA-256", "HMACSHA256", "HMAC-SHA256" -> "HmacSHA256"
            "SHA1", "SHA-1", "HMACSHA1", "HMAC-SHA1" -> "HmacSHA1"
            "SHA512", "SHA-512", "HMACSHA512", "HMAC-SHA512" -> "HmacSHA512"
            else -> algorithm
        }
        val safeKey = if (keyBytes.isEmpty()) ByteArray(1) else keyBytes
        val mac = Mac.getInstance(normalizedAlg)
        mac.init(SecretKeySpec(safeKey, normalizedAlg))
        return encodeDigest(mac.doFinal(dataBytes), encoding)
    }

    fun pbkdf2Sha256Base64(
        passwordB64: String,
        saltB64: String,
        iterations: Int,
        keyLengthBytes: Int,
    ): String {
        require(iterations > 0) { "PBKDF2 iterations must be positive" }
        require(keyLengthBytes > 0) { "PBKDF2 keyLengthBytes must be positive" }

        val passwordBytes = base64Decode(passwordB64)
        val saltBytes = base64Decode(saltB64)
        val mac = Mac.getInstance("HmacSHA256")
        val hmacKey = if (passwordBytes.isEmpty()) ByteArray(1) else passwordBytes
        mac.init(SecretKeySpec(hmacKey, "HmacSHA256"))

        val hLen = mac.macLength
        val blockCount = (keyLengthBytes + hLen - 1) / hLen
        val out = ByteArray(keyLengthBytes)
        var outOffset = 0

        for (blockIndex in 1..blockCount) {
            val blockSalt = ByteArray(saltBytes.size + 4)
            System.arraycopy(saltBytes, 0, blockSalt, 0, saltBytes.size)
            blockSalt[saltBytes.size] = ((blockIndex ushr 24) and 0xFF).toByte()
            blockSalt[saltBytes.size + 1] = ((blockIndex ushr 16) and 0xFF).toByte()
            blockSalt[saltBytes.size + 2] = ((blockIndex ushr 8) and 0xFF).toByte()
            blockSalt[saltBytes.size + 3] = (blockIndex and 0xFF).toByte()

            var u = mac.doFinal(blockSalt)
            val t = u.copyOf()
            for (iter in 2..iterations) {
                u = mac.doFinal(u)
                for (j in t.indices) {
                    t[j] = (t[j].toInt() xor u[j].toInt()).toByte()
                }
            }

            val toCopy = minOf(hLen, keyLengthBytes - outOffset)
            System.arraycopy(t, 0, out, outOffset, toCopy)
            outOffset += toCopy
        }

        return base64Encode(out)
    }

    fun hkdfSha256Base64(
        ikmBase64: String,
        saltBase64: String,
        infoUtf8: String,
        keyLengthBytes: Int,
    ): String {
        require(keyLengthBytes > 0 && keyLengthBytes <= 255 * 32) {
            "HKDF keyLengthBytes must be in 1..8160"
        }

        val ikm = base64Decode(ikmBase64)
        val rawSalt = if (saltBase64.isBlank()) ByteArray(0) else base64Decode(saltBase64)
        val actualSalt = if (rawSalt.isEmpty()) ByteArray(32) else rawSalt
        val infoBytes = infoUtf8.encodeToByteArray()

        val extractMac = Mac.getInstance("HmacSHA256")
        extractMac.init(SecretKeySpec(actualSalt, "HmacSHA256"))
        val prk = extractMac.doFinal(ikm)

        val expandMac = Mac.getInstance("HmacSHA256")
        expandMac.init(SecretKeySpec(prk, "HmacSHA256"))
        val hLen = expandMac.macLength
        val n = (keyLengthBytes + hLen - 1) / hLen
        val out = ByteArray(keyLengthBytes)
        var tPrev = ByteArray(0)
        var outOffset = 0

        for (counter in 1..n) {
            expandMac.reset()
            expandMac.update(tPrev)
            expandMac.update(infoBytes)
            expandMac.update(counter.toByte())
            tPrev = expandMac.doFinal()
            val toCopy = minOf(hLen, keyLengthBytes - outOffset)
            System.arraycopy(tPrev, 0, out, outOffset, toCopy)
            outOffset += toCopy
        }

        return base64Encode(out)
    }

    fun encodeDigest(bytes: ByteArray, encoding: String): String =
        when (encoding.trim().lowercase(Locale.US)) {
            "base64" -> base64Encode(bytes)
            "base64url", "base64-url" -> base64UrlEncode(bytes)
            "hex", "" -> bytes.joinToString(separator = "") { b -> "%02x".format(Locale.US, b) }
            else -> throw IllegalArgumentException("Unsupported digest encoding: $encoding")
        }

    fun decryptCbc(ciphertext: ByteArray, key: ByteArray, iv: ByteArray): ByteArray {
        require(key.size in setOf(16, 24, 32)) { "AES key must be 16, 24, or 32 bytes" }
        require(iv.size == 16) { "AES-CBC IV must be 16 bytes" }
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
        return cipher.doFinal(ciphertext)
    }

    fun encryptCbc(plaintext: ByteArray, key: ByteArray, iv: ByteArray): ByteArray {
        require(key.size in setOf(16, 24, 32)) { "AES key must be 16, 24, or 32 bytes" }
        require(iv.size == 16) { "AES-CBC IV must be 16 bytes" }
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
        return cipher.doFinal(plaintext)
    }

    fun decryptGcm(
        ciphertextWithTag: ByteArray,
        key: ByteArray,
        iv: ByteArray,
        aad: ByteArray? = null,
    ): ByteArray {
        require(key.size in setOf(16, 24, 32)) { "AES key must be 16, 24, or 32 bytes" }
        require(iv.size in 12..16) { "AES-GCM IV must be 12..16 bytes" }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
        if (aad != null) cipher.updateAAD(aad)
        return cipher.doFinal(ciphertextWithTag)
    }

    fun encryptGcm(
        plaintext: ByteArray,
        key: ByteArray,
        iv: ByteArray = ByteArray(12).also { secureRandom.nextBytes(it) },
        aad: ByteArray? = null,
    ): Pair<ByteArray, ByteArray> {
        require(key.size in setOf(16, 24, 32)) { "AES key must be 16, 24, or 32 bytes" }
        require(iv.size in 12..16) { "AES-GCM IV must be 12..16 bytes" }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
        if (aad != null) cipher.updateAAD(aad)
        return cipher.doFinal(plaintext) to iv
    }

    fun decryptCtr(ciphertext: ByteArray, key: ByteArray, iv: ByteArray): ByteArray {
        require(key.size in setOf(16, 24, 32)) { "AES key must be 16, 24, or 32 bytes" }
        require(iv.size == 16) { "AES-CTR IV must be 16 bytes" }
        val cipher = Cipher.getInstance("AES/CTR/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
        return cipher.doFinal(ciphertext)
    }

    fun encryptCtr(plaintext: ByteArray, key: ByteArray, iv: ByteArray): ByteArray {
        require(key.size in setOf(16, 24, 32)) { "AES key must be 16, 24, or 32 bytes" }
        require(iv.size == 16) { "AES-CTR IV must be 16 bytes" }
        val cipher = Cipher.getInstance("AES/CTR/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
        return cipher.doFinal(plaintext)
    }

    // Legacy addon stream protocols explicitly require AES-ECB decryption for upstream payload parity.
    @SuppressLint("GetInstance")
    fun decryptEcb(ciphertext: ByteArray, key: ByteArray): ByteArray {
        require(key.size in setOf(16, 24, 32)) { "AES key must be 16, 24, or 32 bytes" }
        val cipher = Cipher.getInstance("AES/ECB/PKCS5Padding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"))
        return cipher.doFinal(ciphertext)
    }

    fun aesDecryptBase64ToBytes(
        cipherBase64: String,
        keyBase64: String,
        ivBase64: String = "",
        mode: String = "AES-CBC",
    ): ByteArray {
        val cipherBytes = base64Decode(cipherBase64)
        val keyBytes = base64Decode(keyBase64)
        return when (mode.trim().uppercase(Locale.US)) {
            "AES-ECB", "ECB" -> decryptEcb(cipherBytes, keyBytes)
            "AES-GCM", "GCM" -> decryptGcm(cipherBytes, keyBytes, base64Decode(ivBase64))
            "AES-CTR", "CTR" -> decryptCtr(cipherBytes, keyBytes, base64Decode(ivBase64))
            "AES-CBC", "CBC" -> decryptCbc(cipherBytes, keyBytes, base64Decode(ivBase64))
            else -> throw IllegalArgumentException("Unsupported AES mode: $mode")
        }
    }

    fun aesDecryptBase64ToUtf8(
        cipherBase64: String,
        keyBase64: String,
        ivBase64: String = "",
        mode: String = "AES-CBC",
    ): String = aesDecryptBase64ToBytes(cipherBase64, keyBase64, ivBase64, mode).decodeToString()

    fun aesEncryptBase64(
        plainBase64: String,
        keyBase64: String,
        ivBase64: String,
        mode: String = "AES-GCM",
    ): String {
        val plainBytes = base64Decode(plainBase64)
        val keyBytes = base64Decode(keyBase64)
        val ivBytes = base64Decode(ivBase64)
        val out = when (mode.trim().uppercase(Locale.US)) {
            "AES-GCM", "GCM" -> encryptGcm(plainBytes, keyBytes, ivBytes).first
            "AES-CBC", "CBC" -> encryptCbc(plainBytes, keyBytes, ivBytes)
            "AES-CTR", "CTR" -> encryptCtr(plainBytes, keyBytes, ivBytes)
            else -> throw IllegalArgumentException("Unsupported AES encryption mode: $mode")
        }
        return base64Encode(out)
    }

    private fun readAllBytes(input: InputStream, initialCapacity: Int): ByteArray =
        ByteArrayOutputStream(initialCapacity.coerceAtLeast(64)).use { out ->
            val buffer = ByteArray(BUFFER_SIZE)
            while (true) {
                val read = input.read(buffer)
                if (read == -1) break
                out.write(buffer, 0, read)
            }
            out.toByteArray()
        }
}
