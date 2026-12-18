package com.anima.app.core.engine

import co.touchlab.kermit.Logger
import com.anima.app.core.common.sanitizeId
import java.io.File
import java.nio.ByteBuffer
import java.util.Locale

/**
 * Persists compiled QuickJS ES module bytecode per `(addonId, sourceSha256)`.
 */
class BytecodeCache(
    private val cacheRootDir: File,
    private val runtimeVersionTag: String = "quickjs-kt-1.1.3",
) {
    private val log = Logger.withTag("BytecodeCache")

    init {
        cacheRootDir.mkdirs()
    }

    fun get(addonId: String, sourceSha256: String): ByteArray? {
        val file = bytecodeFile(addonId, sourceSha256)
        if (!file.isFile) return null
        return runCatching {
            val raw = file.readBytes()
            val expectedHeader = headerBytes()
            if (raw.size <= expectedHeader.size) return null
            for (i in expectedHeader.indices) {
                if (raw[i] != expectedHeader[i]) {
                    log.w { "Bytecode version mismatch for $addonId; invalidating cache" }
                    file.delete()
                    return null
                }
            }
            raw.copyOfRange(expectedHeader.size, raw.size)
        }.onFailure { err ->
            log.w(err) { "Failed to read cached bytecode for $addonId" }
            file.delete()
        }.getOrNull()
    }

    fun put(addonId: String, sourceSha256: String, bytecode: ByteArray) {
        if (bytecode.isEmpty()) return
        val dir = addonDir(addonId).apply { mkdirs() }
        val target = bytecodeFile(addonId, sourceSha256)
        val tmp = File(dir, "${sourceSha256.lowercase(Locale.ROOT)}.qbc.tmp")
        val header = headerBytes()

        runCatching {
            tmp.outputStream().use { out ->
                out.write(header)
                out.write(bytecode)
            }
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
            pruneExcept(addonId, sourceSha256)
        }.onFailure { err ->
            log.w(err) { "Failed to persist bytecode cache for $addonId" }
            tmp.delete()
        }
    }

    fun invalidate(addonId: String) {
        addonDir(addonId).listFiles()?.forEach { it.delete() }
    }

    fun pruneExcept(addonId: String, activeSha256: String) {
        val keepName = "${activeSha256.lowercase(Locale.ROOT)}.qbc"
        addonDir(addonId).listFiles()?.forEach { file ->
            if (file.name != keepName) file.delete()
        }
    }

    private fun addonDir(addonId: String): File = File(cacheRootDir, addonId.sanitizeId())

    private fun bytecodeFile(addonId: String, sourceSha256: String): File =
        File(addonDir(addonId), "${sourceSha256.lowercase(Locale.ROOT)}.qbc")

    private fun headerBytes(): ByteArray {
        val tagBytes = runtimeVersionTag.encodeToByteArray()
        return ByteBuffer.allocate(MAGIC.size + 4 + tagBytes.size)
            .put(MAGIC)
            .putInt(tagBytes.size)
            .put(tagBytes)
            .array()
    }

    companion object {
        private val MAGIC = byteArrayOf('K'.code.toByte(), 'Q'.code.toByte(), 'B'.code.toByte(), 1)
    }
}
