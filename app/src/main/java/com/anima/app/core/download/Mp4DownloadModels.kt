package com.anima.app.core.download

import kotlinx.serialization.Serializable

@Serializable
data class Mp4ChunkState(
    val id: Int,
    val startByte: Long,
    var currentByte: Long,
    val endByte: Long,
)

@Serializable
internal data class Mp4Checkpoint(
    val url: String,
    val totalBytes: Long,
    val chunks: List<Mp4ChunkState>,
)

data class Mp4ProbeResult(
    val totalBytes: Long,
    val supportsByteRanges: Boolean,
    val contentType: String?,
)
