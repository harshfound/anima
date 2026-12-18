package com.anima.app.core.model

import kotlinx.serialization.Serializable

enum class DownloadStatus(val wireValue: String) {
    QUEUED("queued"),
    DOWNLOADING("downloading"),
    PAUSED("paused"),
    COMPLETED("completed"),
    FAILED("failed"),
    ;

    val isTerminal: Boolean
        get() = this == COMPLETED || this == FAILED

    val isActive: Boolean
        get() = this == QUEUED || this == DOWNLOADING

    companion object {
        fun fromWire(value: String?): DownloadStatus =
            entries.firstOrNull { it.wireValue.equals(value?.trim(), ignoreCase = true) } ?: QUEUED
    }
}

@Serializable
data class LocalSubtitleAsset(
    val label: String,
    val language: String? = null,
    val format: String = "VTT",
    val localPath: String,
    val originalUrl: String = "",
)

@Serializable
data class Mp4ChunkState(
    val id: Int,
    val startByte: Long,
    var currentByte: Long,
    val endByte: Long,
)

data class Mp4ProbeResult(
    val totalBytes: Long,
    val supportsByteRanges: Boolean,
    val contentType: String?,
)
