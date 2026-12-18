package com.anima.app.feature.player.state

import com.anima.app.core.common.suspendRunCatching
import com.anima.app.core.data.AnimeDetailService
import com.anima.app.core.data.WatchProgressRepository
import com.anima.app.core.datastore.UserPreferencesStore
import com.anima.app.core.download.AnimaDownloadStore
import com.anima.app.core.model.AnimeMeta
import com.anima.app.core.model.CanonicalIds
import com.anima.app.core.model.PlayCategory
import com.anima.app.core.playback.Media3PlayerManager
import com.anima.app.core.playback.PlayerLaunchArgs
import com.anima.app.core.playback.PlayerManagerEvent
import com.anima.app.core.playback.SkipTimeMatcher
import com.anima.app.core.playback.StreamSelector
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Binds [PlayerViewModel] state to preference, player snapshot, progress telemetry,
 * Media3 events, anime detail/season graph, watchlist, and offline download flows.
 */
internal class PlayerStateObservers(
    private val scope: CoroutineScope,
    private val session: PlayerSessionData,
    private val uiState: MutableStateFlow<PlayerUiState>,
    private val playerManager: Media3PlayerManager,
    private val animeDetailService: AnimeDetailService,
    private val watchProgressRepository: WatchProgressRepository,
    private val preferencesStore: UserPreferencesStore,
    private val downloadStore: AnimaDownloadStore?,
    private val progressCoordinator: PlayerProgressCoordinator,
    private val onShowBanner: (String) -> Unit,
    private val onReResolveStreams: (PlayerLaunchArgs, Long) -> Unit,
    private val onPlayNextEpisode: () -> Unit,
) {
    private var detailObserverJob: Job? = null
    private var watchlistObserverJob: Job? = null
    private var downloadObserverJob: Job? = null
    private var seasonGraphJob: Job? = null

    fun startCoreObservers() {
        observePreferences()
        observePlayerSnapshot()
        observeProgressTelemetry()
        observePlayerEvents()
    }

    fun bindAnimeObservers(canonicalIds: CanonicalIds, episodeNumber: Int, category: PlayCategory) {
        observeWatchlistState(canonicalIds)
        observeEpisodeDownloadState(canonicalIds, episodeNumber, category)
        observeAnimeDetailStream(canonicalIds, episodeNumber)
    }

    fun observeEpisodeDownloadState(canonicalIds: CanonicalIds, episodeNumber: Int, category: PlayCategory) {
        downloadObserverJob?.cancel()
        val store = downloadStore ?: return
        val catWire = if (category == PlayCategory.DUB) "DUB" else "SUB"
        downloadObserverJob = scope.launch {
            store.observeForAnime(canonicalIds.primary).collect { entities ->
                val match = entities.firstOrNull { it.episodeNumber == episodeNumber && it.category.equals(catWire, true) }
                    ?: entities.firstOrNull { it.episodeNumber == episodeNumber }
                uiState.update { it.copy(currentDownload = match) }
            }
        }
    }

    fun cancelAll() {
        detailObserverJob?.cancel()
        watchlistObserverJob?.cancel()
        downloadObserverJob?.cancel()
        seasonGraphJob?.cancel()
    }

    private fun observeAnimeDetailStream(canonicalIds: CanonicalIds, episodeNumber: Int) {
        detailObserverJob?.cancel()
        detailObserverJob = scope.launch {
            animeDetailService.observeAnimeDetail(canonicalIds.primary, canonicalIds).collect { swr ->
                val detail = swr.data ?: return@collect
                session.resolvedMeta = detail.meta
                session.resolvedIds = detail.ids
                val allEps = detail.episodeGuide.regularEpisodes
                session.cachedEpisodes = allEps
                val matched = detail.episodeGuide.findEpisode(episodeNumber, includeSpecials = true)
                if (matched != null) session.currentEpisodeMeta = matched
                val ranges = PlayerStreamHelper.buildEpisodeRanges(allEps)
                val activeIdx = ranges.indexOfFirst { episodeNumber in it.startEpisode..it.endEpisode }.coerceAtLeast(0)
                loadSeasonAndWatchOrder(detail.meta)
                uiState.update { st ->
                    val total = detail.meta.episodeCount ?: st.totalEpisodes
                    st.copy(
                        canonicalIds = detail.ids,
                        animeTitle = detail.meta.displayTitle,
                        posterUrl = st.posterUrl ?: detail.meta.poster,
                        logoUrl = st.logoUrl ?: detail.meta.logoUrl,
                        animeFormat = detail.meta.format,
                        episodes = allEps,
                        episodeTitle = matched?.title ?: st.episodeTitle,
                        totalEpisodes = total,
                        episodeRanges = ranges,
                        selectedEpisodeRangeIndex = activeIdx,
                        hasPrevEpisode = episodeNumber > 1 || allEps.any { it.number < episodeNumber },
                        hasNextEpisode = PlayerStreamHelper.computeHasNextEpisode(allEps, episodeNumber, total),
                        skipMarkers = SkipTimeMatcher.mergeSkipMarkers(st.skipMarkers, matched?.skipMarkers.orEmpty()),
                    )
                }
            }
        }
    }

    private fun loadSeasonAndWatchOrder(meta: AnimeMeta) {
        seasonGraphJob?.cancel()
        seasonGraphJob = scope.launch {
            val nodes = suspendRunCatching { animeDetailService.resolveSeasonChain(meta) }.getOrNull().orEmpty()
            val (seasonItems, combined) = PlayerStreamHelper.buildWatchOrderItems(meta, nodes)
            uiState.update { it.copy(seasonNodes = seasonItems, watchOrderItems = combined) }
        }
    }

    private fun observeWatchlistState(canonicalIds: CanonicalIds) {
        watchlistObserverJob?.cancel()
        watchlistObserverJob = scope.launch {
            watchProgressRepository.observeWatchlistEntry(canonicalIds).collect { entry ->
                uiState.update { it.copy(isBookmarked = entry != null) }
            }
        }
    }

    private fun observePreferences() = scope.launch {
        preferencesStore.preferencesFlow.collect { prefs ->
            session.currentPrefs = prefs
            playerManager.updatePreferences(prefs.preferLibassSubtitles, prefs.preferredSubtitleLang, prefs.subtitleStyle)
            uiState.update {
                it.copy(
                    preferLibassSubtitles = prefs.preferLibassSubtitles,
                    preferredSubtitleLang = prefs.preferredSubtitleLang,
                    subtitleFontSizeSp = prefs.subtitleFontSizeSp,
                    subtitleStyle = prefs.subtitleStyle,
                    subtitleScale = prefs.subtitleStyle.fontScale,
                    autoSkipIntro = prefs.autoSkipIntro,
                    autoSkipOutro = prefs.autoSkipOutro,
                    autoPlayNext = prefs.autoPlayNext,
                )
            }
        }
    }

    private fun observePlayerSnapshot() = scope.launch {
        playerManager.snapshot.collect { snap ->
            val st = uiState.value
            val currentStream = snap.activeStream ?: st.activeStream
            val activeAddonTitle = currentStream?.let { session.addonById[it.addonId]?.name ?: it.addonId } ?: st.activeAddonName
            uiState.update {
                it.copy(
                    isPlaying = snap.isPlaying,
                    isBuffering = snap.isBuffering,
                    waitingForNetwork = snap.waitingForNetwork,
                    switchingStreamUrl = if (it.switchingStreamUrl != null && (snap.isPlaying || !snap.isBuffering) && snap.activeStream?.url == it.switchingStreamUrl) null else it.switchingStreamUrl,
                    videoAspectRatio = snap.videoAspectRatio,
                    playerAudioLevel = snap.playerAudioLevel,
                    playbackSpeed = if (it.is2xSpeedActive) it.playbackSpeed else snap.playbackSpeed,
                    activeStream = currentStream,
                    activeAddonId = currentStream?.addonId ?: it.activeAddonId,
                    activeAddonName = activeAddonTitle,
                    providerGroups = if (snap.activeStream != null && snap.activeStream != it.activeStream) {
                        val activeKey = StreamSelector.streamIdentityKey(snap.activeStream)
                        it.providerGroups.map { g -> g.copy(servers = g.servers.map { c -> c.copy(isSelected = StreamSelector.streamIdentityKey(c.stream) == activeKey) }) }
                    } else it.providerGroups,
                    qualities = snap.qualities,
                    activeQualityId = snap.activeQualityId,
                    audioTracks = snap.audioTracks,
                    activeAudioTrackId = snap.activeAudioTrackId,
                    subtitles = snap.subtitles,
                    otherSubtitles = snap.otherSubtitles,
                    activeSubtitleId = snap.activeSubtitleId,
                    activeCues = snap.activeCues,
                    isLibassActive = snap.isLibassActive,
                    subtitleDelayMs = snap.subtitleDelayMs,
                    subtitleScale = snap.subtitleScale,
                    errorMessage = snap.errorMessage ?: it.errorMessage,
                )
            }
        }
    }

    private fun observeProgressTelemetry() = scope.launch {
        playerManager.progress.collect { prog ->
            val st = uiState.value
            val activeSkip = SkipTimeMatcher.findActiveSkip(st.skipMarkers, prog.positionMs, session.dismissedSkipKinds)
            if (SkipTimeMatcher.isOutroMarker(activeSkip) && !progressCoordinator.hasMarkedOutroCompletion) {
                progressCoordinator.hasMarkedOutroCompletion = true
                progressCoordinator.persistAsync(scope, st, session.resolvedIds, force = true, markCompleted = true)
            }
            if (activeSkip != null && activeSkip.kind !in session.autoSkippedKinds &&
                SkipTimeMatcher.shouldAutoSkip(activeSkip, st.autoSkipIntro, st.autoSkipOutro)
            ) {
                session.autoSkippedKinds.add(activeSkip.kind)
                session.dismissedSkipKinds.add(activeSkip.kind)
                playerManager.seekTo(activeSkip.endMs)
                onShowBanner("Skipped ${activeSkip.label.removePrefix("Skip ")}")
            }
            progressCoordinator.maybePrefetchNextEpisode(
                scope, prog.positionMs, prog.durationMs, st.episodeNumber, st.hasNextEpisode, st.category,
                session.resolvedMeta, session.resolvedIds, session.cachedEpisodes, session.currentPrefs.preferredSubtitleLang,
            )
            val visibleSkip = if (activeSkip?.kind in session.dismissedSkipKinds) null else activeSkip
            if (visibleSkip != st.activeSkip) uiState.update { it.copy(activeSkip = visibleSkip) }
        }
    }

    private fun observePlayerEvents() = scope.launch {
        playerManager.events.collect { event ->
            when (event) {
                is PlayerManagerEvent.Failover -> onShowBanner("Switched to ${event.toServer}")
                PlayerManagerEvent.StreamsExpired -> {
                    val args = session.currentArgs ?: return@collect
                    onShowBanner("Refreshing stream links…")
                    onReResolveStreams(args, playerManager.currentPlaybackPositionMs())
                }
                is PlayerManagerEvent.AllSourcesFailed -> uiState.update { it.copy(isLoading = false, errorMessage = event.message) }
                PlayerManagerEvent.EpisodeEnded -> {
                    progressCoordinator.persistAsync(scope, uiState.value, session.resolvedIds, force = true, markCompleted = true)
                    if (uiState.value.autoPlayNext && uiState.value.hasNextEpisode) onPlayNextEpisode()
                }
            }
        }
    }
}
