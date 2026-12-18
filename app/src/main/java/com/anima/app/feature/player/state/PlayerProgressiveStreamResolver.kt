package com.anima.app.feature.player.state

import com.anima.app.core.data.AnimePlaybackPrefsEntity
import com.anima.app.core.data.WatchProgressRepository
import com.anima.app.core.datastore.UserPreferences
import com.anima.app.core.engine.AddonRepository
import com.anima.app.core.model.AnimeIdentity
import com.anima.app.core.model.CanonicalIds
import com.anima.app.core.model.EpisodeKind
import com.anima.app.core.model.EpisodeRef
import com.anima.app.core.model.ManifestAddon
import com.anima.app.core.model.PlayCategory
import com.anima.app.core.model.ProgressiveEvent
import com.anima.app.core.model.SkipMarker
import com.anima.app.core.model.StreamQueryCategory
import com.anima.app.core.model.StreamSource
import com.anima.app.core.model.SubtitleTrack
import com.anima.app.core.playback.Media3PlayerManager
import com.anima.app.core.playback.PlayerLaunchArgs
import com.anima.app.core.playback.SkipTimeMatcher
import com.anima.app.core.playback.StreamSelector
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.math.abs

/**
 * Collects progressive stream, subtitle, and skip events from enabled addons,
 * manages the initial grace-window startup trigger, and surfaces empty-stream hints.
 */
