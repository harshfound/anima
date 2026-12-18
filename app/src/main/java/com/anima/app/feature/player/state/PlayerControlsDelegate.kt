package com.anima.app.feature.player.state

import co.touchlab.kermit.Logger
import com.anima.app.core.data.CanonicalIdHelper
import com.anima.app.core.datastore.UserPreferencesStore
import com.anima.app.core.model.AudioCategory
import com.anima.app.core.model.PlayCategory
import com.anima.app.core.model.StreamSource
import com.anima.app.core.model.SubtitleStyleConfig
import com.anima.app.core.download.AnimaDownloadStore
import com.anima.app.core.playback.AudioTrackOption
import com.anima.app.core.playback.Media3PlayerManager
import com.anima.app.core.playback.PlayerLaunchArgs
import com.anima.app.core.playback.StreamFormatting
import com.anima.app.core.subtitle.SubtitleEngine
import com.anima.app.core.playback.SubtitleOption
import com.anima.app.core.playback.VideoQualityOption
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale

internal class PlayerControlsDelegate(
    private val session: PlayerSessionData,
    private val uiState: MutableStateFlow<PlayerUiState>,
    private val effects: Channel<PlayerEffect>,
    private val playerManager: Media3PlayerManager,
    private val preferencesStore: UserPreferencesStore,
    private val downloadStore: AnimaDownloadStore?,
    private val progressCoordinator: PlayerProgressCoordinator,
    private val streamCoordinator: PlayerStreamSessionCoordinator,
    private val onShowBanner: (String) -> Unit,
    private val onReResolveCategory: (PlayerLaunchArgs, Long) -> Unit,
    private val onCategoryDownloadObserve: (com.anima.app.core.model.CanonicalIds, Int, PlayCategory) -> Unit,
) {
    private val log = Logger.withTag("PlayerControls")

    fun setSubFilterMode(mode: SubFilterMode) {
        uiState.update { state ->
            val filtered = streamCoordinator.applyCategoryAndSubFilter(session.sessionStreams, state.category, mode)
            state.copy(
                subFilterMode = mode,
                streams = filtered,
                providerGroups = streamCoordinator.rebuildGroups(
                    addons = state.availableAddons,
                    streams = filtered,
                    activeStream = state.activeStream,
                    subtitles = session.sessionSubtitles,
                    loadingAddonIds = session.sessionLoadingAddons,
                ),
            )
        }
    }

    fun selectAudioTrack(scope: CoroutineScope, option: AudioTrackOption) {
        runCatching {
            playerManager.selectAudioTrack(option)
            val norm = option.language.trim().lowercase(Locale.ROOT)
            val isEn = norm == "en" || norm == "eng" || norm.startsWith("en-")
            val isJa = norm == "ja" || norm == "jpn" || norm == "jp"
            if (isEn || isJa) {
                val ids = session.resolvedIds ?: session.currentArgs?.let { CanonicalIdHelper.canonicalize(it.animeId) }
                if (ids != null) {
                    progressCoordinator.persistPerAnimePrefs(scope, ids, audioLang = if (isEn) "en" else "ja")
                }
                uiState.update { it.copy(category = if (isEn) PlayCategory.DUB else PlayCategory.SUB) }
            }
            onShowBanner("Audio: ${option.label}")
        }.onFailure { err ->
            log.w(err) { "Audio selection failed for ${option.label}" }
            effects.trySend(PlayerEffect.ShowToast("Unable to switch audio track"))
        }
        uiState.update { it.copy(activeDrawer = PlaybackDrawer.NONE) }
    }

    fun selectStream(scope: CoroutineScope, stream: StreamSource) {
        val isDub = uiState.value.category == PlayCategory.DUB
        playerManager.switchToSource(source = stream, isDubMode = isDub, preservePosition = true)
        uiState.update { state ->
            state.copy(
                activeDrawer = PlaybackDrawer.NONE,
                activeAddonId = stream.addonId,
                activeAddonName = session.addonById[stream.addonId]?.name ?: stream.addonId,
                isAutoBestStream = false,
                switchingStreamUrl = stream.url,
                providerGroups = streamCoordinator.rebuildGroups(
                    addons = state.availableAddons,
                    streams = state.streams,
                    activeStream = stream,
                    subtitles = state.subtitles.mapNotNull { it.externalTrack },
                    loadingAddonIds = state.providerGroups.filter { it.isLoading }.mapTo(HashSet()) { it.addonId },
                ),
            )
        }
        val cleanAddon = StreamFormatting.addonDisplayName(session.addonById[stream.addonId]?.name, stream.addonId)
        onShowBanner("$cleanAddon · ${StreamFormatting.formatStreamTitle(stream)}")
        val ids = session.resolvedIds ?: session.currentArgs?.let { CanonicalIdHelper.canonicalize(it.animeId) }
        if (ids != null) {
            progressCoordinator.persistPerAnimePrefs(
                scope = scope,
                ids = ids,
                addonId = stream.addonId,
                server = stream.server,
                presentation = stream.presentation.name,
                audioLang = if (isDub) "en" else "ja",
            )
        }
    }

    fun selectAutoBestStream() {
        val state = uiState.value
        val topStream = streamCoordinator.applyCategoryAndSubFilter(
            sources = session.sessionStreams,
            category = state.category,
            subFilterMode = state.subFilterMode,
        ).firstOrNull() ?: return
        playerManager.switchToSource(source = topStream, isDubMode = state.category == PlayCategory.DUB, preservePosition = true)
        uiState.update {
            it.copy(
                activeDrawer = PlaybackDrawer.NONE,
                activeAddonId = topStream.addonId,
                activeAddonName = session.addonById[topStream.addonId]?.name ?: topStream.addonId,
                isAutoBestStream = true,
            )
        }
        onShowBanner("Auto-Best: ${StreamFormatting.formatStreamTitle(topStream)}")
    }

    fun switchCategory(scope: CoroutineScope, newCategory: PlayCategory) {
        val state = uiState.value
        if (state.category == newCategory) {
            uiState.update { it.copy(activeDrawer = PlaybackDrawer.NONE) }
            return
        }
        val currentPos = playerManager.currentPlaybackPositionMs()
        val args = (session.currentArgs ?: return).copy(
            category = newCategory,
            episodeId = session.currentEpisodeMeta?.id ?: session.currentArgs?.episodeId,
            resumePositionMs = currentPos,
        )
        session.currentArgs = args
        uiState.update { it.copy(activeDrawer = PlaybackDrawer.NONE) }

        val ids = session.resolvedIds ?: CanonicalIdHelper.canonicalize(state.animeId)
        onCategoryDownloadObserve(ids, state.episodeNumber, newCategory)
        scope.launch { preferencesStore.setPreferredCategory(newCategory) }
        progressCoordinator.persistPerAnimePrefs(
            scope = scope,
            ids = ids,
            audioLang = when (newCategory) {
                PlayCategory.DUB -> "en"
                PlayCategory.SUB, PlayCategory.RAW -> "ja"
            },
        )

        val nextFilter = if (newCategory == PlayCategory.SUB) state.subFilterMode else SubFilterMode.ALL
        val matching = streamCoordinator.applyCategoryAndSubFilter(session.sessionStreams, newCategory, nextFilter)
        uiState.update {
            it.copy(
                category = newCategory,
                subFilterMode = nextFilter,
                streams = matching,
                providerGroups = streamCoordinator.rebuildGroups(
                    addons = it.availableAddons,
                    streams = matching,
                    activeStream = it.activeStream,
                    subtitles = session.sessionSubtitles,
                    loadingAddonIds = session.sessionLoadingAddons,
                ),
            )
        }

        val targetDub = newCategory == PlayCategory.DUB
        if (session.resolvedEpisodeNumberForStreams == state.episodeNumber &&
            playerManager.switchDualAudioTrack(targetDub)
        ) {
            onShowBanner(if (targetDub) "Switched audio to Dub" else "Switched audio to Sub")
            return
        }

        if (session.resolvedEpisodeNumberForStreams == state.episodeNumber && matching.isNotEmpty()) {
            playerManager.loadSources(
                sources = matching,
                subtitles = session.sessionSubtitles.toList(),
                title = "${uiState.value.animeTitle} - Ep ${state.episodeNumber}",
                startPositionMs = currentPos,
                isDubMode = targetDub,
                preferLibass = session.currentPrefs.preferLibassSubtitles,
                preferredSubLang = uiState.value.preferredSubtitleLang,
                subtitlesDisabledByUser = session.subtitlesExplicitlyOff,
            )
            uiState.update { it.copy(isLoading = false, errorMessage = null, activeAddonId = matching.first().addonId) }
            onShowBanner("Switched to ${if (targetDub) "DUB" else "SUB"}")
            return
        }

        if (session.resolvedEpisodeNumberForStreams == state.episodeNumber && !state.isResolvingStreams) {
            val label = if (targetDub) "Dub" else "Sub"
            onShowBanner("No $label streams found for Episode ${state.episodeNumber}")
            if (state.activeStream == null) {
                uiState.update { it.copy(errorMessage = "No $label streams available for Episode ${state.episodeNumber}.") }
            }
            return
        }

        onReResolveCategory(args, currentPos)
    }

    fun selectQuality(option: VideoQualityOption) {
        runCatching { playerManager.selectQuality(option) }.onFailure { err ->
            log.w(err) { "Quality switch failed for ${option.label}" }
            effects.trySend(PlayerEffect.ShowToast("Unable to switch quality"))
        }
        uiState.update { it.copy(activeDrawer = PlaybackDrawer.NONE) }
    }

    fun selectSubtitle(scope: CoroutineScope, option: SubtitleOption) {
        runCatching {
            val ids = session.resolvedIds ?: session.currentArgs?.let { CanonicalIdHelper.canonicalize(it.animeId) }
            if (option.isOff) {
                session.subtitlesExplicitlyOff = true
                if (ids != null) progressCoordinator.persistPerAnimePrefs(scope, ids, subtitleLang = "off")
            } else {
                session.subtitlesExplicitlyOff = false
                val normLang = SubtitleEngine.normalizeLanguage(option.language)
                if (ids != null) progressCoordinator.persistPerAnimePrefs(scope, ids, subtitleLang = normLang)
                scope.launch { preferencesStore.setPreferredSubtitleLang(normLang) }
            }
            playerManager.selectSubtitle(option)
        }.onFailure { err ->
            log.w(err) { "Subtitle switch failed for ${option.label}" }
            effects.trySend(PlayerEffect.ShowToast("Unable to switch subtitle track"))
        }
        uiState.update { it.copy(activeDrawer = PlaybackDrawer.NONE) }
    }

    fun updateSubtitleStyle(scope: CoroutineScope, style: SubtitleStyleConfig) {
        playerManager.updateSubtitleStyle(style, reloadAssIfActive = true)
        uiState.update { it.copy(subtitleStyle = style, subtitleScale = style.fontScale) }
        scope.launch { preferencesStore.setSubtitleStyle(style) }
    }

    fun importLocalSubtitle(uriString: String, displayName: String?) {
        runCatching {
            session.subtitlesExplicitlyOff = false
            playerManager.attachLocalSubtitle(uriString, displayName)
            onShowBanner("Loaded ${displayName ?: "local subtitles"}")
        }.onFailure { err ->
            log.w(err) { "Local subtitle load failed" }
            effects.trySend(PlayerEffect.ShowToast("Unable to load subtitle file"))
        }
        uiState.update { it.copy(activeDrawer = PlaybackDrawer.NONE) }
    }

    fun downloadOrManageCurrentEpisode(scope: CoroutineScope) {
        val store = downloadStore ?: return
        val state = uiState.value
        val existing = state.currentDownload
        when (existing?.status) {
            "downloading", "queued" -> {
                store.pauseDownload(existing.downloadId); onShowBanner("Download paused"); return
            }
            "paused", "failed" -> {
                store.resumeDownload(existing.downloadId); onShowBanner("Resuming download"); return
            }
            "completed" -> {
                onShowBanner("Already downloaded for offline playback"); return
            }
        }
        val stream = state.activeStream ?: run {
            onShowBanner("Wait for stream to load before downloading"); return
        }
        val ids = session.resolvedIds ?: state.canonicalIds ?: CanonicalIdHelper.canonicalize(state.animeId)
        val audioCat = if (state.category == PlayCategory.DUB) AudioCategory.DUB else AudioCategory.SUB
        scope.launch {
            store.enqueueEpisodeWithSource(
                animePrimaryId = ids.primary,
                canonicalIds = ids,
                animeTitle = state.animeTitle.ifBlank { ids.primary },
                posterUrl = state.posterUrl,
                episodeNumber = state.episodeNumber,
                episodeId = session.currentEpisodeMeta?.id,
                episodeTitle = state.episodeTitle,
                thumbnailUrl = session.currentEpisodeMeta?.thumbnail ?: state.posterUrl,
                category = audioCat,
                source = stream,
                externalSubtitles = session.sessionSubtitles.toList(),
                preferredQuality = session.currentPrefs.preferredQuality,
                episodeDurationSeconds = session.currentEpisodeMeta?.durationSeconds,
            ).onSuccess {
                onShowBanner("Downloading Episode ${state.episodeNumber}")
            }.onFailure { err ->
                onShowBanner(err.message ?: "Download failed to start")
            }
        }
    }
}
