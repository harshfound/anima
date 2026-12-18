package com.anima.app.core.subtitle

import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import co.touchlab.kermit.Logger
import com.anima.app.core.model.StreamSource
import com.anima.app.core.model.SubtitleStyleConfig
import com.anima.app.core.model.SubtitleTrack
import com.anima.app.core.playback.Media3PlaybackSnapshot
import com.anima.app.core.playback.PlayerDataSourceRouter
import com.anima.app.core.playback.StreamSelector
import io.github.peerless2012.ass.media.AssHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import java.util.Locale

/**
 * Builds Media3 [MediaItem.SubtitleConfiguration] entries from ranked external tracks and
 * runs asynchronous background URL verification with backup-track failover.
 */
@OptIn(UnstableApi::class)
internal class SubtitleTrackConfigurator(
    private val dataSourceRouter: PlayerDataSourceRouter,
    private val assHandler: AssHandler,
    private val snapshot: MutableStateFlow<Media3PlaybackSnapshot>,
    private val managerScope: CoroutineScope,
    private val isReleased: () -> Boolean,
    private val getCurrentPositionMs: () -> Long,
    private val onRequestPrepareSource: (StreamSource, Long) -> Unit,
) {
    private val log = Logger.withTag("SubtitleTrackConfigurator")
    private var subtitleVerifyJob: Job? = null

    val failedSubtitleUrls: MutableSet<String> = ConcurrentHashMap.newKeySet()
    val verifiedSubtitleUrls: MutableSet<String> = ConcurrentHashMap.newKeySet()

    var rankedExternalSubtitles: List<SubtitleTrack> = emptyList()
    var selectedExternalSubtitleOverride: SubtitleTrack? = null
    var currentPreparedSubConfigsCount: Int = 0
    var currentSubtitleTrackMeta: Map<String, SubtitleTrack> = emptyMap()

    fun cancelVerification() {
        subtitleVerifyJob?.cancel()
    }

    fun reset() {
        subtitleVerifyJob?.cancel()
        rankedExternalSubtitles = emptyList()
        selectedExternalSubtitleOverride = null
        failedSubtitleUrls.clear()
        verifiedSubtitleUrls.clear()
        currentPreparedSubConfigsCount = 0
        currentSubtitleTrackMeta = emptyMap()
    }

    fun buildSubtitleConfigurations(
        source: StreamSource,
        subtitles: List<SubtitleTrack>,
        activePreferredSubLang: String,
        activeIsDubMode: Boolean,
        preferLibass: Boolean,
        userExplicitlyDisabledSubtitles: Boolean,
        activeSubtitleStyle: SubtitleStyleConfig,
        onResetInitialSubtitleSelection: () -> Unit,
    ): Pair<List<MediaItem.SubtitleConfiguration>, Boolean> {
        val rankedSubtitles = SubtitleEngine.rankAndDeduplicate(
            tracks = subtitles,
            preferredLanguage = activePreferredSubLang,
            activeStreamId = source.streamId.takeIf { it.isNotBlank() },
            isDubMode = activeIsDubMode,
            preferLibass = preferLibass,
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

        val subId = "ext_active_${SubtitleEngine.normalizeLanguage(activeTrack.language)}_${activeTrack.format.name.lowercase(Locale.ROOT)}"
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
            verifyActiveExternalSubtitleAsync(
                track = activeTrack,
                source = source,
                onResetInitialSubtitleSelection = onResetInitialSubtitleSelection,
            )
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
        onResetInitialSubtitleSelection: () -> Unit,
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
                onResetInitialSubtitleSelection()
                onRequestPrepareSource(currentActive, getCurrentPositionMs())
            }
        }
    }
}
