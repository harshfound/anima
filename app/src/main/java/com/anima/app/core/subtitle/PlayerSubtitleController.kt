package com.anima.app.core.subtitle

import androidx.annotation.OptIn
import androidx.core.net.toUri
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
import io.github.peerless2012.ass.media.AssHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.anima.app.core.playback.Media3PlaybackSnapshot
import com.anima.app.core.playback.PlayerDataSourceRouter
import com.anima.app.core.playback.PlayerTrackDefaults
import com.anima.app.core.playback.StreamSelector
import com.anima.app.core.playback.SubtitleOption

/**
 * Manages subtitle configuration building, track selection, ASS libass rendering state,
 * style/delay updates, local subtitle attachment, and dead-track probe failover.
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

    var externalSubtitles: List<SubtitleTrack> = emptyList()
    var rankedExternalSubtitles: List<SubtitleTrack> = emptyList()
    var selectedExternalSubtitleOverride: SubtitleTrack? = null
    val failedSubtitleUrls = hashSetOf<String>()
    val verifiedSubtitleUrls = hashSetOf<String>()

    var activePreferredSubLang: String = "en"
    var activeIsDubMode: Boolean = false
    var preferLibassSubtitles: Boolean = true
    var forceDisableGlAssFallback: Boolean = false
    var userExplicitlyDisabledSubtitles: Boolean = false
    var activeSubtitleDelayMs: Long = 0L
    var activeSubtitleScale: Float = 1.0f
    var activeSubtitleStyle: SubtitleStyleConfig = SubtitleStyleConfig()
    var hasSelectedInitialSubtitle: Boolean = false
    var currentPreparedSubConfigsCount: Int = 0
    var currentSubtitleTrackMeta: Map<String, SubtitleTrack> = emptyMap()

    private var subtitleVerifyJob: Job? = null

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
        subtitleVerifyJob?.cancel()
        preferLibassSubtitles = preferLibass
        activePreferredSubLang = preferredSubLang.trim().ifBlank { "en" }
        activeSubtitleStyle = subtitleStyle
        activeSubtitleScale = subtitleStyle.fontScale.coerceIn(0.75f, 1.5f)
        activeIsDubMode = isDubMode
        userExplicitlyDisabledSubtitles = subtitlesDisabledByUser
        externalSubtitles = subtitles
        rankedExternalSubtitles = emptyList()
        selectedExternalSubtitleOverride = null
        failedSubtitleUrls.clear()
        verifiedSubtitleUrls.clear()
        hasSelectedInitialSubtitle = false
    }

    fun cancelVerification() {
        subtitleVerifyJob?.cancel()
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
    ): Pair<List<MediaItem.SubtitleConfiguration>, Boolean> {
        val rankedSubtitles = SubtitleEngine.rankAndDeduplicate(
            tracks = subtitles,
            preferredLanguage = activePreferredSubLang,
            activeStreamId = source.streamId.takeIf { it.isNotBlank() },
            isDubMode = activeIsDubMode,
            preferLibass = effectiveLibassEnabled(),
            activeAddonId = source.addonId,
        )
        rankedExternalSubtitles = rankedSubtitles

        val hardsubOff = SubtitleEngine.shouldAutoDisableSoftSubtitles(source, activePreferredSubLang)
        val disableText = userExplicitlyDisabledSubtitles || hardsubOff
        val dubForcedMatch = rankedSubtitles.firstOrNull {
            SubtitleEngine.languagesMatch(it.language, activePreferredSubLang) &&
                (it.isForced || it.label.contains("sign", ignoreCase = true) || it.label.contains("song", ignoreCase = true))
        }
        val dubAutoOff = activeIsDubMode &&
            !activeSubtitleStyle.subtitlesOnDub &&
            selectedExternalSubtitleOverride == null &&
            dubForcedMatch == null

        val activeTrack: SubtitleTrack? = when {
            disableText || dubAutoOff -> null
            selectedExternalSubtitleOverride != null -> selectedExternalSubtitleOverride
            activeIsDubMode && dubForcedMatch != null -> dubForcedMatch
            else -> rankedSubtitles.firstOrNull { track ->
                track.url !in failedSubtitleUrls &&
                    SubtitleEngine.languagesMatch(track.language, activePreferredSubLang)
            } ?: rankedSubtitles.firstOrNull { it.url !in failedSubtitleUrls }
        }

        if (activeTrack == null) {
            dataSourceRouter.activeSubtitleFactoriesByUrl = emptyMap()
            currentSubtitleTrackMeta = emptyMap()
            currentPreparedSubConfigsCount = 0
            return emptyList<MediaItem.SubtitleConfiguration>() to (disableText || dubAutoOff)
        }

        dataSourceRouter.prefetchSubtitleFonts(managerScope, listOf(activeTrack)) { name, bytes ->
            assHandler.addFont(name, bytes)
        }

        val subId = "ext_active_${SubtitleEngine.normalizeLanguage(activeTrack.language)}_${activeTrack.format.name.lowercase()}"
        val parsedUri = activeTrack.url.toUri()
        val isLocalUri = parsedUri.scheme.equals("file", ignoreCase = true) ||
            parsedUri.scheme.equals("content", ignoreCase = true)

        dataSourceRouter.activeSubtitleFactoriesByUrl = mapOf(
            activeTrack.url to if (isLocalUri) {
                dataSourceRouter.localFileFactory
            } else {
                dataSourceRouter.buildStrictNetworkDataSourceFactory(
                    declaredHeaders = activeTrack.headers,
                    uri = activeTrack.url,
                )
            },
        )
        currentSubtitleTrackMeta = mapOf(subId to activeTrack)
        currentPreparedSubConfigsCount = 1

        if (!isLocalUri && activeTrack.url !in verifiedSubtitleUrls) {
            verifyActiveExternalSubtitleAsync(track = activeTrack, source = source)
        }

        val config = MediaItem.SubtitleConfiguration.Builder(parsedUri)
            .setId(subId)
            .setMimeType(SubtitleEngine.toMimeType(activeTrack.format))
            .setLanguage(SubtitleEngine.normalizeLanguage(activeTrack.language))
            .setLabel(SubtitleEngine.formatPickerLabel(activeTrack))
            .setSelectionFlags(if (activeTrack.isForced) C.SELECTION_FLAG_FORCED else C.SELECTION_FLAG_DEFAULT)
            .build()

        return listOf(config) to false
    }

    private fun verifyActiveExternalSubtitleAsync(
        track: SubtitleTrack,
        source: StreamSource,
    ) {
        subtitleVerifyJob?.cancel()
        subtitleVerifyJob = managerScope.launch {
            val ok = withContext(Dispatchers.IO) { dataSourceRouter.probeSubtitleUrl(track) }
            if (isReleased()) return@launch
            if (ok) {
                verifiedSubtitleUrls += track.url
                return@launch
            }
            log.w { "Subtitle probe failed for ${track.url}; checking backup preferred track" }
            failedSubtitleUrls += track.url
            if (selectedExternalSubtitleOverride?.url == track.url) {
                selectedExternalSubtitleOverride = null
            }
            val currentActive = snapshot.value.activeStream ?: return@launch
            if (StreamSelector.streamIdentityKey(currentActive) != StreamSelector.streamIdentityKey(source)) {
                return@launch
            }
            val backup = rankedExternalSubtitles.firstOrNull { candidate ->
                candidate.url !in failedSubtitleUrls &&
                    SubtitleEngine.languagesMatch(candidate.language, track.language)
            }
            if (backup != null) {
                selectedExternalSubtitleOverride = backup
                hasSelectedInitialSubtitle = false
                onRequestPrepareSource(currentActive, getCurrentPositionMs())
            }
        }
    }
}
