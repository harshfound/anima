package com.anima.app.core.playback

import android.media.audiofx.LoudnessEnhancer
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import co.touchlab.kermit.Logger
import com.anima.app.core.model.StreamSource
import io.github.peerless2012.ass.media.AssHandler
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import com.anima.app.core.subtitle.PlayerSubtitleController
import com.anima.app.core.subtitle.SubtitleEngine

/**
 * Handles ExoPlayer video quality selection, audio track selection, in-pipeline dual-audio
 * switching, LoudnessEnhancer gain boost, and UI track option mapping.
 */
@OptIn(UnstableApi::class)
internal class PlayerTrackController(
    private val assHandler: AssHandler,
    private val subtitleController: PlayerSubtitleController,
    private val snapshot: MutableStateFlow<Media3PlaybackSnapshot>,
    private val isReleased: () -> Boolean,
) {
    private val log = Logger.withTag("PlayerTrackController")

    @Volatile
    var playerAudioLevel: Float = 1.0f
    private var loudnessEnhancer: LoudnessEnhancer? = null
    var addonNamesById: Map<String, String> = emptyMap()

    fun setPlayerAudioLevel(exoPlayer: ExoPlayer, level: Float) {
        if (isReleased()) return
        val clamped = level.coerceIn(0.0f, 1.5f)
        playerAudioLevel = clamped
        exoPlayer.volume = clamped.coerceIn(0.0f, 1.0f)
        applyLoudnessBoost(clamped)
        snapshot.update { it.copy(playerAudioLevel = clamped) }
    }

    fun attachLoudnessEnhancer(audioSessionId: Int) {
        if (isReleased() || audioSessionId == C.AUDIO_SESSION_ID_UNSET || audioSessionId == 0) return
        runCatching { loudnessEnhancer?.release() }
        loudnessEnhancer = runCatching { LoudnessEnhancer(audioSessionId) }.getOrNull()
        applyLoudnessBoost(playerAudioLevel)
    }

    fun releaseAudioEffects() {
        runCatching { loudnessEnhancer?.release() }
        loudnessEnhancer = null
    }

    fun selectQuality(exoPlayer: ExoPlayer, option: VideoQualityOption) {
        if (isReleased()) return
        runCatching {
            val builder = exoPlayer.trackSelectionParameters.buildUpon()
            if (option.isAuto || option.groupIndex < 0 || option.trackIndex < 0) {
                builder.clearOverridesOfType(C.TRACK_TYPE_VIDEO)
            } else {
                val videoGroups = exoPlayer.currentTracks.groups.filter { it.type == C.TRACK_TYPE_VIDEO }
                val targetGroup = videoGroups.getOrNull(option.groupIndex)
                if (targetGroup != null && option.trackIndex in 0 until targetGroup.length) {
                    builder.setOverrideForType(TrackSelectionOverride(targetGroup.mediaTrackGroup, option.trackIndex))
                    // Explicit user pick wins over the metered-data cap.
                    builder.setMaxVideoSize(Int.MAX_VALUE, Int.MAX_VALUE)
                    builder.setMaxVideoBitrate(Int.MAX_VALUE)
                }
            }
            exoPlayer.trackSelectionParameters = builder.build()
            snapshot.update { it.copy(activeQualityId = option.id) }
        }.onFailure { err ->
            log.w(err) { "Failed selecting video quality ${option.label}" }
        }
    }

    fun selectAudioTrack(exoPlayer: ExoPlayer, option: AudioTrackOption) {
        if (isReleased()) return
        runCatching {
            val builder = exoPlayer.trackSelectionParameters.buildUpon()
            val audioGroups = exoPlayer.currentTracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
            val targetGroup = audioGroups.getOrNull(option.groupIndex)
            if (targetGroup != null && option.trackIndex in 0 until targetGroup.length) {
                builder.setOverrideForType(TrackSelectionOverride(targetGroup.mediaTrackGroup, option.trackIndex))
            } else if (option.language.isNotBlank() && option.language != "und") {
                builder.clearOverridesOfType(C.TRACK_TYPE_AUDIO)
                builder.setPreferredAudioLanguage(option.language)
            }
            exoPlayer.trackSelectionParameters = builder.build()
            snapshot.update { it.copy(activeAudioTrackId = option.id) }
        }.onFailure { err ->
            log.w(err) { "Failed selecting audio track ${option.label}" }
        }
    }

    fun switchDualAudioTrack(exoPlayer: ExoPlayer, targetDub: Boolean): Boolean {
        if (isReleased()) return false
        val tracks = snapshot.value.audioTracks
        if (tracks.size < 2) return false
        val targets = if (targetDub) listOf("en", "eng") else listOf("ja", "jpn", "jp")
        val matched = tracks.firstOrNull { opt ->
            val norm = opt.language.trim().lowercase()
            targets.any { p -> norm == p || norm.startsWith("$p-") }
        } ?: return false

        subtitleController.activeIsDubMode = targetDub
        selectAudioTrack(exoPlayer, matched)

        val subs = snapshot.value.subtitles
        if (targetDub) {
            val forcedTrack = subs.firstOrNull {
                !it.isOff && (it.isForced || it.label.contains("sign", ignoreCase = true))
            }
            val fallbackSub = if (subtitleController.activeSubtitleStyle.subtitlesOnDub) {
                forcedTrack ?: subs.firstOrNull {
                    !it.isOff && SubtitleEngine.languagesMatch(it.language, subtitleController.activePreferredSubLang)
                } ?: subs.firstOrNull { !it.isOff }
            } else {
                forcedTrack ?: subs.firstOrNull { it.isOff }
            }
            if (fallbackSub != null) subtitleController.selectSubtitle(exoPlayer, fallbackSub)
        } else if (!subtitleController.userExplicitlyDisabledSubtitles) {
            val preferred = subs.firstOrNull {
                !it.isOff && SubtitleEngine.languagesMatch(it.language, subtitleController.activePreferredSubLang)
            } ?: subs.firstOrNull { !it.isOff }
            if (preferred != null) subtitleController.selectSubtitle(exoPlayer, preferred)
        }
        return true
    }

    fun rebuildTrackOptions(
        exoPlayer: ExoPlayer,
        tracks: Tracks,
        knownStreams: List<StreamSource>,
    ) {
        val mapped = runCatching {
            PlayerTrackMapper.mapTracks(
                tracks = tracks,
                selectionParams = exoPlayer.trackSelectionParameters,
                subtitleTrackMeta = subtitleController.currentSubtitleTrackMeta,
                allExternalSubtitles = subtitleController.rankedExternalSubtitles,
                preferredSubtitleLang = subtitleController.activePreferredSubLang,
                effectiveLibassEnabled = subtitleController.effectiveLibassEnabled(),
                knownStreams = knownStreams,
                addonNamesById = addonNamesById,
            )
        }.onFailure { err ->
            log.w(err) { "Failed mapping ExoPlayer tracks" }
        }.getOrNull() ?: return

        if (mapped.assTrackSelected && !mapped.isTextDisabled) {
            runCatching { assHandler.render?.setFontScale(subtitleController.activeSubtitleScale) }
        } else {
            subtitleController.resetAssRendererState()
        }

        val currentStream = snapshot.value.activeStream
        val hardsubOff = SubtitleEngine.shouldAutoDisableSoftSubtitles(
            currentStream,
            subtitleController.activePreferredSubLang,
        )

        if (!subtitleController.hasSelectedInitialSubtitle &&
            mapped.rawTextOptions.isNotEmpty() &&
            !mapped.isTextDisabled &&
            !hardsubOff &&
            !subtitleController.userExplicitlyDisabledSubtitles
        ) {
            val preferred = mapped.rawTextOptions.firstOrNull {
                SubtitleEngine.languagesMatch(it.language, subtitleController.activePreferredSubLang)
            } ?: mapped.rawTextOptions.firstOrNull()
            if (preferred != null && preferred.id != mapped.selectedSubtitleId) {
                subtitleController.hasSelectedInitialSubtitle = true
                subtitleController.selectSubtitle(exoPlayer, preferred)
                return
            }
            subtitleController.hasSelectedInitialSubtitle = true
        }

        snapshot.update {
            it.copy(
                qualities = mapped.qualities,
                activeQualityId = mapped.activeQualityId,
                audioTracks = mapped.audioTracks,
                activeAudioTrackId = mapped.activeAudioTrackId,
                subtitles = mapped.pickerSubtitles,
                otherSubtitles = mapped.otherPickerSubtitles,
                activeSubtitleId = if (mapped.isTextDisabled) PlayerTrackDefaults.SUBTITLE_OFF_ID else mapped.selectedSubtitleId,
                isLibassActive = !mapped.isTextDisabled && mapped.assTrackSelected,
                activeCues = if (mapped.isTextDisabled || mapped.assTrackSelected || mapped.selectedSubtitleId == PlayerTrackDefaults.SUBTITLE_OFF_ID) {
                    emptyList()
                } else {
                    it.activeCues
                },
            )
        }
    }

    private fun applyLoudnessBoost(level: Float) {
        val enhancer = loudnessEnhancer ?: return
        runCatching {
            if (level > 1.005f) {
                val boostFraction = ((level - 1.0f) / 0.5f).coerceIn(0f, 1f)
                enhancer.setTargetGain((boostFraction * 1200f).toInt())
                enhancer.enabled = true
            } else {
                enhancer.setTargetGain(0)
                enhancer.enabled = false
            }
        }
    }
}
