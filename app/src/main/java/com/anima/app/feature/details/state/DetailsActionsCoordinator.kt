package com.anima.app.feature.details.state

import com.anima.app.core.common.suspendRunCatching
import com.anima.app.core.data.WatchProgressRepository
import com.anima.app.core.datastore.UserPreferencesStore
import com.anima.app.core.download.AnimaDownloadStore
import com.anima.app.core.engine.AddonRepository
import com.anima.app.core.model.DownloadStatus
import com.anima.app.core.model.MergedEpisode
import com.anima.app.core.model.WatchlistStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal class DetailsActionsCoordinator(
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<DetailsUiState>,
    private val watchProgressRepository: WatchProgressRepository,
    private val preferencesStore: UserPreferencesStore,
    private val downloadStore: AnimaDownloadStore?,
    addonRepository: AddonRepository?,
    private val emitMessage: (String) -> Unit,
) {
    private val downloadResolver: DetailsDownloadResolver? by lazy {
        addonRepository?.let { DetailsDownloadResolver(it, downloadStore) }
    }

    private var watchlistMutationJob: Job? = null
    private var downloadPickerJob: Job? = null
    private var downloadPickerGeneration: Long = 0L
    private var enqueueSingleInFlight: Boolean = false

    fun resetForNewAnime() {
        downloadPickerGeneration++
        downloadPickerJob?.cancel()
        downloadPickerJob = null
        watchlistMutationJob?.cancel()
        watchlistMutationJob = null
        enqueueSingleInFlight = false
    }

    fun toggleWatchlist() {
        val current = state.value
        val detail = current.detail ?: return
        val currentlySaved = current.watchlistStatus != null
        val targetId = current.resolvedIds?.primary ?: current.animeId
        val merged = current.resolvedIds?.let { detail.copy(ids = it) } ?: detail
        watchlistMutationJob?.cancel()
        watchlistMutationJob = scope.launch {
            suspendRunCatching {
                if (currentlySaved) {
                    watchProgressRepository.removeFromWatchlist(targetId)
                    emitMessage("Removed from My List")
                } else {
                    watchProgressRepository.upsertWatchlist(merged, WatchlistStatus.WATCHING)
                    emitMessage("Added to My List")
                }
            }.onFailure { err ->
                emitMessage(err.message ?: "Unable to update My List")
            }
        }
    }

    fun setWatchlistStatus(status: WatchlistStatus?) {
        val current = state.value
        val detail = current.detail ?: return
        val targetId = current.resolvedIds?.primary ?: current.animeId
        val merged = current.resolvedIds?.let { detail.copy(ids = it) } ?: detail
        watchlistMutationJob?.cancel()
        watchlistMutationJob = scope.launch {
            suspendRunCatching {
                if (status == null) {
                    watchProgressRepository.removeFromWatchlist(targetId)
                    emitMessage("Removed from Library")
                } else {
                    watchProgressRepository.upsertWatchlist(merged, status)
                    emitMessage("Saved to ${status.label}")
                }
            }.onFailure { err ->
                emitMessage(err.message ?: "Unable to update Library")
            }
            state.update { it.copy(showWatchlistPicker = false) }
        }
    }

    fun toggleEpisodeWatched(episode: MergedEpisode) {
        val snapshot = state.value
        val detail = snapshot.activePlaybackDetail ?: return
        val ids = snapshot.activePlaybackIds ?: detail.ids
        val primaryId = ids.primary.ifBlank { snapshot.activePlaybackAnimeId }
        scope.launch {
            suspendRunCatching {
                if (episode.isWatched) {
                    if (episode.number <= 1) {
                        watchProgressRepository.clearWatchHistoryEntry(primaryId)
                    } else {
                        val prevEp = snapshot.episodes.firstOrNull { it.number == episode.number - 1 }
                        watchProgressRepository.upsertWatchProgress(
                            DetailsSeasonMapper.buildWatchedHistoryEntry(
                                primaryId, ids, detail, episode.number - 1, prevEp, snapshot.preferredCategory,
                            ),
                        )
                    }
                    emitMessage("Episode ${episode.number} marked as unwatched")
                } else {
                    watchProgressRepository.upsertWatchProgress(
                        DetailsSeasonMapper.buildWatchedHistoryEntry(
                            primaryId, ids, detail, episode.number, episode, snapshot.preferredCategory,
                        ),
                    )
                    emitMessage("Episode ${episode.number} marked as watched")
                }
            }.onFailure { err ->
                emitMessage(err.message ?: "Unable to update episode progress")
            }
        }
    }

    fun markPreviousEpisodesWatched(episode: MergedEpisode) {
        if (episode.number <= 1) return
        val snapshot = state.value
        val detail = snapshot.activePlaybackDetail ?: return
        val ids = snapshot.activePlaybackIds ?: detail.ids
        val primaryId = ids.primary.ifBlank { snapshot.activePlaybackAnimeId }
        val targetNumber = episode.number - 1
        val prevEp = snapshot.episodes.firstOrNull { it.number == targetNumber }
        scope.launch {
            suspendRunCatching {
                watchProgressRepository.upsertWatchProgress(
                    DetailsSeasonMapper.buildWatchedHistoryEntry(
                        primaryId, ids, detail, targetNumber, prevEp, snapshot.preferredCategory,
                    ),
                )
                emitMessage("Marked episodes 1–$targetNumber as watched")
            }.onFailure { err ->
                emitMessage(err.message ?: "Unable to update watched history")
            }
        }
    }

    fun handleEpisodeDownloadClick(episode: MergedEpisode) {
        if (!episode.isReleased) {
            val suffix = episode.releaseNote?.let { " ($it)" }.orEmpty()
            emitMessage("Episode ${episode.number} hasn't aired yet$suffix")
            return
        }
        val store = downloadStore ?: return
        val existing = state.value.downloadsByEpisode[episode.number]
        if (existing != null) {
            when (DownloadStatus.fromWire(existing.status)) {
                DownloadStatus.DOWNLOADING, DownloadStatus.QUEUED -> {
                    scope.launch {
                        suspendRunCatching { store.pauseDownload(existing.downloadId) }
                            .onSuccess { emitMessage("Paused Episode ${episode.number} download") }
                    }
                    return
                }
                DownloadStatus.PAUSED -> {
                    scope.launch {
                        suspendRunCatching { store.resumeDownload(existing.downloadId) }
                            .onSuccess { emitMessage("Resumed Episode ${episode.number} download") }
                    }
                    return
                }
                DownloadStatus.COMPLETED -> {
                    emitMessage("Episode ${episode.number} is available offline")
                    return
                }
                DownloadStatus.FAILED -> Unit
            }
        }
        openEpisodeDownloadPicker(episode)
    }

    fun openEpisodeDownloadPicker(episode: MergedEpisode) {
        val snapshot = state.value
        val detail = snapshot.activePlaybackDetail ?: return
        val resolver = downloadResolver ?: return
        val activeId = snapshot.activePlaybackAnimeId
        val ids = (snapshot.activePlaybackIds ?: detail.ids).copy(primary = activeId.ifBlank { detail.id })

        val generation = ++downloadPickerGeneration
        downloadPickerJob?.cancel()
        downloadPickerJob = scope.launch {
            suspendRunCatching {
                val prefs = preferencesStore.current()
                resolver.resolveCandidates(detail, ids, episode, prefs) { pickerUpdate ->
                    if (generation != downloadPickerGeneration) return@resolveCandidates
                    state.update { current ->
                        val sameEp = current.episodeDownloadPicker?.episode?.number == pickerUpdate.episode.number
                        val preservedCat = if (sameEp) current.episodeDownloadPicker?.selectedCategory else null
                        current.copy(episodeDownloadPicker = pickerUpdate.copy(selectedCategory = preservedCat))
                    }
                }
            }.onFailure { err ->
                if (generation == downloadPickerGeneration) {
                    state.update { current ->
                        val existing = current.episodeDownloadPicker ?: return@update current
                        current.copy(episodeDownloadPicker = existing.copy(isResolving = false, errorMessage = err.message))
                    }
                }
            }
        }
    }

    fun startDownloadFromPicker(candidate: DownloadStreamCandidate) {
        if (enqueueSingleInFlight) return
        val store = downloadStore ?: return
        val snapshot = state.value
        val detail = snapshot.activePlaybackDetail ?: return
        val heroDetail = snapshot.detail ?: detail
        val picker = snapshot.episodeDownloadPicker ?: return
        val activeId = snapshot.activePlaybackAnimeId
        val ids = (snapshot.activePlaybackIds ?: detail.ids).copy(primary = activeId.ifBlank { detail.id })
        val ep = picker.episode

        enqueueSingleInFlight = true
        downloadPickerGeneration++
        downloadPickerJob?.cancel()
        state.update { it.copy(episodeDownloadPicker = null) }

        scope.launch {
            try {
                val result = suspendRunCatching {
                    val prefs = preferencesStore.current()
                    store.enqueueEpisodeWithSource(
                        animePrimaryId = ids.primary, canonicalIds = ids,
                        animeTitle = snapshot.displayTopBarTitle ?: detail.displayTitle,
                        posterUrl = heroDetail.poster ?: heroDetail.banner,
                        episodeNumber = ep.number, episodeId = ep.id, episodeTitle = ep.displayTitle,
                        thumbnailUrl = ep.thumbnail ?: heroDetail.banner ?: heroDetail.poster,
                        category = candidate.source.category, source = candidate.source,
                        externalSubtitles = picker.subtitles, preferredQuality = prefs.preferredQuality,
                        episodeDurationSeconds = ep.durationSeconds,
                    )
                }.getOrElse { Result.failure(it) }

                result.onSuccess { emitMessage("Queued Ep ${ep.number} (${candidate.addonName} · ${candidate.source.quality})") }
                    .onFailure { err -> emitMessage(err.message ?: "Failed to queue Ep ${ep.number}") }
            } finally {
                enqueueSingleInFlight = false
            }
        }
    }

    fun dismissEpisodeDownloadPicker() {
        downloadPickerGeneration++
        downloadPickerJob?.cancel()
        state.update { it.copy(episodeDownloadPicker = null) }
    }

    fun deleteEpisodeDownload(episodeNumber: Int) {
        val store = downloadStore ?: return
        val existing = state.value.downloadsByEpisode[episodeNumber] ?: return
        store.cancelAndDeleteDownload(existing.downloadId)
        emitMessage("Removed Episode $episodeNumber download")
    }
}
