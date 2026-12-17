package com.anima.app.core.playback

import androidx.compose.runtime.Immutable
import androidx.media3.common.text.Cue
import com.anima.app.core.model.StreamSource

@Immutable
data class PlaybackProgressState(
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val bufferedPositionMs: Long = 0L,
)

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
