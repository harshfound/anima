package com.anima.app.feature.details.state

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.anima.app.core.common.suspendRunCatching
import com.anima.app.core.data.AnimeDetailService
import com.anima.app.core.data.CanonicalIdHelper
import com.anima.app.core.data.SeasonGraphBuilder
import com.anima.app.core.data.SeedCardCache
import com.anima.app.core.data.WatchProgressRepository
import com.anima.app.core.datastore.UserPreferencesStore
import com.anima.app.core.download.AnimaDownloadStore
import com.anima.app.core.engine.AddonRepository
import com.anima.app.core.model.AnimeMeta
import com.anima.app.core.model.AudioCategory
import com.anima.app.core.model.CanonicalIds
import com.anima.app.core.model.MergedEpisode
import com.anima.app.core.model.WatchlistStatus
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class DetailsViewModel(
    private val animeDetailService: AnimeDetailService,
    private val watchProgressRepository: WatchProgressRepository,
    private val seedCardCache: SeedCardCache,
    private val preferencesStore: UserPreferencesStore,
    private val downloadStore: AnimaDownloadStore? = null,
    addonRepository: AddonRepository? = null,
) : ViewModel() {

    private val _state = MutableStateFlow(DetailsUiState())
    val state: StateFlow<DetailsUiState> = _state.asStateFlow()

    private val _effects = Channel<DetailsEffect>(Channel.BUFFERED)
    val effects = _effects.receiveAsFlow()

    private var loadedAnimeId: String? = null
    private var anchorLoadGeneration: Long = 0L
    private var seasonLoadGeneration: Long = 0L
    private var detailLoadJob: Job? = null
    private var seasonLoadJob: Job? = null
    private var watchlistObserverJob: Job? = null
    private var historyObserverJob: Job? = null
    private var downloadsObserverJob: Job? = null
    private var seasonGraphJob: Job? = null
    private var lastSeasonGraphKey: String? = null

    private val actions = DetailsActionsCoordinator(
        scope = viewModelScope, state = _state, watchProgressRepository = watchProgressRepository,
        preferencesStore = preferencesStore, downloadStore = downloadStore,
        addonRepository = addonRepository, emitMessage = ::emitMessage,
    )

    init {
        viewModelScope.launch {
            preferencesStore.preferencesFlow.collectLatest { prefs ->
                _state.update {
                    it.copy(
                        preferredCategory = prefs.preferredCategory,
                        preferredQuality = prefs.preferredQuality,
                        backgroundMode = prefs.detailsBackgroundMode,
                    )
                }
            }
        }
    }

    fun load(canonicalId: String, forceRefresh: Boolean = false) {
        if (canonicalId.isBlank()) return
        if (!forceRefresh && loadedAnimeId == canonicalId && _state.value.detail != null) return

        val switchedAnime = loadedAnimeId != null && loadedAnimeId != canonicalId
        loadedAnimeId = canonicalId
        val generation = ++anchorLoadGeneration
        seasonLoadGeneration++
        seasonLoadJob?.cancel()
        seasonGraphJob?.cancel()
        if (switchedAnime) {
            lastSeasonGraphKey = null
            actions.resetForNewAnime()
        }

        val initialIds = CanonicalIds(primary = canonicalId, anilist = canonicalId.removePrefix("anilist:").toIntOrNull())
        val instantSeed = seedCardCache.findSeedMeta(canonicalId, CanonicalIdHelper.canonicalize(canonicalId))
        if (switchedAnime || instantSeed != null && (_state.value.animeId != canonicalId || _state.value.detail == null)) {
            _state.update { prev ->
                DetailsUiState(
                    animeId = canonicalId, activeSeasonId = canonicalId, detail = instantSeed, activeSeasonDetail = instantSeed,
                    resolvedIds = instantSeed?.ids, activeSeasonIds = instantSeed?.ids,
                    franchiseTitle = instantSeed?.let { DetailsSeasonMapper.cleanFranchiseTitle(it.displayTitle) },
                    preferredCategory = prev.preferredCategory, preferredQuality = prev.preferredQuality,
                    backgroundMode = prev.backgroundMode, isLoadingDetail = instantSeed == null, isLoadingEpisodes = true,
                )
            }
        }
        observeWatchlistForAnchor(initialIds)
        observeActiveSeasonLocalState(canonicalId, initialIds)

        detailLoadJob?.cancel()
        detailLoadJob = viewModelScope.launch {
            val prefs = preferencesStore.current()
            _state.update {
                if (generation != anchorLoadGeneration) return@update it
                it.copy(
                    animeId = canonicalId,
                    activeSeasonId = if (forceRefresh && it.activeSeasonId.isNotBlank()) it.activeSeasonId else canonicalId,
                    preferredCategory = prefs.preferredCategory, preferredQuality = prefs.preferredQuality,
                    isLoadingDetail = it.detail == null || forceRefresh,
                    isLoadingEpisodes = it.episodes.isEmpty() || forceRefresh, errorMessage = null,
                )
            }

            animeDetailService.observeAnimeDetail(canonicalId, initialIds, forceRefresh).collectLatest { swr ->
                if (generation != anchorLoadGeneration) return@collectLatest
                val composed = swr.data
                _state.update { current ->
                    if (generation != anchorLoadGeneration) return@update current
                    val effectiveDetail = composed?.meta ?: current.detail
                    val activeId = current.activeSeasonId.ifBlank { canonicalId }
                    val chips = effectiveDetail?.let { meta ->
                        val baseChain = SeasonGraphBuilder.buildChain(meta)
                        if (baseChain.isNotEmpty()) DetailsSeasonMapper.mapSeasonChainToChips(meta, baseChain, activeId)
                        else current.seasonChips.map { c -> c.copy(isCurrent = c.animeId == activeId) }
                    } ?: current.seasonChips
                    val resolvedFranchise = resolveFranchiseTitle(effectiveDetail, chips) ?: current.franchiseTitle
                    val showingAnchorSeason = activeId == canonicalId
                    val guide = if (showingAnchorSeason) composed?.episodeGuide else null
                    val episodes = if (showingAnchorSeason) (guide?.regularEpisodes ?: current.episodes) else current.episodes
                    current.copy(
                        detail = effectiveDetail, resolvedIds = composed?.ids ?: current.resolvedIds,
                        franchiseTitle = resolvedFranchise, seasonChips = chips,
                        activeSeasonDetail = if (showingAnchorSeason) effectiveDetail else current.activeSeasonDetail,
                        activeSeasonIds = if (showingAnchorSeason) (composed?.ids ?: current.activeSeasonIds) else current.activeSeasonIds,
                        episodes = episodes,
                        specials = if (showingAnchorSeason) (guide?.specialEpisodes ?: current.specials) else current.specials,
                        episodeRanges = if (showingAnchorSeason) (guide?.ranges ?: current.episodeRanges) else current.episodeRanges,
                        episodePages = if (showingAnchorSeason) (guide?.pages ?: current.episodePages) else current.episodePages,
                        isLoadingDetail = effectiveDetail == null && swr.isRefreshing,
                        isLoadingEpisodes = if (showingAnchorSeason) (episodes.isEmpty() && swr.isRefreshing) else current.isLoadingEpisodes,
                        errorMessage = if (effectiveDetail == null) swr.error?.message else null,
                    )
                }
                val loadedMeta = composed?.meta
                if (loadedMeta != null && !swr.isRefreshing && loadedMeta.id != lastSeasonGraphKey) {
                    lastSeasonGraphKey = loadedMeta.id
                    seasonGraphJob?.cancel()
                    seasonGraphJob = viewModelScope.launch {
                        val chain = suspendRunCatching { animeDetailService.resolveSeasonChain(loadedMeta) }.getOrDefault(emptyList())
                        if (generation == anchorLoadGeneration && chain.isNotEmpty() && _state.value.detail?.id == loadedMeta.id) {
                            _state.update { current ->
                                val activeId = current.activeSeasonId.ifBlank { canonicalId }
                                val chips = DetailsSeasonMapper.mapSeasonChainToChips(loadedMeta, chain, activeId)
                                current.copy(
                                    seasonChips = chips,
                                    franchiseTitle = resolveFranchiseTitle(loadedMeta, chips) ?: current.franchiseTitle,
                                )
                            }
                        }
                    }
                }
                if (swr.error != null && swr.data == null && !swr.isRefreshing) {
                    emitMessage(swr.error.message ?: "Unable to load anime details")
                }
            }
        }
    }

    /** Switches the active season's episode list while keeping the franchise Hero locked. */
    fun selectSeason(seasonAnimeId: String, forceRefresh: Boolean = false) {
        if (seasonAnimeId.isBlank()) return
        val current = _state.value
        if (!forceRefresh && current.activeSeasonId == seasonAnimeId && current.episodes.isNotEmpty()) return

        val seasonGeneration = ++seasonLoadGeneration
        val seasonIds = CanonicalIds(primary = seasonAnimeId, anilist = seasonAnimeId.removePrefix("anilist:").toIntOrNull())
        val matchedChip = current.seasonChips.firstOrNull { it.animeId == seasonAnimeId }

        _state.update { st ->
            st.copy(
                activeSeasonId = seasonAnimeId,
                activeSeasonTitle = matchedChip?.shortSeasonLabel ?: matchedChip?.label,
                seasonChips = st.seasonChips.map { chip ->
                    val isSelected = chip.animeId == seasonAnimeId
                    val badgeBase = chip.shortSeasonLabel ?: chip.relationBadge?.removeSuffix(" · Current")
                    chip.copy(isCurrent = isSelected, relationBadge = if (isSelected && badgeBase != null) "$badgeBase · Current" else badgeBase)
                },
                isSwitchingSeason = true, isLoadingEpisodes = true,
            )
        }
        observeActiveSeasonLocalState(seasonAnimeId, seasonIds)

        seasonLoadJob?.cancel()
        seasonLoadJob = viewModelScope.launch {
            animeDetailService.observeAnimeDetail(seasonAnimeId, seasonIds, forceRefresh).collectLatest { swr ->
                if (seasonGeneration != seasonLoadGeneration) return@collectLatest
                val composed = swr.data
                _state.update { st ->
                    if (seasonGeneration != seasonLoadGeneration || st.activeSeasonId != seasonAnimeId) return@update st
                    val guide = composed?.episodeGuide
                    val newEpisodes = guide?.regularEpisodes ?: if (swr.isRefreshing) st.episodes else emptyList()
                    st.copy(
                        activeSeasonDetail = composed?.meta ?: st.activeSeasonDetail,
                        activeSeasonIds = composed?.ids ?: st.activeSeasonIds,
                        episodes = newEpisodes, specials = guide?.specialEpisodes ?: st.specials,
                        episodeRanges = guide?.ranges ?: emptyList(), episodePages = guide?.pages ?: emptyList(),
                        isLoadingEpisodes = newEpisodes.isEmpty() && swr.isRefreshing,
                        isSwitchingSeason = swr.isRefreshing && composed == null,
                    )
                }
            }
        }
    }

    private fun resolveFranchiseTitle(detail: AnimeMeta?, chips: List<SeasonRelationChip>): String? {
        if (detail == null) return null
        val rawTitle = chips.firstOrNull { it.isMainSeason }?.label ?: detail.displayTitle
        return DetailsSeasonMapper.cleanFranchiseTitle(rawTitle)
    }

    private fun observeWatchlistForAnchor(anchorIds: CanonicalIds) {
        watchlistObserverJob?.cancel()
        watchlistObserverJob = viewModelScope.launch {
            watchProgressRepository.observeWatchlistEntry(anchorIds)
                .map { entity -> entity?.let { WatchlistStatus.fromWire(it.status) } }
                .collectLatest { status -> _state.update { it.copy(watchlistStatus = status) } }
        }
    }

    private fun observeActiveSeasonLocalState(seasonId: String, seasonIds: CanonicalIds) {
        historyObserverJob?.cancel()
        historyObserverJob = viewModelScope.launch {
            watchProgressRepository.observeWatchHistoryForAnime(seasonIds).collectLatest { history ->
                _state.update { it.copy(watchHistory = history) }
            }
        }
        downloadsObserverJob?.cancel()
        if (downloadStore != null) {
            downloadsObserverJob = viewModelScope.launch {
                downloadStore.observeForAnime(seasonId).collectLatest { list ->
                    _state.update { it.copy(downloadsByEpisode = list.associateBy { dl -> dl.episodeNumber }) }
                }
            }
        }
    }

    private fun emitMessage(message: String) {
        viewModelScope.launch { _effects.send(DetailsEffect.ShowMessage(message)) }
    }

    fun toggleSynopsis() = _state.update { it.copy(isSynopsisExpanded = !it.isSynopsisExpanded) }
    fun setWatchlistPickerVisible(visible: Boolean) = _state.update { it.copy(showWatchlistPicker = visible) }
    fun toggleWatchlist() = actions.toggleWatchlist()
    fun setWatchlistStatus(status: WatchlistStatus?) = actions.setWatchlistStatus(status)
    fun refreshEpisodes() {
        val current = _state.value
        val activeId = current.activePlaybackAnimeId
        val anchorId = current.animeId
        if (activeId.isNotBlank() && activeId != anchorId) selectSeason(activeId, forceRefresh = true)
        else if (anchorId.isNotBlank()) load(canonicalId = anchorId, forceRefresh = true)
    }
    fun toggleEpisodeWatched(episode: MergedEpisode) = actions.toggleEpisodeWatched(episode)
    fun markPreviousEpisodesWatched(episode: MergedEpisode) = actions.markPreviousEpisodesWatched(episode)
    fun handleEpisodeDownloadClick(episode: MergedEpisode) = actions.handleEpisodeDownloadClick(episode)
    fun selectDownloadPickerCategory(category: AudioCategory?) = _state.update { st ->
        st.episodeDownloadPicker?.let { st.copy(episodeDownloadPicker = it.copy(selectedCategory = category)) } ?: st
    }
    fun startDownloadFromPicker(candidate: DownloadStreamCandidate) = actions.startDownloadFromPicker(candidate)
    fun dismissEpisodeDownloadPicker() = actions.dismissEpisodeDownloadPicker()
    fun deleteEpisodeDownload(episodeNumber: Int) = actions.deleteEpisodeDownload(episodeNumber)
}
