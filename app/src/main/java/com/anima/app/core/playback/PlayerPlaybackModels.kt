package com.anima.app.core.playback

import androidx.annotation.OptIn
import androidx.compose.runtime.Immutable
import androidx.media3.common.text.Cue
import androidx.media3.common.util.UnstableApi
import com.anima.app.core.model.PlayCategory
import com.anima.app.core.model.StreamSource
import com.anima.app.core.model.SubtitleFormat
import com.anima.app.core.model.SubtitleTrack

object PlayerTrackDefaults {
    const val QUALITY_AUTO_ID = "quality_auto"
    const val SUBTITLE_OFF_ID = "subtitle_off"
}

/**
 * Locked cross-module contract for launching playback from Home, Details, or Library.
 */
@Immutable
data class PlayerLaunchArgs(
    val animeId: String,
    val episodeNumber: Int,
    val episodeId: String? = null,
    val category: PlayCategory = PlayCategory.SUB,
    val resumePositionMs: Long? = null,
    val forceOnline: Boolean = false,
    val openServersSheet: Boolean = false,
)

@Immutable
data class VideoQualityOption(
    val id: String,
    val label: String,
    val width: Int = 0,
    val height: Int = 0,
    val bitrate: Int = 0,
    val groupIndex: Int = -1,
    val trackIndex: Int = -1,
    val isAuto: Boolean = false,
)

enum class SubtitleTrackKind(val displayName: String) {
    FULL("Full"),
    SDH("SDH / CC"),
    SIGNS_AND_SONGS("Signs & Songs"),
}

@Immutable
data class SubtitleOption(
    val id: String,
    val label: String,
    val language: String,
    val format: SubtitleFormat? = null,
    val addonId: String? = null,
    val kind: SubtitleTrackKind = SubtitleTrackKind.FULL,
    val originLabel: String? = null,
    val isAss: Boolean = false,
    val isForced: Boolean = false,
    val isExternal: Boolean = false,
    val isOff: Boolean = false,
    val groupIndex: Int? = null,
    val trackIndex: Int? = null,
    val externalTrack: SubtitleTrack? = null,
)

@Immutable
data class StreamBadge(
    val text: String,
    val emphasized: Boolean = false,
)

@Immutable
data class AudioTrackOption(
    val id: String,
    val label: String,
    val language: String,
    val channels: Int = 0,
    val isDefault: Boolean = false,
    val groupIndex: Int = -1,
    val trackIndex: Int = -1,
)

@Immutable
data class PlaybackProgressState(
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val bufferedPositionMs: Long = 0L,
)

@OptIn(UnstableApi::class)
@Immutable
data class Media3PlaybackSnapshot(
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val videoAspectRatio: Float = 16f / 9f,
    val playerAudioLevel: Float = 1.0f,
    val playbackSpeed: Float = 1.0f,
    val activeStream: StreamSource? = null,
    val qualities: List<VideoQualityOption> = emptyList(),
    val activeQualityId: String = PlayerTrackDefaults.QUALITY_AUTO_ID,
    val audioTracks: List<AudioTrackOption> = emptyList(),
    val activeAudioTrackId: String? = null,
    val subtitles: List<SubtitleOption> = emptyList(),
    val otherSubtitles: List<SubtitleOption> = emptyList(),
    val activeSubtitleId: String = PlayerTrackDefaults.SUBTITLE_OFF_ID,
    val activeCues: List<Cue> = emptyList(),
    val isLibassActive: Boolean = false,
    val subtitleDelayMs: Long = 0L,
    val subtitleScale: Float = 1.0f,
    val waitingForNetwork: Boolean = false,
    val errorMessage: String? = null,
)

sealed interface PlayerManagerEvent {
    data class Failover(
        val fromServer: String,
        val toServer: String,
        val reason: String,
    ) : PlayerManagerEvent

    data object EpisodeEnded : PlayerManagerEvent
    data object StreamsExpired : PlayerManagerEvent
    data class AllSourcesFailed(val message: String) : PlayerManagerEvent
}
