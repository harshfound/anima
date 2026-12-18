package com.anima.app.feature.details

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.anima.app.core.data.CatalogRepository
import com.anima.app.core.data.MergedEpisode
import com.anima.app.core.data.SeasonGraphBuilder
import com.anima.app.core.data.WatchHistoryEntity
import com.anima.app.core.data.WatchlistStatus
import com.anima.app.core.datastore.UserPreferencesStore
import com.anima.app.core.engine.AddonRepository
import com.anima.app.core.model.AnimeMeta
import com.anima.app.core.model.AudioCategory
import com.anima.app.core.model.CanonicalIds
import com.anima.app.core.model.DownloadStatus
import com.anima.app.core.download.AnimaDownloadStore
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class DetailsViewModel(
    private val catalogRepository: CatalogRepository,
    private val preferencesStore: UserPreferencesStore,
    private val downloadStore: AnimaDownloadStore? = null,
    private val addonRepository: AddonRepository? = null,
) : ViewModel() {

    private val _state = MutableStateFlow(DetailsUiState())
    val state: StateFlow<DetailsUiState> = _state.asStateFlow()

    private val _effects = Channel<DetailsEffect>(Channel.BUFFERED)
    val effects = _effects.receiveAsFlow()

    private var loadedAnimeId: String? = null
    private var detailLoadJob: Job? = null
    private var seasonLoadJob: Job? = null
    private var watchlistObserverJob: Job? = null
    private var historyObserverJob: Job? = null
    private var downloadsObserverJob: Job? = null
    private var downloadPickerJob: Job? = null
    private var seasonGraphJob: Job? = null
    private var lastSeasonGraphKey: String? = null

    // Snackbar Undo plumbing: snapshots keyed by the id sent in the effect.
    private var undoCounter = 0L
    private val pendingUndos = LinkedHashMap<Long, suspend () -> Unit>()
    private val pendingDeleteJobs = mutableMapOf<Int, Job>()

    fun undoAction(undoId: Long) {
        val action = pendingUndos.remove(undoId) ?: return
        viewModelScope.launch { action() }
    }

    private fun showUndoableMessage(message: String, undo: suspend () -> Unit) {
        val undoId = ++undoCounter
        pendingUndos[undoId] = undo
        while (pendingUndos.size > 8) {
            pendingUndos.remove(pendingUndos.keys.first())
        }
        _effects.trySend(DetailsEffect.ShowMessage(message, undoId = undoId))
    }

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

    private val downloadResolver: DetailsDownloadResolver? by lazy {
        addonRepository?.let { DetailsDownloadResolver(it, downloadStore) }
    }

    fun load(canonicalId: String, forceRefresh: Boolean = false) {
        if (canonicalId.isBlank()) return
        if (!forceRefresh && loadedAnimeId == canonicalId && _state.value.detail != null) return
        loadedAnimeId = canonicalId
        seasonLoadJob?.cancel()

        val initialIds = CanonicalIds(
            primary = canonicalId,
            anilist = canonicalId.removePrefix("anilist:").toIntOrNull(),
        )
        val instantSeed = catalogRepository.findSeedMeta(canonicalId)
        if (instantSeed != null && (_state.value.animeId != canonicalId || _state.value.detail == null)) {
            _state.update {
                it.copy(
                    animeId = canonicalId,
                    activeSeasonId = canonicalId,
                    detail = instantSeed,
                    activeSeasonDetail = instantSeed,
                    resolvedIds = instantSeed.ids,
                    activeSeasonIds = instantSeed.ids,
                    franchiseTitle = DetailsSeasonMapper.cleanFranchiseTitle(instantSeed.displayTitle),
                    isLoadingDetail = false,
                    errorMessage = null,
                )
            }
        }
        observeWatchlistForAnchor(initialIds)
        observeActiveSeasonLocalState(canonicalId, initialIds)

        detailLoadJob?.cancel()
        detailLoadJob = viewModelScope.launch {
            val prefs = preferencesStore.current()
            _state.update {
                it.copy(
                    animeId = canonicalId,
                    activeSeasonId = if (forceRefresh && it.activeSeasonId.isNotBlank()) it.activeSeasonId else canonicalId,
                    preferredCategory = prefs.preferredCategory,
                    preferredQuality = prefs.preferredQuality,
                    isLoadingDetail = it.detail == null || forceRefresh,
                    isLoadingEpisodes = it.episodes.isEmpty() || forceRefresh,
                    errorMessage = null,
                )
            }

            catalogRepository.observeAnimeDetail(
                id = canonicalId,
                initialIds = initialIds,
                forceRefresh = forceRefresh,
            ).collectLatest { swr ->
                val composed = swr.data
                _state.update { current ->
                    val effectiveDetail = composed?.meta ?: current.detail
                    val activeId = current.activeSeasonId.ifBlank { canonicalId }
                    val chips = effectiveDetail?.let { meta ->
                        val baseChain = SeasonGraphBuilder.buildChain(meta)
                        if (baseChain.isNotEmpty()) {
                            DetailsSeasonMapper.mapSeasonChainToChips(meta, baseChain, activeId)
                        } else {
                            current.seasonChips.map { c -> c.copy(isCurrent = c.animeId == activeId) }
                        }
                    } ?: current.seasonChips
                    val resolvedFranchise = resolveFranchiseTitle(effectiveDetail, chips) ?: current.franchiseTitle
                    val showingAnchorSeason = activeId == canonicalId
                    val guide = if (showingAnchorSeason) composed?.episodeGuide else null
                    val episodes = if (showingAnchorSeason) (guide?.regularEpisodes ?: current.episodes) else current.episodes
                    current.copy(
                        detail = effectiveDetail,
                        resolvedIds = composed?.ids ?: current.resolvedIds,
                        franchiseTitle = resolvedFranchise,
                        seasonChips = chips,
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
                        val chain = catalogRepository.resolveSeasonChain(loadedMeta)
                        if (chain.isNotEmpty() && _state.value.detail?.id == loadedMeta.id) {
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
                    _effects.trySend(
                        DetailsEffect.ShowMessage(swr.error.message ?: "Unable to load anime details"),
                    )
                }
            }
        }
    }

    /**
     * Switches the active season's episode list in-place while keeping the canonical franchise
     * Hero artwork, ClearLogo, atmospheric tint, and top-bar title completely locked.
     */
    fun selectSeason(seasonAnimeId: String, forceRefresh: Boolean = false) {
        if (seasonAnimeId.isBlank()) return
        val current = _state.value
        if (!forceRefresh && current.activeSeasonId == seasonAnimeId && current.episodes.isNotEmpty()) return

        val seasonIds = CanonicalIds(
            primary = seasonAnimeId,
            anilist = seasonAnimeId.removePrefix("anilist:").toIntOrNull(),
        )
        val matchedChip = current.seasonChips.firstOrNull { it.animeId == seasonAnimeId }

        _state.update { st ->
            st.copy(
                activeSeasonId = seasonAnimeId,
                activeSeasonTitle = matchedChip?.shortSeasonLabel ?: matchedChip?.label,
                seasonChips = st.seasonChips.map { chip ->
                    val isSelected = chip.animeId == seasonAnimeId
                    val badgeBase = chip.shortSeasonLabel ?: chip.relationBadge?.removeSuffix(" · Current")
                    chip.copy(
                        isCurrent = isSelected,
                        relationBadge = if (isSelected && badgeBase != null) "$badgeBase · Current" else badgeBase,
                    )
                },
                isSwitchingSeason = true,
                isLoadingEpisodes = true,
            )
        }
        observeActiveSeasonLocalState(seasonAnimeId, seasonIds)

        seasonLoadJob?.cancel()
        seasonLoadJob = viewModelScope.launch {
            catalogRepository.observeAnimeDetail(
                id = seasonAnimeId,
                initialIds = seasonIds,
                forceRefresh = forceRefresh,
            ).collectLatest { swr ->
                val composed = swr.data
                _state.update { st ->
                    if (st.activeSeasonId != seasonAnimeId) return@update st
                    val guide = composed?.episodeGuide
                    val newEpisodes = guide?.regularEpisodes ?: if (swr.isRefreshing) st.episodes else emptyList()
                    st.copy(
                        activeSeasonDetail = composed?.meta ?: st.activeSeasonDetail,
                        activeSeasonIds = composed?.ids ?: st.activeSeasonIds,
                        episodes = newEpisodes,
                        specials = guide?.specialEpisodes ?: st.specials,
                        episodeRanges = guide?.ranges ?: emptyList(),
                        episodePages = guide?.pages ?: emptyList(),
                        isLoadingEpisodes = newEpisodes.isEmpty() && swr.isRefreshing,
                        isSwitchingSeason = swr.isRefreshing && composed == null,
                    )
                }
            }
        }
    }

    private fun resolveFranchiseTitle(detail: AnimeMeta?, chips: List<SeasonRelationChip>): String? {
        if (detail == null) return null
        val mainSeasons = chips.filter { it.isMainSeason }
        val rawTitle = mainSeasons.firstOrNull()?.label ?: detail.displayTitle
        return DetailsSeasonMapper.cleanFranchiseTitle(rawTitle)
    }

    private fun observeWatchlistForAnchor(anchorIds: CanonicalIds) {
        watchlistObserverJob?.cancel()
        watchlistObserverJob = viewModelScope.launch {
            catalogRepository.observeWatchlistEntry(anchorIds)
                .map { entity -> entity?.let { WatchlistStatus.fromWire(it.status) } }
                .collectLatest { status -> _state.update { it.copy(watchlistStatus = status) } }
        }
    }

    private fun observeActiveSeasonLocalState(seasonId: String, seasonIds: CanonicalIds) {
        historyObserverJob?.cancel()
        historyObserverJob = viewModelScope.launch {
            catalogRepository.observeWatchHistoryForAnime(seasonIds).collectLatest { history ->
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

    fun toggleSynopsis() {
        _state.update { it.copy(isSynopsisExpanded = !it.isSynopsisExpanded) }
    }

    fun toggleWatchlist() {
        val detail = _state.value.detail ?: return
        val previousStatus = _state.value.watchlistStatus
        val primaryId = _state.value.resolvedIds?.primary ?: _state.value.animeId
        val merged = _state.value.resolvedIds?.let { detail.copy(ids = it) } ?: detail
        viewModelScope.launch {
            if (previousStatus != null) {
                catalogRepository.removeFromWatchlist(primaryId)
                showUndoableMessage("Removed from Library") {
                    catalogRepository.upsertWatchlist(merged, previousStatus)
                }
            } else {
                // Saving means "plan to watch"; WATCHING is earned by playing.
                catalogRepository.upsertWatchlist(merged, WatchlistStatus.PLANNING)
                showUndoableMessage("Saved to Planning") {
                    catalogRepository.removeFromWatchlist(primaryId)
                }
            }
        }
    }

    fun setWatchlistPickerVisible(visible: Boolean) {
        _state.update { it.copy(showWatchlistPicker = visible) }
    }

    fun setWatchlistStatus(status: WatchlistStatus?) {
        val detail = _state.value.detail ?: return
        val previousStatus = _state.value.watchlistStatus
        val primaryId = _state.value.resolvedIds?.primary ?: _state.value.animeId
        val merged = _state.value.resolvedIds?.let { detail.copy(ids = it) } ?: detail
        viewModelScope.launch {
            if (status == null) {
                catalogRepository.removeFromWatchlist(primaryId)
                if (previousStatus != null) {
                    showUndoableMessage("Removed from Library") {
                        catalogRepository.upsertWatchlist(merged, previousStatus)
                    }
                } else {
                    _effects.trySend(DetailsEffect.ShowMessage("Removed from Library"))
                }
            } else {
                catalogRepository.upsertWatchlist(merged, status)
                showUndoableMessage("Saved to ${status.label}") {
                    if (previousStatus != null) {
                        catalogRepository.upsertWatchlist(merged, previousStatus)
                    } else {
                        catalogRepository.removeFromWatchlist(primaryId)
                    }
                }
            }
            _state.update { it.copy(showWatchlistPicker = false) }
        }
    }

    fun refreshEpisodes() {
        val current = _state.value
        val activeId = current.activePlaybackAnimeId
        val anchorId = current.animeId
        if (activeId.isNotBlank() && activeId != anchorId) {
            selectSeason(activeId, forceRefresh = true)
        } else if (anchorId.isNotBlank()) {
            load(canonicalId = anchorId, forceRefresh = true)
        }
    }

    fun toggleEpisodeWatched(episode: MergedEpisode) {
        val detail = _state.value.activePlaybackDetail ?: return
        val ids = _state.value.activePlaybackIds ?: detail.ids
        val primaryId = ids.primary.ifBlank { _state.value.activePlaybackAnimeId }
        val previousHistory = _state.value.watchHistory
        viewModelScope.launch {
            if (episode.isWatched) {
                if (episode.number <= 1) {
                    catalogRepository.clearWatchHistoryEntry(primaryId)
                } else {
                    val prevEp = _state.value.episodes.firstOrNull { it.number == episode.number - 1 }
                    catalogRepository.upsertWatchProgress(
                        DetailsSeasonMapper.buildWatchedHistoryEntry(
                            primaryId = primaryId,
                            ids = ids,
                            detail = detail,
                            episodeNumber = episode.number - 1,
                            episode = prevEp,
                            preferredCategory = _state.value.preferredCategory,
                        ),
                    )
                }
                showUndoableMessage("Episode ${episode.number} marked as unwatched") {
                    restoreWatchHistory(primaryId, previousHistory)
                }
            } else {
                catalogRepository.upsertWatchProgress(
                    DetailsSeasonMapper.buildWatchedHistoryEntry(
                        primaryId = primaryId,
                        ids = ids,
                        detail = detail,
                        episodeNumber = episode.number,
                        episode = episode,
                        preferredCategory = _state.value.preferredCategory,
                    ),
                )
                showUndoableMessage("Episode ${episode.number} marked as watched") {
                    restoreWatchHistory(primaryId, previousHistory)
                }
            }
        }
    }

    fun markPreviousEpisodesWatched(episode: MergedEpisode) {
        if (episode.number <= 1) return
        val detail = _state.value.activePlaybackDetail ?: return
        val ids = _state.value.activePlaybackIds ?: detail.ids
        val primaryId = ids.primary.ifBlank { _state.value.activePlaybackAnimeId }
        val targetNumber = episode.number - 1
        val prevEp = _state.value.episodes.firstOrNull { it.number == targetNumber }
        val previousHistory = _state.value.watchHistory
        viewModelScope.launch {
            catalogRepository.upsertWatchProgress(
                DetailsSeasonMapper.buildWatchedHistoryEntry(
                    primaryId = primaryId,
                    ids = ids,
                    detail = detail,
                    episodeNumber = targetNumber,
                    episode = prevEp,
                    preferredCategory = _state.value.preferredCategory,
                ),
            )
            showUndoableMessage("Marked episodes 1–$targetNumber as watched") {
                restoreWatchHistory(primaryId, previousHistory)
            }
        }
    }

    fun handleEpisodeDownloadClick(episode: MergedEpisode) {
        if (!episode.isReleased) {
            val suffix = episode.releaseNote?.let { " ($it)" }.orEmpty()
            _effects.trySend(DetailsEffect.ShowMessage("Episode ${episode.number} hasn't aired yet$suffix"))
            return
        }
        val store = downloadStore ?: return
        val existing = _state.value.downloadsByEpisode[episode.number]

        viewModelScope.launch {
            if (existing != null) {
                when (DownloadStatus.fromWire(existing.status)) {
                    DownloadStatus.DOWNLOADING, DownloadStatus.QUEUED -> {
                        store.pauseDownload(existing.downloadId)
                        _effects.trySend(DetailsEffect.ShowMessage("Paused Episode ${episode.number} download"))
                        return@launch
                    }
                    DownloadStatus.PAUSED -> {
                        store.resumeDownload(existing.downloadId)
                        _effects.trySend(DetailsEffect.ShowMessage("Resumed Episode ${episode.number} download"))
                        return@launch
                    }
                    DownloadStatus.COMPLETED -> {
                        _effects.trySend(DetailsEffect.ShowMessage("Episode ${episode.number} is available offline"))
                        return@launch
                    }
                    DownloadStatus.FAILED -> Unit
                }
            }
            openEpisodeDownloadPicker(episode)
        }
    }

    fun openEpisodeDownloadPicker(episode: MergedEpisode) {
        val detail = _state.value.activePlaybackDetail ?: return
        val resolver = downloadResolver ?: return
        val activeId = _state.value.activePlaybackAnimeId
        val ids = (_state.value.activePlaybackIds ?: detail.ids).copy(
            primary = activeId.ifBlank { detail.id },
        )

        downloadPickerJob?.cancel()
        downloadPickerJob = viewModelScope.launch {
            val prefs = preferencesStore.current()
            resolver.resolveCandidates(
                scope = this,
                detail = detail,
                ids = ids,
                episode = episode,
                prefs = prefs,
            ) { pickerUpdate ->
                _state.update { state ->
                    val preservedCategory = state.episodeDownloadPicker?.selectedCategory
                    state.copy(
                        episodeDownloadPicker = pickerUpdate.copy(
                            selectedCategory = preservedCategory ?: pickerUpdate.selectedCategory,
                        ),
                    )
                }
            }
        }
    }

    fun selectDownloadPickerCategory(category: AudioCategory?) {
        _state.update { state ->
            val current = state.episodeDownloadPicker ?: return@update state
            state.copy(episodeDownloadPicker = current.copy(selectedCategory = category))
        }
    }

    fun startDownloadFromPicker(candidate: DownloadStreamCandidate) {
        val store = downloadStore ?: return
        val detail = _state.value.activePlaybackDetail ?: return
        val heroDetail = _state.value.detail ?: detail
        val picker = _state.value.episodeDownloadPicker ?: return
        val activeId = _state.value.activePlaybackAnimeId
        val ids = (_state.value.activePlaybackIds ?: detail.ids).copy(
            primary = activeId.ifBlank { detail.id },
        )
        val ep = picker.episode
        downloadPickerJob?.cancel()
        _state.update { it.copy(episodeDownloadPicker = null) }

        viewModelScope.launch {
            val prefs = preferencesStore.current()
            val result = store.enqueueEpisodeWithSource(
                animePrimaryId = ids.primary,
                canonicalIds = ids,
                animeTitle = _state.value.displayTopBarTitle ?: detail.displayTitle,
                posterUrl = heroDetail.poster ?: heroDetail.banner,
                episodeNumber = ep.number,
                episodeId = ep.id,
                episodeTitle = ep.displayTitle,
                thumbnailUrl = ep.thumbnail ?: heroDetail.banner ?: heroDetail.poster,
                category = candidate.source.category,
                source = candidate.source,
                externalSubtitles = picker.subtitles,
                preferredQuality = prefs.preferredQuality,
                episodeDurationSeconds = ep.durationSeconds,
            )
            result.onSuccess {
                _effects.trySend(
                    DetailsEffect.ShowMessage("Queued Ep ${ep.number} (${candidate.addonName} · ${candidate.source.quality})"),
                )
            }.onFailure { err ->
                _effects.trySend(DetailsEffect.ShowMessage(err.message ?: "Failed to queue Ep ${ep.number}"))
            }
        }
    }

    fun dismissEpisodeDownloadPicker() {
        downloadPickerJob?.cancel()
        _state.update { it.copy(episodeDownloadPicker = null) }
    }

    private suspend fun restoreWatchHistory(
        primaryId: String,
        previousHistory: WatchHistoryEntity?,
    ) {
        if (previousHistory != null) {
            catalogRepository.upsertWatchProgress(previousHistory)
        } else {
            catalogRepository.clearWatchHistoryEntry(primaryId)
        }
    }

    fun deleteEpisodeDownload(episodeNumber: Int) {
        val store = downloadStore ?: return
        val existing = _state.value.downloadsByEpisode[episodeNumber] ?: return
        if (episodeNumber in _state.value.pendingDownloadDeletions) return
        // Deletion destroys files, so it is deferred behind the Undo window;
        // the row hides immediately via pendingDownloadDeletions.
        _state.update { it.copy(pendingDownloadDeletions = it.pendingDownloadDeletions + episodeNumber) }
        pendingDeleteJobs[episodeNumber]?.cancel()
        pendingDeleteJobs[episodeNumber] = viewModelScope.launch {
            delay(DOWNLOAD_DELETE_UNDO_WINDOW_MS)
            store.cancelAndDeleteDownload(existing.downloadId)
            pendingDeleteJobs.remove(episodeNumber)
            _state.update { it.copy(pendingDownloadDeletions = it.pendingDownloadDeletions - episodeNumber) }
        }
        showUndoableMessage("Removed Episode $episodeNumber download") {
            pendingDeleteJobs.remove(episodeNumber)?.cancel()
            _state.update { it.copy(pendingDownloadDeletions = it.pendingDownloadDeletions - episodeNumber) }
        }
    }

    fun openBatchDownloadSheet() {
        _state.update { it.copy(showBatchDownloadSheet = true) }
    }

    fun dismissBatchDownloadSheet() {
        _state.update { it.copy(showBatchDownloadSheet = false) }
    }

    fun startBatchDownload(
        category: AudioCategory,
        quality: String,
        episodes: List<MergedEpisode>,
    ) {
        val store = downloadStore ?: return
        val detail = _state.value.activePlaybackDetail ?: return
        val heroDetail = _state.value.detail ?: detail
        val activeId = _state.value.activePlaybackAnimeId
        val ids = (_state.value.activePlaybackIds ?: detail.ids).copy(
            primary = activeId.ifBlank { detail.id },
        )
        _state.update { it.copy(showBatchDownloadSheet = false) }
        if (episodes.isEmpty()) return

        store.enqueueBatchEpisodes(
            detail = detail.copy(
                title = _state.value.displayTopBarTitle ?: detail.displayTitle,
                poster = heroDetail.poster ?: detail.poster,
                banner = heroDetail.banner ?: detail.banner,
            ),
            canonicalIds = ids,
            episodes = episodes.map { it.number to (it.id to it.displayTitle) },
            thumbnailsByEp = episodes.associate { it.number to (it.thumbnail ?: heroDetail.banner ?: heroDetail.poster) },
            category = category,
            preferredQuality = quality,
        )
        _effects.trySend(DetailsEffect.ShowMessage("Queued ${episodes.size} episode(s) (${category.name} · $quality)"))
    }

    private companion object {
        /** Matches the Long snackbar duration used for Undo actions. */
        const val DOWNLOAD_DELETE_UNDO_WINDOW_MS = 10_000L
    }
}
