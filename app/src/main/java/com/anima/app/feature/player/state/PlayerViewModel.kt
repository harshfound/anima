package com.anima.app.feature.player.state

import androidx.annotation.OptIn
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import co.touchlab.kermit.Logger
import com.anima.app.core.data.AnimeDetailService
import com.anima.app.core.data.CanonicalIdHelper
import com.anima.app.core.data.WatchProgressRepository
import com.anima.app.core.datastore.UserPreferencesStore
import com.anima.app.core.download.AnimaDownloadStore
import com.anima.app.core.engine.AddonRepository
import com.anima.app.core.model.AnimeMeta
import com.anima.app.core.model.MergedEpisode
import com.anima.app.core.model.PlayCategory
import com.anima.app.core.model.StreamSource
import com.anima.app.core.model.SubtitleStyleConfig
import com.anima.app.core.model.WatchlistStatus
import com.anima.app.core.playback.AudioTrackOption
import com.anima.app.core.playback.Media3PlayerManager
import com.anima.app.core.playback.PlaybackProgressState
import com.anima.app.core.playback.PlayerLaunchArgs
import com.anima.app.core.playback.SubtitleOption
import com.anima.app.core.playback.VideoQualityOption
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.util.Locale

@OptIn(UnstableApi::class)
class PlayerViewModel(
    private val playerManager: Media3PlayerManager,
    addonRepository: AddonRepository,
    private val animeDetailService: AnimeDetailService,
    private val watchProgressRepository: WatchProgressRepository,
    private val preferencesStore: UserPreferencesStore,
    downloadStore: AnimaDownloadStore? = null,
    applicationScope: CoroutineScope,
    httpClient: OkHttpClient,
) : ViewModel() {

    private val log = Logger.withTag("PlayerViewModel")

    val exoPlayer: ExoPlayer
        get() = playerManager.exoPlayer

    private val _uiState = MutableStateFlow(PlayerUiState())
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    val progressState: StateFlow<PlaybackProgressState> = playerManager.progress

    private val _effects = Channel<PlayerEffect>(Channel.BUFFERED)
    val effects: Flow<PlayerEffect> = _effects.receiveAsFlow()

    private val session = PlayerSessionData()
    private val streamSizeProber = StreamSizeProber(httpClient)
    private val progressCoordinator = PlayerProgressCoordinator(playerManager, watchProgressRepository, addonRepository, applicationScope)
    private val streamCoordinator = PlayerStreamSessionCoordinator(
        session, _uiState, playerManager, addonRepository, animeDetailService, watchProgressRepository, preferencesStore, downloadStore,
    )

    private var loadJob: Job? = null
    private var bannerClearJob: Job? = null

    private val stateObservers = PlayerStateObservers(
        scope = viewModelScope, session = session, uiState = _uiState, playerManager = playerManager,
        animeDetailService = animeDetailService, watchProgressRepository = watchProgressRepository,
        preferencesStore = preferencesStore, downloadStore = downloadStore,
        progressCoordinator = progressCoordinator, onShowBanner = ::showStatusBanner,
        onReResolveStreams = { args, pos -> relaunchResolve(args, pos) }, onPlayNextEpisode = ::playNextEpisode,
    )

    private val controlsDelegate = PlayerControlsDelegate(
        session = session, uiState = _uiState, effects = _effects, playerManager = playerManager,
        preferencesStore = preferencesStore, downloadStore = downloadStore,
        progressCoordinator = progressCoordinator, streamCoordinator = streamCoordinator,
        onShowBanner = ::showStatusBanner,
        onReResolveCategory = { args, pos -> progressCoordinator.resetForEpisode(); relaunchResolve(args, pos) },
        onCategoryDownloadObserve = stateObservers::observeEpisodeDownloadState,
    )

    init {
        stateObservers.startCoreObservers()
        progressCoordinator.startTicker(viewModelScope, { _uiState.value }, { session.resolvedIds })
        viewModelScope.launch { streamSizeProber.states.collect { sizes -> _uiState.update { it.copy(streamSizes = sizes) } } }
    }

    fun load(args: PlayerLaunchArgs, forceReload: Boolean = false) {
        val canonical = CanonicalIdHelper.canonicalize(args.animeId)
        val normalized = if (args.animeId == canonical.primary) args else args.copy(animeId = canonical.primary)
        if (!forceReload && session.currentArgs == normalized && _uiState.value.activeStream != null) return
        if (session.currentArgs?.animeId != normalized.animeId) session.resetAnimeMetadata(canonical)

        session.currentArgs = normalized
        session.resetEpisodeMarkers()
        streamSizeProber.clearForEpisode()
        progressCoordinator.resetForEpisode()
        stateObservers.bindAnimeObservers(canonical, normalized.episodeNumber, normalized.category)
        relaunchResolve(normalized, normalized.resumePositionMs)
    }

    fun retry() = session.currentArgs?.let { load(it, forceReload = true) } ?: Unit
    fun togglePlayPause() { playerManager.togglePlayPause(); markControlInteraction() }
    fun play() { playerManager.play(); markControlInteraction() }
    fun pause() {
        playerManager.pause()
        progressCoordinator.persistAsync(viewModelScope, _uiState.value, session.resolvedIds, force = true)
    }
    fun seekTo(positionMs: Long) { playerManager.seekTo(positionMs); markControlInteraction() }
    fun seekBy(deltaMs: Long) { playerManager.seekBy(deltaMs); markControlInteraction() }
    fun setControlsVisible(visible: Boolean) = _uiState.update { it.copy(showControls = visible, controlsInteractionTick = it.controlsInteractionTick + 1) }
    fun toggleControls() = _uiState.update { it.copy(showControls = !it.showControls, controlsInteractionTick = it.controlsInteractionTick + 1) }

    fun toggleScreenLock() = _uiState.update { st ->
        val next = !st.isScreenLocked
        st.copy(isScreenLocked = next, showControls = !next, controlsInteractionTick = st.controlsInteractionTick + 1, activeDrawer = if (next) PlaybackDrawer.NONE else st.activeDrawer)
    }

    fun cycleResizeMode() = setResizeMode(VideoResizeMode.entries[(_uiState.value.resizeMode.ordinal + 1) % VideoResizeMode.entries.size])

    fun setResizeMode(mode: VideoResizeMode) {
        _uiState.update { it.copy(resizeMode = mode, controlsInteractionTick = it.controlsInteractionTick + 1) }
        showStatusBanner("Screen: ${mode.label}", 1_200L)
    }

    fun setSubFilterMode(mode: SubFilterMode) = controlsDelegate.setSubFilterMode(mode)
    fun selectAudioTrack(option: AudioTrackOption) = controlsDelegate.selectAudioTrack(viewModelScope, option)
    fun openDrawer(drawer: PlaybackDrawer, audioSubsTab: AudioSubsTab? = null) {
        _uiState.update { it.copy(activeDrawer = drawer, audioSubsTab = audioSubsTab ?: it.audioSubsTab) }
        if (drawer == PlaybackDrawer.SERVERS || drawer == PlaybackDrawer.SUB_DUB) {
            val st = _uiState.value
            val durMs = progressState.value.durationMs
            val activeUrl = st.activeStream?.url
            val bitrate = exoPlayer.videoFormat?.bitrate?.takeIf { it > 0 } ?: st.activeStream?.bitrate ?: 0
            if (activeUrl != null && bitrate > 0) streamSizeProber.refineFromBitrate(activeUrl, bitrate, durMs)
            streamSizeProber.probeStreams(viewModelScope, st.streams, durMs)
        } else if (drawer == PlaybackDrawer.NONE) {
            streamSizeProber.cancelPending()
        }
    }
    fun selectAudioSubsTab(tab: AudioSubsTab) = _uiState.update { it.copy(audioSubsTab = tab) }
    fun setPipMode(inPip: Boolean) = _uiState.update {
        it.copy(isInPipMode = inPip, showControls = if (inPip) false else it.showControls, activeDrawer = if (inPip) PlaybackDrawer.NONE else it.activeDrawer)
    }
    fun selectEpisodeRange(index: Int) {
        if (index in _uiState.value.episodeRanges.indices) _uiState.update { it.copy(selectedEpisodeRangeIndex = index) }
    }
    fun setPlaybackSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.5f, 2.0f)
        session.normalPlaybackSpeed = clamped
        playerManager.setPlaybackSpeed(clamped)
        _uiState.update { it.copy(playbackSpeed = clamped, is2xSpeedActive = false, controlsInteractionTick = it.controlsInteractionTick + 1) }
    }
    fun setPlayerAudioLevel(level: Float) = playerManager.setPlayerAudioLevel(level)
    fun set2xSpeedHold(active: Boolean) {
        if (active && !_uiState.value.is2xSpeedActive) {
            session.normalPlaybackSpeed = _uiState.value.playbackSpeed
            playerManager.setPlaybackSpeed(2.0f)
            _uiState.update { it.copy(is2xSpeedActive = true) }
        } else if (!active && _uiState.value.is2xSpeedActive) {
            playerManager.setPlaybackSpeed(session.normalPlaybackSpeed)
            _uiState.update { it.copy(is2xSpeedActive = false, playbackSpeed = session.normalPlaybackSpeed) }
        }
    }
    fun toggleAutoPlayNext() {
        val next = !_uiState.value.autoPlayNext
        _uiState.update { it.copy(autoPlayNext = next, controlsInteractionTick = it.controlsInteractionTick + 1) }
        viewModelScope.launch { preferencesStore.setAutoPlayNext(next) }
        showStatusBanner(if (next) "Auto-Next enabled" else "Auto-Next disabled")
    }
    fun toggleBookmark() {
        val st = _uiState.value
        val ids = session.resolvedIds ?: CanonicalIdHelper.canonicalize(st.animeId)
        if (ids.primary.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            if (watchProgressRepository.getWatchlistEntry(ids) != null) {
                watchProgressRepository.removeFromWatchlist(ids.primary)
                showStatusBanner("Removed from My List")
            } else {
                val meta = session.resolvedMeta ?: AnimeMeta(id = ids.primary, ids = ids, title = st.animeTitle.ifBlank { ids.primary }, poster = st.posterUrl, episodeCount = st.totalEpisodes)
                watchProgressRepository.upsertWatchlist(meta = meta, status = WatchlistStatus.WATCHING)
                showStatusBanner("Saved to My List")
            }
        }
    }
    fun selectStream(stream: StreamSource) = controlsDelegate.selectStream(viewModelScope, stream)
    fun selectAutoBestStream() = controlsDelegate.selectAutoBestStream()
    fun switchToRelatedAnime(targetAnimeId: String) {
        if (targetAnimeId.isBlank() || targetAnimeId == _uiState.value.animeId) return
        load(PlayerLaunchArgs(animeId = targetAnimeId, episodeNumber = 1, category = _uiState.value.category), forceReload = true)
    }
    fun downloadOrManageCurrentEpisode() = controlsDelegate.downloadOrManageCurrentEpisode(viewModelScope)
    fun switchCategory(newCategory: PlayCategory) = controlsDelegate.switchCategory(viewModelScope, newCategory)
    fun quickToggleCategory() = switchCategory(if (_uiState.value.category == PlayCategory.SUB) PlayCategory.DUB else PlayCategory.SUB)
    fun selectQuality(option: VideoQualityOption) = controlsDelegate.selectQuality(option)
    fun selectSubtitle(option: SubtitleOption) = controlsDelegate.selectSubtitle(viewModelScope, option)
    fun updateSubtitleStyle(style: SubtitleStyleConfig) = controlsDelegate.updateSubtitleStyle(viewModelScope, style)
    fun importLocalSubtitle(uriString: String, displayName: String?) = controlsDelegate.importLocalSubtitle(uriString, displayName)
    fun skipForward85s() { seekBy(85_000L); showStatusBanner("Skipped +85s") }
    fun setSubtitleDelayMs(delayMs: Long) = runCatching {
        playerManager.setSubtitleDelayMs(delayMs)
        val sec = delayMs / 1000f
        showStatusBanner("Subtitle Sync: ${if (sec >= 0) "+" else ""}${"%.1f".format(Locale.US, sec)}s")
    }.onFailure { log.w(it) { "Subtitle delay failed" } }
    fun setSubtitleScale(scale: Float) = runCatching { playerManager.setSubtitleScale(scale) }.onFailure { log.w(it) { "Subtitle scale failed" } }
    fun skipActiveSegment() {
        val active = _uiState.value.activeSkip ?: return
        session.dismissedSkipKinds.add(active.kind)
        playerManager.seekTo(active.endMs)
        _uiState.update { it.copy(activeSkip = null) }
    }
    fun dismissActiveSkip() {
        val active = _uiState.value.activeSkip ?: return
        session.dismissedSkipKinds.add(active.kind)
        _uiState.update { it.copy(activeSkip = null) }
    }
    fun playPreviousEpisode() {
        val st = _uiState.value
        val prevNum = st.episodeNumber - 1
        if (prevNum < 1 && st.episodes.none { it.number < st.episodeNumber }) return
        val target = st.episodes.lastOrNull { it.number < st.episodeNumber }
        playEpisode(target?.number ?: prevNum, target)
    }
    fun playNextEpisode() {
        val st = _uiState.value
        val nextNum = st.episodeNumber + 1
        val nextEp = st.episodes.firstOrNull { it.number == nextNum } ?: st.episodes.firstOrNull { it.number > st.episodeNumber }
        if (nextEp == null && !st.hasNextEpisode) return
        playEpisode(nextEp?.number ?: nextNum, nextEp)
    }
    fun playEpisode(episodeNumber: Int, episodeMeta: MergedEpisode? = null) {
        progressCoordinator.persistAsync(viewModelScope, _uiState.value, session.resolvedIds, force = true)
        val st = _uiState.value
        val targetEp = episodeMeta ?: st.episodes.firstOrNull { it.number == episodeNumber }
        val args = (session.currentArgs ?: return).copy(episodeNumber = episodeNumber, episodeId = targetEp?.id, resumePositionMs = 0L)
        session.currentArgs = args
        session.currentEpisodeMeta = targetEp
        session.resetEpisodeMarkers()
        streamSizeProber.clearForEpisode()
        progressCoordinator.resetForEpisode()
        openDrawer(PlaybackDrawer.NONE)
        stateObservers.observeEpisodeDownloadState(session.resolvedIds ?: CanonicalIdHelper.canonicalize(st.animeId), episodeNumber, st.category)
        relaunchResolve(args, 0L, notifyEpisodeChange = true)
    }
    fun onPauseOrExit() = progressCoordinator.persistAsync(viewModelScope, _uiState.value, session.resolvedIds, force = true)

    override fun onCleared() {
        loadJob?.cancel()
        bannerClearJob?.cancel()
        streamSizeProber.cancelPending()
        stateObservers.cancelAll()
        progressCoordinator.persistOnExit(_uiState.value, session.resolvedIds)
        playerManager.release()
    }

    private fun relaunchResolve(args: PlayerLaunchArgs, resumeMs: Long?, notifyEpisodeChange: Boolean = false) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            streamCoordinator.resolveAndPlay(args, resumeMs)
            if (notifyEpisodeChange) _effects.send(PlayerEffect.EpisodeChanged(args.episodeNumber))
        }
    }

    private fun markControlInteraction() = _uiState.update { it.copy(controlsInteractionTick = it.controlsInteractionTick + 1) }

    private fun showStatusBanner(message: String, durationMs: Long = 1_500L) {
        _uiState.update { it.copy(statusBanner = message) }
        bannerClearJob?.cancel()
        bannerClearJob = viewModelScope.launch { delay(durationMs); _uiState.update { it.copy(statusBanner = null) } }
    }

    companion object {
        const val STREAM_GRACE_WINDOW_MS = 250L
    }
}
