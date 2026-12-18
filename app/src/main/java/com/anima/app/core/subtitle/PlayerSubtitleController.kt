package com.anima.app.core.subtitle

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import co.touchlab.kermit.Logger
import com.anima.app.core.model.AssOverrideMode
import com.anima.app.core.model.StreamSource
import com.anima.app.core.model.SubtitleStyleConfig
import com.anima.app.core.model.SubtitleTrack
import com.anima.app.core.playback.Media3PlaybackSnapshot
import com.anima.app.core.playback.PlayerDataSourceRouter
import com.anima.app.core.playback.PlayerTrackDefaults
import com.anima.app.core.playback.SubtitleOption
import io.github.peerless2012.ass.media.AssHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/**
 * Manages subtitle track selection, ASS libass rendering state, style/delay updates,
 * local subtitle attachment, and delegates configuration/probe failover to [SubtitleTrackConfigurator].
 */
@OptIn(UnstableApi::class)
internal class PlayerSubtitleController(
    private val dataSourceRouter: PlayerDataSourceRouter,
    private val assHandler: AssHandler,
    private val snapshot: MutableStateFlow<Media3PlaybackSnapshot>,
    private val managerScope: CoroutineScope,
    private val isReleased: () -> Boolean,
    private val getCurrentPositionMs: () -> Long,
    private val onRequestPrepareSource: (StreamSource, Long) -> Unit,
) {
    private val log = Logger.withTag("PlayerSubtitleController")
    private val configurator = SubtitleTrackConfigurator(
        dataSourceRouter = dataSourceRouter,
        assHandler = assHandler,
        snapshot = snapshot,
        managerScope = managerScope,
        isReleased = isReleased,
        getCurrentPositionMs = getCurrentPositionMs,
        onRequestPrepareSource = onRequestPrepareSource,
    )

    var externalSubtitles: List<SubtitleTrack> = emptyList()

    var rankedExternalSubtitles: List<SubtitleTrack>
        get() = configurator.rankedExternalSubtitles
        set(value) { configurator.rankedExternalSubtitles = value }

    var selectedExternalSubtitleOverride: SubtitleTrack?
        get() = configurator.selectedExternalSubtitleOverride
        set(value) { configurator.selectedExternalSubtitleOverride = value }

    val failedSubtitleUrls: MutableSet<String>
        get() = configurator.failedSubtitleUrls

    val verifiedSubtitleUrls: MutableSet<String>
        get() = configurator.verifiedSubtitleUrls

    var currentPreparedSubConfigsCount: Int
        get() = configurator.currentPreparedSubConfigsCount
        set(value) { configurator.currentPreparedSubConfigsCount = value }

    var currentSubtitleTrackMeta: Map<String, SubtitleTrack>
        get() = configurator.currentSubtitleTrackMeta
        set(value) { configurator.currentSubtitleTrackMeta = value }

    var activePreferredSubLang: String = "en"
    var activeIsDubMode: Boolean = false
    var preferLibassSubtitles: Boolean = true
    var forceDisableGlAssFallback: Boolean = false
    var userExplicitlyDisabledSubtitles: Boolean = false
    var activeSubtitleDelayMs: Long = 0L
    var activeSubtitleScale: Float = 1.0f
    var activeSubtitleStyle: SubtitleStyleConfig = SubtitleStyleConfig()
    var hasSelectedInitialSubtitle: Boolean = false

    fun effectiveLibassEnabled(): Boolean =
        preferLibassSubtitles && !forceDisableGlAssFallback

    fun resetStateForNewMedia(
        subtitles: List<SubtitleTrack>,
        preferLibass: Boolean,
        preferredSubLang: String,
        isDubMode: Boolean,
        subtitlesDisabledByUser: Boolean,
        subtitleStyle: SubtitleStyleConfig,
    ) {
        configurator.reset()
        preferLibassSubtitles = preferLibass
        activePreferredSubLang = preferredSubLang.trim().ifBlank { "en" }
        activeSubtitleStyle = subtitleStyle
        activeSubtitleScale = subtitleStyle.fontScale.coerceIn(0.75f, 1.5f)
        activeIsDubMode = isDubMode
        userExplicitlyDisabledSubtitles = subtitlesDisabledByUser
        externalSubtitles = subtitles
        hasSelectedInitialSubtitle = false
    }

    fun cancelVerification() {
        configurator.cancelVerification()
    }

    fun resetAssRendererState() {
        runCatching {
            assHandler.render?.setTrack(null)
            assHandler.track?.clearEvent()
        }
    }

    fun updatePreferences(
        preferLibass: Boolean,
        preferredSubLang: String,
        subtitleStyle: SubtitleStyleConfig,
    ) {
        preferLibassSubtitles = preferLibass
        activePreferredSubLang = preferredSubLang.trim().ifBlank { "en" }
        updateSubtitleStyle(subtitleStyle, reloadAssIfActive = false)
        if (!preferLibass) {
            resetAssRendererState()
            snapshot.update { it.copy(isLibassActive = false) }
        }
    }

    fun updateSubtitleStyle(
        style: SubtitleStyleConfig,
        reloadAssIfActive: Boolean = true,
    ) {
        if (isReleased()) return
        val previous = activeSubtitleStyle
        activeSubtitleStyle = style
        activeSubtitleScale = style.fontScale.coerceIn(0.75f, 1.5f)
        runCatching { assHandler.render?.setFontScale(activeSubtitleScale) }
        if (previous.fontScale != activeSubtitleScale) {
            snapshot.update { it.copy(subtitleScale = activeSubtitleScale) }
        }
        val assParamsChanged = previous.assOverrideMode != style.assOverrideMode ||
            (style.assOverrideMode != AssOverrideMode.NATIVE && (
                previous.font != style.font ||
                    previous.color != style.color ||
                    previous.outlineWidthPx != style.outlineWidthPx ||
                    previous.dropShadowEnabled != style.dropShadowEnabled ||
                    previous.backgroundOpacity != style.backgroundOpacity ||
                    previous.bottomMarginDp != style.bottomMarginDp
                ))
        if (reloadAssIfActive && assParamsChanged && snapshot.value.isLibassActive) {
            val activeStream = snapshot.value.activeStream ?: return
            resetAssRendererState()
            onRequestPrepareSource(activeStream, getCurrentPositionMs())
        }
    }

    fun attachLocalSubtitle(uriString: String, displayName: String?) {
        if (isReleased() || uriString.isBlank()) return
        val guessedFormat = SubtitleEngine.inferFormatFromUrlOrMime(
            url = displayName ?: uriString,
            mimeType = null,
        )
        val localTrack = SubtitleTrack(
            url = uriString,
            language = activePreferredSubLang,
            label = displayName?.substringBeforeLast('.')?.takeIf { it.isNotBlank() } ?: "Local Subtitles",
            format = guessedFormat,
            addonId = "local",
        )
        userExplicitlyDisabledSubtitles = false
        selectedExternalSubtitleOverride = localTrack
        externalSubtitles = listOf(localTrack) + externalSubtitles.filterNot { it.url == uriString }
        rankedExternalSubtitles = externalSubtitles
        val activeStream = snapshot.value.activeStream ?: return
        hasSelectedInitialSubtitle = true
        resetAssRendererState()
        onRequestPrepareSource(activeStream, getCurrentPositionMs())
    }

    fun setSubtitleScale(scale: Float) {
        if (isReleased()) return
        val clamped = scale.coerceIn(0.6f, 1.8f)
        activeSubtitleScale = clamped
        activeSubtitleStyle = activeSubtitleStyle.copy(fontScale = clamped)
        runCatching { assHandler.render?.setFontScale(clamped) }
        snapshot.update { it.copy(subtitleScale = clamped) }
    }

    fun setSubtitleDelayMs(delayMs: Long) {
        if (isReleased()) return
        val clamped = delayMs.coerceIn(-5_000L, 5_000L)
        if (clamped == activeSubtitleDelayMs) return
        activeSubtitleDelayMs = clamped
        snapshot.update { it.copy(subtitleDelayMs = clamped) }
        val snap = snapshot.value
        val activeStream = snap.activeStream ?: return
        if (snap.activeSubtitleId != PlayerTrackDefaults.SUBTITLE_OFF_ID) {
            onRequestPrepareSource(activeStream, getCurrentPositionMs())
        }
    }

    fun selectSubtitle(exoPlayer: ExoPlayer, option: SubtitleOption) {
        if (isReleased()) return
        hasSelectedInitialSubtitle = true
        runCatching {
            val builder = exoPlayer.trackSelectionParameters.buildUpon()
            if (option.isOff) {
                userExplicitlyDisabledSubtitles = true
                resetAssRendererState()
                builder.clearOverridesOfType(C.TRACK_TYPE_TEXT)
                builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                exoPlayer.trackSelectionParameters = builder.build()
                snapshot.update {
                    it.copy(
                        activeSubtitleId = PlayerTrackDefaults.SUBTITLE_OFF_ID,
                        activeCues = emptyList(),
                        isLibassActive = false,
                    )
                }
                return
            }

            userExplicitlyDisabledSubtitles = false
            val targetExternal = option.externalTrack
            if (option.groupIndex == null && option.trackIndex == null && targetExternal != null) {
                selectedExternalSubtitleOverride = targetExternal
                val activeStream = snapshot.value.activeStream
                if (activeStream != null) {
                    if (targetExternal.fontUrls.isNotEmpty()) {
                        dataSourceRouter.prefetchSubtitleFonts(managerScope, listOf(targetExternal)) { name, bytes ->
                            assHandler.addFont(name, bytes)
                        }
                    }
                    onRequestPrepareSource(activeStream, getCurrentPositionMs())
                    return
                }
            }

            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            val textGroups = exoPlayer.currentTracks.groups.filter { it.type == C.TRACK_TYPE_TEXT }
            val groupIdx = option.groupIndex
            val trackIdx = option.trackIndex
            if (groupIdx != null && trackIdx != null && groupIdx in textGroups.indices) {
                val group = textGroups[groupIdx]
                if (trackIdx in 0 until group.length) {
                    builder.setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, trackIdx))
                }
            } else {
                builder.clearOverridesOfType(C.TRACK_TYPE_TEXT)
                if (option.language.isNotBlank() && option.language != "und") {
                    builder.setPreferredTextLanguage(option.language)
                }
            }
            exoPlayer.trackSelectionParameters = builder.build()

            val libassNow = option.isAss && effectiveLibassEnabled()
            if (!libassNow) {
                resetAssRendererState()
            } else {
                runCatching {
                    assHandler.track?.let { assHandler.render?.setTrack(it) }
                    assHandler.render?.setFontScale(activeSubtitleScale)
                }
            }
            snapshot.update {
                it.copy(
                    activeSubtitleId = option.id,
                    activeCues = if (libassNow) emptyList() else it.activeCues,
                    isLibassActive = libassNow,
                )
            }
        }.onFailure { err ->
            log.w(err) { "Failed selecting subtitle ${option.label}" }
        }
    }

    fun buildSubtitleConfigurations(
        source: StreamSource,
        subtitles: List<SubtitleTrack>,
    ): Pair<List<MediaItem.SubtitleConfiguration>, Boolean> =
        configurator.buildSubtitleConfigurations(
            source = source,
            subtitles = subtitles,
            activePreferredSubLang = activePreferredSubLang,
            activeIsDubMode = activeIsDubMode,
            preferLibass = effectiveLibassEnabled(),
            userExplicitlyDisabledSubtitles = userExplicitlyDisabledSubtitles,
            activeSubtitleStyle = activeSubtitleStyle,
            onResetInitialSubtitleSelection = { hasSelectedInitialSubtitle = false },
        )
}
