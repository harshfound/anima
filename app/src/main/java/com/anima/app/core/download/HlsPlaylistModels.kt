package com.anima.app.core.download

data class HlsVariant(
    val url: String,
    val width: Int = 0,
    val height: Int = 0,
    val bandwidth: Long = 0L,
    val audioGroupId: String? = null,
)

data class HlsAudioRendition(
    val groupId: String,
    val language: String = "und",
    val name: String = "",
    val uri: String,
    val isDefault: Boolean = false,
)

data class HlsMasterPlaylist(
    val variants: List<HlsVariant>,
    val audioRenditions: List<HlsAudioRendition>,
)

data class HlsKeySpec(
    val method: String,
    val uri: String? = null,
    val ivHex: String? = null,
)

data class HlsByteRange(
    val length: Long,
    val offset: Long,
)

data class HlsMapSpec(
    val uri: String,
    val byteRange: HlsByteRange? = null,
)

data class HlsSegmentSpec(
    val index: Int,
    val url: String,
    val durationSec: Double,
    val sequenceNumber: Long,
    val key: HlsKeySpec? = null,
    val map: HlsMapSpec? = null,
    val byteRange: HlsByteRange? = null,
)

data class HlsMediaPlaylist(
    val mediaSequence: Long,
    val totalDurationSec: Double,
    val segments: List<HlsSegmentSpec>,
)
