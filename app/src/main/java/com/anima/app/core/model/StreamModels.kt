package com.anima.app.core.model

import androidx.compose.runtime.Immutable
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.util.Locale

@Serializable
enum class AudioCategory {
    @SerialName("sub")
    SUB,

    @SerialName("dub")
    DUB,

    @SerialName("raw")
    RAW,
    ;

    val wireValue: String
        get() = name.lowercase(Locale.ROOT)

    fun toQueryCategory(): StreamQueryCategory = when (this) {
        SUB -> StreamQueryCategory.SUB
        DUB -> StreamQueryCategory.DUB
        RAW -> StreamQueryCategory.RAW
    }

    companion object {
        fun fromWire(value: String?): AudioCategory = when (value?.trim()?.lowercase(Locale.ROOT)) {
            "dub" -> DUB
            "raw" -> RAW
            else -> SUB
        }
    }
}

typealias PlayCategory = AudioCategory

@Serializable
enum class StreamQueryCategory {
    @SerialName("sub")
    SUB,

    @SerialName("dub")
    DUB,

    @SerialName("raw")
    RAW,

    @SerialName("all")
    ALL,
    ;

    val wireValue: String
        get() = name.lowercase(Locale.ROOT)

    companion object {
        fun fromWire(value: String?): StreamQueryCategory = when (value?.trim()?.lowercase(Locale.ROOT)) {
            "dub" -> DUB
            "raw" -> RAW
            "all" -> ALL
            else -> SUB
        }
    }
}

@Serializable
enum class StreamFormat {
    @SerialName("hls")
    HLS,

    @SerialName("mp4")
    MP4,

    @SerialName("dash")
    DASH,
}

@Serializable
enum class SubtitleFormat {
    @SerialName("ass")
    ASS,

    @SerialName("ssa")
    SSA,

    @SerialName("vtt")
    VTT,

    @SerialName("srt")
    SRT,
}

@Serializable
enum class SubtitleType {
    @SerialName("soft")
    SOFT,

    @SerialName("hard")
    HARD,

    @SerialName("dub")
    DUB,

    @SerialName("raw")
    RAW,
}

@Serializable
enum class StreamPresentation {
    @SerialName("softsub")
    SOFTSUB,

    @SerialName("hardsub")
    HARDSUB,

    @SerialName("dub")
    DUB,

    @SerialName("dual-audio")
    DUAL_AUDIO,

    @SerialName("multi-audio")
    MULTI_AUDIO,

    @SerialName("raw")
    RAW,
}

@Immutable
@Serializable
data class AudioTrackHint(
    val language: String,
    val label: String,
    val isDefault: Boolean = false,
)

@Immutable
@Serializable
data class StreamSource(
    val streamId: String = "",
    val url: String,
    val format: StreamFormat = StreamFormat.HLS,
    val quality: String = "auto",
    val codec: String? = null,
    val bitrate: Int? = null,
    val releaseTag: String? = null,
    val addonId: String,
    val providerAlias: String? = null,
    val server: String,
    val serverGroup: String? = null,
    val displayName: String? = null,
    val category: AudioCategory = AudioCategory.SUB,
    val subType: SubtitleType = SubtitleType.SOFT,
    val presentation: StreamPresentation = StreamPresentation.SOFTSUB,
    val audioLangs: List<String> = emptyList(),
    val burnedInSubLang: String? = null,
    val headers: Map<String, String> = emptyMap(),
    val audioTracks: List<AudioTrackHint> = emptyList(),
    val inlinePlaylist: String? = null,
    val expiresAtMs: Long? = null,
    val healthScore: Int = 500,
    val latencyMs: Long? = null,
) {
    val cleanDisplayLabel: String
        get() = displayName?.trim()?.takeIf { it.isNotEmpty() }
            ?: server.trim().ifBlank { "Server" }

    val uiTitle: String
        get() {
            val clean = cleanDisplayLabel
            val group = serverGroup?.trim()?.takeIf { it.isNotEmpty() }
            return if (group != null && !clean.equals(group, ignoreCase = true)) {
                "$group · $clean"
            } else {
                clean
            }
        }
}

@Immutable
@Serializable
data class SubtitleTrack(
    val url: String,
    val language: String,
    val label: String,
    val format: SubtitleFormat = SubtitleFormat.VTT,
    val isDefault: Boolean = false,
    val isForced: Boolean = false,
    val addonId: String? = null,
    val sourceAddonId: String? = null,
    val boundStreamId: String? = null,
    val isExternal: Boolean = false,
    val headers: Map<String, String> = emptyMap(),
    val fontUrls: List<String> = emptyList(),
)

@Immutable
@Serializable
data class StreamBundle(
    val sources: List<StreamSource> = emptyList(),
    val subtitles: List<SubtitleTrack> = emptyList(),
    val skipMarkers: List<SkipMarker> = emptyList(),
)
