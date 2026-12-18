package com.anima.app.core.download

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.math.BigInteger
import com.anima.app.core.playback.StreamSelector
import java.util.Locale

/**
 * Pure RFC 8216 HLS master/media playlist parser handling demuxed `#EXT-X-MEDIA:TYPE=AUDIO`,
 * `#EXT-X-KEY` (AES-128 + IV), `#EXT-X-MAP` (fMP4 init boxes), `#EXT-X-BYTERANGE`,
 * and pre-download size estimation.
 */
object HlsPlaylistParser {

    private val resolutionAttrRegex = Regex("""RESOLUTION=(\d+)x(\d+)""", RegexOption.IGNORE_CASE)
    private val bandwidthAttrRegex = Regex("""(?:AVERAGE-)?BANDWIDTH=(\d+)""", RegexOption.IGNORE_CASE)
    private val attrRegex = Regex("""([A-Z0-9-]+)=("[^"]*"|[^,]*)""")

    fun isMasterPlaylist(text: String): Boolean =
        text.contains("#EXT-X-STREAM-INF", ignoreCase = true)

    fun parseMasterPlaylist(masterUrl: String, text: String): HlsMasterPlaylist {
        val lines = text.replace("\r\n", "\n").split('\n')
        val variants = mutableListOf<HlsVariant>()
        val audios = mutableListOf<HlsAudioRendition>()

        var i = 0
        while (i < lines.size) {
            val line = lines[i].trim()
            when {
                line.startsWith("#EXT-X-MEDIA:", ignoreCase = true) -> {
                    val attrs = parseAttributes(line.substringAfter(':'))
                    if (attrs["TYPE"].equals("AUDIO", ignoreCase = true)) {
                        val rawUri = attrs["URI"]?.takeIf { it.isNotBlank() }
                        val groupId = attrs["GROUP-ID"].orEmpty()
                        if (rawUri != null && groupId.isNotBlank()) {
                            audios += HlsAudioRendition(
                                groupId = groupId,
                                language = attrs["LANGUAGE"].orEmpty().ifBlank { "und" },
                                name = attrs["NAME"].orEmpty(),
                                uri = resolveUrl(masterUrl, rawUri),
                                isDefault = attrs["DEFAULT"].equals("YES", ignoreCase = true) ||
                                    attrs["AUTOSELECT"].equals("YES", ignoreCase = true),
                            )
                        }
                    }
                }

                line.startsWith("#EXT-X-STREAM-INF:", ignoreCase = true) -> {
                    val attrs = parseAttributes(line.substringAfter(':'))
                    val resMatch = resolutionAttrRegex.find(line)
                    val width = resMatch?.groupValues?.get(1)?.toIntOrNull() ?: 0
                    val height = resMatch?.groupValues?.get(2)?.toIntOrNull() ?: 0
                    val bandwidth = attrs["BANDWIDTH"]?.toLongOrNull()
                        ?: attrs["AVERAGE-BANDWIDTH"]?.toLongOrNull()
                        ?: bandwidthAttrRegex.find(line)?.groupValues?.get(1)?.toLongOrNull()
                        ?: 0L
                    val audioGroup = attrs["AUDIO"]?.takeIf { it.isNotBlank() }

                    var j = i + 1
                    while (j < lines.size && (lines[j].isBlank() || lines[j].trim().startsWith("#"))) {
                        j++
                    }
                    if (j < lines.size) {
                        val variantUri = lines[j].trim()
                        if (variantUri.isNotEmpty()) {
                            variants += HlsVariant(
                                url = resolveUrl(masterUrl, variantUri),
                                width = width,
                                height = height,
                                bandwidth = bandwidth,
                                audioGroupId = audioGroup,
                            )
                        }
                        i = j
                    }
                }
            }
            i++
        }

        return HlsMasterPlaylist(variants = variants, audioRenditions = audios)
    }

    fun pickBestVariant(variants: List<HlsVariant>, preferredQuality: String?): HlsVariant? {
        if (variants.isEmpty()) return null
        val targetHeight = StreamSelector.parseQualityHeight(preferredQuality)
        if (targetHeight == null) {
            return variants.maxWithOrNull(
                compareBy<HlsVariant> { it.height }.thenBy { it.bandwidth },
            )
        }
        val atOrBelow = variants.filter { it.height in 1..targetHeight }
        if (atOrBelow.isNotEmpty()) {
            return atOrBelow.maxWithOrNull(compareBy<HlsVariant> { it.height }.thenBy { it.bandwidth })
        }
        val above = variants.filter { it.height > targetHeight }
        if (above.isNotEmpty()) {
            return above.minWithOrNull(compareBy<HlsVariant> { it.height }.thenByDescending { it.bandwidth })
        }
        return variants.maxByOrNull { it.bandwidth }
    }

    fun pickAudioRendition(
        renditions: List<HlsAudioRendition>,
        audioGroupId: String?,
        preferEnglish: Boolean,
    ): HlsAudioRendition? {
        val groupMatched = if (audioGroupId.isNullOrBlank()) {
            renditions
        } else {
            renditions.filter { it.groupId == audioGroupId }.ifEmpty { renditions }
        }
        if (groupMatched.isEmpty()) return null
        val targetPrefixes = if (preferEnglish) listOf("en", "eng") else listOf("ja", "jpn", "jp")
        return groupMatched.firstOrNull { ren ->
            val lang = ren.language.trim().lowercase(Locale.ROOT)
            targetPrefixes.any { lang == it || lang.startsWith("$it-") }
        } ?: groupMatched.firstOrNull { it.isDefault } ?: groupMatched.first()
    }