internal class PlayerProgressiveStreamResolver(
    private val session: PlayerSessionData,
    private val uiState: MutableStateFlow<PlayerUiState>,
    private val playerManager: Media3PlayerManager,
    private val addonRepository: AddonRepository,
    private val watchProgressRepository: WatchProgressRepository,
    private val applyCategoryAndSubFilter: (List<StreamSource>, PlayCategory, SubFilterMode) -> List<StreamSource>,
    private val rebuildGroups: (
        addons: List<ManifestAddon>,
        streams: List<StreamSource>,
        activeStream: StreamSource?,
        subtitles: List<SubtitleTrack>,
        loadingAddonIds: Set<String>,
    ) -> List<ProviderStreamGroup>,
) {
    suspend fun collectProgressiveStreams(
        args: PlayerLaunchArgs,
        seedIds: CanonicalIds,
        prefs: UserPreferences,
        animePrefs: AnimePlaybackPrefsEntity?,
        streamAddons: List<ManifestAddon>,
        effectiveSubLang: String,
        resumeMs: Long,
        generation: Long,
    ) {
        if (generation != session.loadGeneration) return
        val finalIds = session.resolvedIds ?: seedIds
        val identity = session.resolvedMeta?.let { watchProgressRepository.buildAnimeIdentity(it, finalIds) }
            ?: AnimeIdentity(id = finalIds.primary, ids = finalIds, title = uiState.value.animeTitle, episodeCount = uiState.value.totalEpisodes)
        val episodeRef = session.currentEpisodeMeta?.toEpisodeRef()
            ?: EpisodeRef(number = args.episodeNumber, absoluteNumber = args.episodeNumber, kind = EpisodeKind.REGULAR)

        val stateMutex = Mutex()
        val collectedSkips = mutableListOf<SkipMarker>()
        var playbackStarted = false
        var graceWindowJob: Job? = null

        fun rankCategoryStreams(
            cat: PlayCategory = uiState.value.category,
            filterMode: SubFilterMode = uiState.value.subFilterMode,
        ): List<StreamSource> = applyCategoryAndSubFilter(session.sessionStreams, cat, filterMode)

        suspend fun startPlaybackNow() {
            if (playbackStarted || generation != session.loadGeneration) return
            val targetCat = uiState.value.category
            val ranked = rankCategoryStreams(targetCat, uiState.value.subFilterMode)
            if (ranked.isEmpty()) return
            playbackStarted = true
            val firstStream = ranked.first()
            val counts = PlayerStreamHelper.computeStreamCounts(session.sessionStreams)
            val mergedSkips = SkipTimeMatcher.mergeSkipMarkers(
                streamMarkers = collectedSkips + session.currentEpisodeMeta?.skipMarkers.orEmpty(),
                dedicatedSkipMarkers = uiState.value.skipMarkers,
            )
            uiState.update { state ->
                state.copy(
                    isLoading = false,
                    errorMessage = null,
                    activeAddonId = firstStream.addonId,
                    streams = ranked,
                    subCount = counts.subCount,
                    dubCount = counts.dubCount,
                    dualAudioCount = counts.dualCount,
                    hasHardsubInSub = counts.hasHardsubInSub,
                    skipMarkers = mergedSkips,
                    providerGroups = rebuildGroups(streamAddons, ranked, firstStream, session.sessionSubtitles, session.sessionLoadingAddons),
                )
            }
            playerManager.loadSources(
                sources = ranked,
                subtitles = session.sessionSubtitles.toList(),
                title = "${uiState.value.animeTitle} - Ep ${args.episodeNumber}",
                startPositionMs = resumeMs,
                isDubMode = targetCat == PlayCategory.DUB,
                preferLibass = prefs.preferLibassSubtitles,
                preferredSubLang = effectiveSubLang,
                subtitlesDisabledByUser = session.subtitlesExplicitlyOff,
            )
            if (abs(session.normalPlaybackSpeed - 1.0f) > 0.01f) {
                playerManager.setPlaybackSpeed(session.normalPlaybackSpeed)
            }
        }

        coroutineScope {
            addonRepository.resolvePlaybackProgressive(
                anime = identity,
                episode = episodeRef,
                category = StreamQueryCategory.ALL,
                preferredLanguages = listOf(effectiveSubLang, "en").distinct(),
            ).collect { event ->
                if (generation != session.loadGeneration) return@collect
                when (event) {
                    is ProgressiveEvent.Source -> stateMutex.withLock {
                        if (generation != session.loadGeneration) return@withLock
                        val incoming = event.source
                        session.sessionStreams.add(incoming)
                        val targetCat = uiState.value.category
                        val counts = PlayerStreamHelper.computeStreamCounts(session.sessionStreams)
                        val ranked = rankCategoryStreams(targetCat, uiState.value.subFilterMode)
                        val matchesCat = StreamSelector.matchesCategory(incoming, targetCat)
                        if (playbackStarted) {
                            if (ranked.isNotEmpty()) playerManager.updateRankedCandidates(ranked)
                            uiState.update { st ->
                                st.copy(
                                    streams = ranked,
                                    subCount = counts.subCount,
                                    dubCount = counts.dubCount,
                                    dualAudioCount = counts.dualCount,
                                    hasHardsubInSub = counts.hasHardsubInSub,
                                    providerGroups = rebuildGroups(streamAddons, ranked, st.activeStream ?: ranked.firstOrNull(), session.sessionSubtitles, session.sessionLoadingAddons),
                                )
                            }
                        } else {
                            uiState.update { st ->
                                st.copy(subCount = counts.subCount, dubCount = counts.dubCount, dualAudioCount = counts.dualCount, hasHardsubInSub = counts.hasHardsubInSub)
                            }
                            if (matchesCat) {
                                val matchesPref = animePrefs?.let { ap ->
                                    ap.addonId.equals(incoming.addonId, ignoreCase = true) &&
                                        (ap.server.isNullOrBlank() || ap.server.equals(incoming.server, ignoreCase = true))
                                } == true
                                if (matchesPref) {
                                    graceWindowJob?.cancel()
                                    startPlaybackNow()
                                } else if (graceWindowJob == null) {
                                    graceWindowJob = launch {
                                        delay(PlayerViewModel.STREAM_GRACE_WINDOW_MS)
                                        stateMutex.withLock { startPlaybackNow() }
                                    }
                                }
                            }
                        }
                    }
                    is ProgressiveEvent.Subtitle -> stateMutex.withLock {
                        if (generation != session.loadGeneration) return@withLock
                        session.sessionSubtitles.add(event.subtitle)
                        if (playbackStarted) {
                            playerManager.appendSubtitles(listOf(event.subtitle))
                            val ranked = rankCategoryStreams()
                            uiState.update { st ->
                                st.copy(providerGroups = rebuildGroups(streamAddons, ranked, st.activeStream, session.sessionSubtitles, session.sessionLoadingAddons))
                            }
                        }
                    }
                    is ProgressiveEvent.Skip -> stateMutex.withLock {
                        if (generation != session.loadGeneration) return@withLock
                        collectedSkips.add(event.marker)
                        uiState.update { st ->
                            st.copy(skipMarkers = SkipTimeMatcher.mergeSkipMarkers(st.skipMarkers + event.marker, emptyList()))
                        }
                    }
                    is ProgressiveEvent.AddonCompleted -> stateMutex.withLock {
                        if (generation != session.loadGeneration) return@withLock
                        session.sessionLoadingAddons.remove(event.addonId)
                        val ranked = rankCategoryStreams()
                        if (!playbackStarted && ranked.isNotEmpty() && graceWindowJob == null) {
                            startPlaybackNow()
                        } else {
                            uiState.update { st ->
                                st.copy(
                                    streams = ranked,
                                    providerGroups = rebuildGroups(streamAddons, ranked, st.activeStream, session.sessionSubtitles, session.sessionLoadingAddons),
                                )
                            }
                        }
                    }
                    is ProgressiveEvent.Diagnostic, is ProgressiveEvent.Progress -> Unit
                }
            }
            graceWindowJob?.cancel()
            stateMutex.withLock {
                if (!playbackStarted && generation == session.loadGeneration && rankCategoryStreams().isNotEmpty()) {
                    startPlaybackNow()
                }
            }
        }

        if (generation != session.loadGeneration) return
        val finalCounts = PlayerStreamHelper.computeStreamCounts(session.sessionStreams)
        session.sessionLoadingAddons.clear()
        uiState.update { st ->
            st.copy(
                isResolvingStreams = false,
                subCount = finalCounts.subCount,
                dubCount = finalCounts.dubCount,
                dualAudioCount = finalCounts.dualCount,
                hasHardsubInSub = finalCounts.hasHardsubInSub,
                providerGroups = rebuildGroups(streamAddons, st.streams, st.activeStream, session.sessionSubtitles, emptySet()),
            )
        }
        if (!playbackStarted) {
            val activeCat = uiState.value.category
            val categoryLabel = if (activeCat == PlayCategory.DUB) "Dub" else "Sub"
            val altHint = when {
                activeCat == PlayCategory.DUB && finalCounts.subCount > 0 -> " Tap SUB (${finalCounts.subCount}) in Sources below."
                activeCat == PlayCategory.SUB && finalCounts.dubCount > 0 -> " Tap DUB (${finalCounts.dubCount}) in Sources below."
                else -> ""
            }
            uiState.update {
                it.copy(
                    isLoading = false,
                    isResolvingStreams = false,
                    errorMessage = "No $categoryLabel streams available for Episode ${args.episodeNumber}.$altHint",
                )
            }
        }
    }
}
