package com.anima.app.feature.player.state

import co.touchlab.kermit.Logger
import com.anima.app.core.common.suspendRunCatching
import com.anima.app.core.data.CanonicalIdHelper
import com.anima.app.core.data.WatchHistoryEntity
import com.anima.app.core.data.WatchProgressRepository
import com.anima.app.core.engine.AddonRepository
import com.anima.app.core.model.AnimeMeta
import com.anima.app.core.model.CanonicalIds
import com.anima.app.core.model.EpisodeKind
import com.anima.app.core.model.EpisodeRef
import com.anima.app.core.model.MergedEpisode
import com.anima.app.core.model.PlayCategory
import com.anima.app.core.model.ProgressiveEvent
import com.anima.app.core.playback.Media3PlayerManager
import com.anima.app.core.playback.SkipTimeMatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.math.abs

internal class PlayerProgressCoordinator(
    private val playerManager: Media3PlayerManager,
    private val watchProgressRepository: WatchProgressRepository,
    private val addonRepository: AddonRepository,
    private val applicationScope: CoroutineScope,
) {
    private val log = Logger.withTag("PlayerProgress")
    private val historySaveMutex = Mutex()

    var lastSavedPositionMs: Long = -1L
    var prefetchedNextEpNumber: Int? = null
    var hasMarkedOutroCompletion: Boolean = false

    private var prefetchNextJob: Job? = null
    private var progressSaverJob: Job? = null

    fun resetForEpisode() {
        hasMarkedOutroCompletion = false
        prefetchedNextEpNumber = null
        lastSavedPositionMs = -1L
        prefetchNextJob?.cancel()
    }

    fun startTicker(
        scope: CoroutineScope,
        stateProvider: () -> PlayerUiState,
        resolvedIdsProvider: () -> CanonicalIds?,
    ) {
        progressSaverJob?.cancel()
        progressSaverJob = scope.launch {
            while (isActive) {
                delay(5_000L)
                val state = stateProvider()
                if (state.isPlaying) {
                    persistAsync(scope, state, resolvedIdsProvider(), force = false)
                }
            }
        }
    }

    fun persistAsync(
        scope: CoroutineScope,
        state: PlayerUiState,
        resolvedIds: CanonicalIds?,
        force: Boolean,
        markCompleted: Boolean = false,
    ) {
        if (state.animeId.isBlank()) return
        val pos = playerManager.currentPlaybackPositionMs()
        val dur = playerManager.progress.value.durationMs
        if (!force && abs(pos - lastSavedPositionMs) < 1_000L) return
        lastSavedPositionMs = pos

        scope.launch(Dispatchers.IO) {
            saveHistoryEntry(
                state = state,
                resolvedIds = resolvedIds,
                positionMs = pos,
                durationMs = dur,
                markCompleted = markCompleted || hasMarkedOutroCompletion,
            )
        }
    }

    fun persistOnExit(state: PlayerUiState, resolvedIds: CanonicalIds?) {
        progressSaverJob?.cancel()
        prefetchNextJob?.cancel()
        if (state.animeId.isBlank()) return
        val dur = playerManager.progress.value.durationMs
        val pos = playerManager.currentPlaybackPositionMs()
        applicationScope.launch(Dispatchers.IO + NonCancellable) {
            saveHistoryEntry(
                state = state,
                resolvedIds = resolvedIds,
                positionMs = pos,
                durationMs = dur,
                markCompleted = hasMarkedOutroCompletion,
            )
        }
    }

    fun persistPerAnimePrefs(
        scope: CoroutineScope,
        ids: CanonicalIds,
        addonId: String? = null,
        server: String? = null,
        presentation: String? = null,
        audioLang: String? = null,
        subtitleLang: String? = null,
    ) {
        scope.launch(Dispatchers.IO) {
            suspendRunCatching {
                watchProgressRepository.saveAnimePlaybackPrefs(
                    ids = ids,
                    addonId = addonId,
                    server = server,
                    presentation = presentation,
                    audioLang = audioLang,
                    subtitleLang = subtitleLang,
                )
            }
        }
    }

    fun maybePrefetchNextEpisode(
        scope: CoroutineScope,
        positionMs: Long,
        durationMs: Long,
        currentEp: Int,
        hasNext: Boolean,
        category: PlayCategory,
        resolvedMeta: AnimeMeta?,
        resolvedIds: CanonicalIds?,
        cachedEpisodes: List<MergedEpisode>,
        preferredSubtitleLang: String,
    ) {
        if (!hasNext || durationMs <= 30_000L) return
        if (positionMs < (durationMs * 0.75).toLong()) return
        val nextNum = currentEp + 1
        if (prefetchedNextEpNumber == nextNum) return
        prefetchedNextEpNumber = nextNum

        val meta = resolvedMeta ?: return
        val ids = resolvedIds ?: CanonicalIdHelper.canonicalize(meta.id)
        val identity = watchProgressRepository.buildAnimeIdentity(meta, ids)
        val nextRef = cachedEpisodes.firstOrNull { it.number == nextNum }?.toEpisodeRef()
            ?: EpisodeRef(number = nextNum, absoluteNumber = nextNum, kind = EpisodeKind.REGULAR)

        prefetchNextJob?.cancel()
        prefetchNextJob = scope.launch {
            suspendRunCatching {
                addonRepository.resolvePlaybackProgressive(
                    anime = identity,
                    episode = nextRef,
                    category = category.toQueryCategory(),
                    preferredLanguages = listOf(preferredSubtitleLang, "en").distinct(),
                ).filter { it is ProgressiveEvent.Source || it is ProgressiveEvent.AddonCompleted }
                    .take(3)
                    .collect {}
            }
        }
    }

    private suspend fun saveHistoryEntry(
        state: PlayerUiState,
        resolvedIds: CanonicalIds?,
        positionMs: Long,
        durationMs: Long,
        markCompleted: Boolean,
    ) = withContext(Dispatchers.IO) {
        val ids = resolvedIds ?: CanonicalIdHelper.canonicalize(state.animeId)
        if (ids.primary.isBlank()) return@withContext
        val completed = SkipTimeMatcher.isEpisodeCompleted(
            positionMs = positionMs,
            durationMs = durationMs,
            activeSkip = state.activeSkip,
            markCompleted = markCompleted,
        )
        historySaveMutex.withLock {
            suspendRunCatching {
                watchProgressRepository.upsertWatchProgress(
                    WatchHistoryEntity(
                        primaryId = ids.primary,
                        anilistId = ids.anilist,
                        malId = ids.mal,
                        kitsuId = ids.kitsu,
                        imdbId = ids.imdb,
                        title = state.animeTitle.ifBlank { ids.primary },
                        posterUrl = state.posterUrl,
                        episodeNumber = state.episodeNumber,
                        episodeTitle = state.episodeTitle,
                        positionMs = positionMs.coerceAtLeast(0L),
                        durationMs = durationMs.coerceAtLeast(0L),
                        addonId = state.activeAddonId,
                        category = state.category.wireValue,
                        completed = completed,
                        updatedAtEpochMs = System.currentTimeMillis(),
                    ),
                )
            }.onFailure { err ->
                log.w(err) { "Failed saving WatchHistoryEntity for ${ids.primary}" }
            }
        }
    }
}