    fun parseMediaPlaylist(playlistUrl: String, text: String): HlsMediaPlaylist {
        val lines = text.replace("\r\n", "\n").split('\n')
        var mediaSequence = 0L
        var currentKey: HlsKeySpec? = null
        var currentMap: HlsMapSpec? = null
        var pendingDuration = 0.0
        var pendingByteRange: HlsByteRange? = null
        var lastRangeEnd = 0L
        var totalDuration = 0.0
        val segments = mutableListOf<HlsSegmentSpec>()

        for (raw in lines) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            when {
                line.startsWith("#EXT-X-MEDIA-SEQUENCE:", ignoreCase = true) -> {
                    mediaSequence = line.substringAfter(':').trim().toLongOrNull() ?: 0L
                }

                line.startsWith("#EXT-X-KEY:", ignoreCase = true) -> {
                    val attrs = parseAttributes(line.substringAfter(':'))
                    val method = attrs["METHOD"]?.uppercase(Locale.ROOT).orEmpty()
                    currentKey = if (method == "NONE" || method.isBlank()) {
                        null
                    } else {
                        val rawUri = attrs["URI"]?.takeIf { it.isNotBlank() }
                        HlsKeySpec(
                            method = method,
                            uri = rawUri?.let { resolveUrl(playlistUrl, it) },
                            ivHex = attrs["IV"],
                        )
                    }
                }

                line.startsWith("#EXT-X-MAP:", ignoreCase = true) -> {
                    val attrs = parseAttributes(line.substringAfter(':'))
                    val rawUri = attrs["URI"]?.takeIf { it.isNotBlank() }
                    if (rawUri != null) {
                        currentMap = HlsMapSpec(
                            uri = resolveUrl(playlistUrl, rawUri),
                            byteRange = attrs["BYTERANGE"]?.let { parseByteRange(it, 0L) },
                        )
                    }
                }

                line.startsWith("#EXTINF:", ignoreCase = true) -> {
                    pendingDuration = line.substringAfter(':').substringBefore(',').trim().toDoubleOrNull() ?: 0.0
                }

                line.startsWith("#EXT-X-BYTERANGE:", ignoreCase = true) -> {
                    val parsed = parseByteRange(line.substringAfter(':').trim(), lastRangeEnd)
                    if (parsed != null) {
                        pendingByteRange = parsed
                        lastRangeEnd = parsed.offset + parsed.length
                    }
                }

                !line.startsWith("#") -> {
                    val idx = segments.size
                    val segUrl = resolveUrl(playlistUrl, line)
                    segments += HlsSegmentSpec(
                        index = idx,
                        url = segUrl,
                        durationSec = pendingDuration,
                        sequenceNumber = mediaSequence + idx,
                        key = currentKey,
                        map = currentMap,
                        byteRange = pendingByteRange,
                    )
                    totalDuration += pendingDuration
                    pendingDuration = 0.0
                    pendingByteRange = null
                }
            }
        }

        return HlsMediaPlaylist(
            mediaSequence = mediaSequence,
            totalDurationSec = totalDuration,
            segments = segments,
        )
    }

    fun deriveAes128Iv(ivHex: String?, sequenceNumber: Long): ByteArray {
        val cleaned = ivHex?.trim()?.removePrefix("0x")?.removePrefix("0X")?.takeIf { it.isNotEmpty() }
        if (cleaned != null) {
            val padded = cleaned.padStart(32, '0').takeLast(32)
            return ByteArray(16) { idx ->
                padded.substring(idx * 2, idx * 2 + 2).toInt(16).toByte()
            }
        }
        val seqBytes = BigInteger.valueOf(sequenceNumber).toByteArray()
        val iv = ByteArray(16)
        val copyLen = minOf(seqBytes.size, 16)
        System.arraycopy(seqBytes, seqBytes.size - copyLen, iv, 16 - copyLen, copyLen)
        return iv
    }

    fun estimateBytesFromBandwidth(totalDurationSec: Double, bandwidthBps: Long): Long? {
        if (totalDurationSec <= 0.0 || bandwidthBps <= 0L) return null
        return ((totalDurationSec * bandwidthBps) / 8.0).toLong().takeIf { it > 0L }
    }

    fun resolveUrl(baseUrl: String, ref: String): String {
        val trimmed = ref.trim()
        if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true) ||
            trimmed.startsWith("file://", ignoreCase = true) ||
            trimmed.startsWith("data:", ignoreCase = true)
        ) {
            return trimmed
        }
        val parsedBase = baseUrl.toHttpUrlOrNull() ?: return trimmed
        return parsedBase.resolve(trimmed)?.toString() ?: trimmed
    }

    private fun parseAttributes(raw: String): Map<String, String> {
        val map = LinkedHashMap<String, String>()
        attrRegex.findAll(raw).forEach { match ->
            val key = match.groupValues[1].uppercase(Locale.ROOT)
            val value = match.groupValues[2].trim().removeSurrounding("\"")
            map[key] = value
        }
        return map
    }

    private fun parseByteRange(spec: String, defaultOffset: Long): HlsByteRange? {
        val parts = spec.split('@')
        val len = parts.firstOrNull()?.toLongOrNull()?.takeIf { it > 0L } ?: return null
        val offset = parts.getOrNull(1)?.toLongOrNull() ?: defaultOffset
        return HlsByteRange(length = len, offset = offset)
    }
}
