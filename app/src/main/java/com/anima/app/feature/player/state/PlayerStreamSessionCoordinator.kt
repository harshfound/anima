package com.anima.app.feature.player.state

import com.anima.app.core.common.suspendRunCatching
import com.anima.app.core.data.AnimeDetailService
import com.anima.app.core.data.AnimePlaybackPrefsEntity
import com.anima.app.core.data.CanonicalIdHelper
import com.anima.app.core.data.WatchHistoryEntity
import com.anima.app.core.data.WatchProgressRepository
import com.anima.app.core.datastore.UserPreferences
import com.anima.app.core.datastore.UserPreferencesStore
import com.anima.app.core.download.AnimaDownloadStore
import com.anima.app.core.engine.AddonRepository
import com.anima.app.core.model.AddonResource
import com.anima.app.core.model.CanonicalIds
import com.anima.app.core.model.ManifestAddon
import com.anima.app.core.model.PlayCategory
import com.anima.app.core.model.StreamSource
import com.anima.app.core.model.SubtitleTrack
import com.anima.app.core.playback.Media3PlayerManager
import com.anima.app.core.playback.PlayerLaunchArgs
import com.anima.app.core.playback.SkipTimeMatcher
import com.anima.app.core.playback.StreamBadge
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withTimeoutOrNull

internal class PlayerStreamSessionCoordinator(
    private val session: PlayerSessionData,
    private val uiState: MutableStateFlow<PlayerUiState>,
    private val playerManager: Media3PlayerManager,
    private val addonRepository: AddonRepository,
    private val animeDetailService: AnimeDetailService,
    private val watchProgressRepository: WatchProgressRepository,
    private val preferencesStore: UserPreferencesStore,
    private val downloadStore: AnimaDownloadStore?,
) {
    private val progressiveResolver = PlayerProgressiveStreamResolver(
        session = session,
        uiState = uiState,
        playerManager = playerManager,
        addonRepository = addonRepository,
        watchProgressRepository = watchProgressRepository,
        applyCategoryAndSubFilter = ::applyCategoryAndSubFilter,
        rebuildGroups = ::rebuildGroups,
    )

    suspend fun resolveAndPlay(
        args: PlayerLaunchArgs,
        overridePositionMs: Long?,
    ) {
        val generation = ++session.loadGeneration
        uiState.update { it.copy(isLoading = true, isResolvingStreams = true, errorMessage = null, activeSkip = null) }

        val seedIds = session.resolvedIds ?: CanonicalIdHelper.canonicalize(args.animeId)
        val prefs = preferencesStore.current()
        if (generation != session.loadGeneration) return
        session.currentPrefs = prefs

        val animePrefs = suspendRunCatching { watchProgressRepository.getAnimePlaybackPrefs(seedIds) }.getOrNull()
        if (generation != session.loadGeneration) return
        session.currentAnimePrefs = animePrefs
        session.subtitlesExplicitlyOff = animePrefs?.subtitleLang.equals("off", ignoreCase = true)

        val streamAddons = addonRepository.getEnabledAddons(AddonResource.STREAMS)
        if (generation != session.loadGeneration) return
        session.addonPriorityById = streamAddons.associate { it.id to it.priority }
        session.addonById = streamAddons.associateBy { it.id }
        playerManager.updateAddonMetadata(streamAddons.associate { it.id to it.name })

        val savedHistory = suspendRunCatching { watchProgressRepository.getWatchHistoryForAnime(seedIds) }.getOrNull()
        if (generation != session.loadGeneration) return
        val resumeMs = overridePositionMs ?: args.resumePositionMs ?: run {
            if (savedHistory != null &&
                savedHistory.episodeNumber == args.episodeNumber &&
                !savedHistory.completed &&
                savedHistory.positionMs > 1_500L
            ) {
                savedHistory.positionMs
            } else {
                0L
            }
        }

        val effectiveSubLang = prepareInitialUiState(args, seedIds, prefs, animePrefs, streamAddons, savedHistory)

        if (!args.forceOnline && tryLoadOfflineDownload(args, seedIds, prefs, effectiveSubLang, resumeMs, generation)) {
            return
        }
        if (generation != session.loadGeneration) return

        if (streamAddons.isEmpty()) {
            uiState.update {
                it.copy(
                    isLoading = false,
                    isResolvingStreams = false,
                    noStreamAddonsConfigured = true,
                    errorMessage = null,
                )
            }
            return
        }

        hydrateDetailMetadataIfMissing(args, seedIds, generation)
        if (generation != session.loadGeneration) return
        progressiveResolver.collectProgressiveStreams(args, seedIds, prefs, animePrefs, streamAddons, effectiveSubLang, resumeMs, generation)
    }

    private suspend fun hydrateDetailMetadataIfMissing(args: PlayerLaunchArgs, seedIds: CanonicalIds, generation: Long) {
        if (session.resolvedMeta != null) return
        val detail = withTimeoutOrNull(4_500L) {
            animeDetailService.observeAnimeDetail(seedIds.primary, seedIds)
                .filter { it.data != null }
                .first()
                .data
        } ?: return
        if (generation != session.loadGeneration) return

        session.resolvedMeta = detail.meta
        session.resolvedIds = detail.ids
        session.cachedEpisodes = detail.episodeGuide.regularEpisodes
        session.currentEpisodeMeta = detail.episodeGuide.findEpisode(args.episodeNumber, includeSpecials = true)
        uiState.update { state ->
            val ranges = PlayerStreamHelper.buildEpisodeRanges(session.cachedEpisodes)
            val rangeIdx = ranges.indexOfFirst { args.episodeNumber in it.startEpisode..it.endEpisode }.coerceAtLeast(0)
            state.copy(
                canonicalIds = detail.ids,
                animeTitle = detail.meta.displayTitle,
                posterUrl = state.posterUrl ?: detail.meta.poster,
                logoUrl = state.logoUrl ?: detail.meta.logoUrl,
                episodes = session.cachedEpisodes,
                episodeTitle = session.currentEpisodeMeta?.title ?: state.episodeTitle,
                totalEpisodes = detail.meta.episodeCount ?: state.totalEpisodes,
                episodeRanges = ranges,
                selectedEpisodeRangeIndex = rangeIdx,
                hasNextEpisode = PlayerStreamHelper.computeHasNextEpisode(
                    session.cachedEpisodes,
                    args.episodeNumber,
                    detail.meta.episodeCount,
                ),
                skipMarkers = SkipTimeMatcher.mergeSkipMarkers(
                    streamMarkers = state.skipMarkers,
                    dedicatedSkipMarkers = session.currentEpisodeMeta?.skipMarkers.orEmpty(),
                ),
            )
        }
    }

    private fun prepareInitialUiState(
        args: PlayerLaunchArgs,
        seedIds: CanonicalIds,
        prefs: UserPreferences,
        animePrefs: AnimePlaybackPrefsEntity?,
        streamAddons: List<ManifestAddon>,
        savedHistory: WatchHistoryEntity?,
    ): String {
        val initialTitle = session.resolvedMeta?.displayTitle?.takeIf { it.isNotBlank() }
            ?: savedHistory?.title?.takeIf { it.isNotBlank() }
            ?: "Episode ${args.episodeNumber}"
        val matchedEpisode = session.cachedEpisodes.firstOrNull { it.number == args.episodeNumber }
        if (matchedEpisode != null) session.currentEpisodeMeta = matchedEpisode

        val availableCats = streamAddons
            .flatMap { it.categories }
            .distinct()
            .filter { it == PlayCategory.SUB || it == PlayCategory.DUB }
            .ifEmpty { listOf(PlayCategory.SUB, PlayCategory.DUB) }

        val loadingAddonIds = streamAddons.mapTo(LinkedHashSet()) { it.id }
        session.sessionStreams.clear()
        session.sessionSubtitles.clear()
        session.sessionLoadingAddons.clear()
        session.sessionLoadingAddons.addAll(loadingAddonIds)
        session.resolvedEpisodeNumberForStreams = args.episodeNumber

        val initialGroups = rebuildGroups(streamAddons, emptyList(), null, emptyList(), loadingAddonIds)
        val initialRanges = PlayerStreamHelper.buildEpisodeRanges(session.cachedEpisodes)
        val initialRangeIdx = initialRanges.indexOfFirst { args.episodeNumber in it.startEpisode..it.endEpisode }.coerceAtLeast(0)
        val effectiveSubLang = animePrefs?.subtitleLang?.takeUnless { it.equals("off", ignoreCase = true) }
            ?: prefs.preferredSubtitleLang

        uiState.update {
            it.copy(
                animeId = seedIds.primary,
                canonicalIds = seedIds,
                animeTitle = initialTitle,
                posterUrl = session.resolvedMeta?.poster ?: savedHistory?.posterUrl,
                logoUrl = session.resolvedMeta?.logoUrl,
                animeFormat = session.resolvedMeta?.format ?: it.animeFormat,
                episodeNumber = args.episodeNumber,
                episodeTitle = session.currentEpisodeMeta?.title,
                totalEpisodes = session.resolvedMeta?.episodeCount ?: it.totalEpisodes,
                episodes = session.cachedEpisodes,
                episodeRanges = initialRanges,
                selectedEpisodeRangeIndex = initialRangeIdx,
                hasPrevEpisode = args.episodeNumber > 1 || session.cachedEpisodes.any { ep -> ep.number < args.episodeNumber },
                hasNextEpisode = PlayerStreamHelper.computeHasNextEpisode(
                    session.cachedEpisodes,
                    args.episodeNumber,
                    session.resolvedMeta?.episodeCount ?: it.totalEpisodes,
                ),
                category = args.category,
                availableCategories = availableCats,
                subFilterMode = SubFilterMode.ALL,
                subCount = 0,
                dubCount = 0,
                dualAudioCount = 0,
                hasHardsubInSub = false,
                availableAddons = streamAddons,
                providerGroups = initialGroups,
                streams = emptyList(),
                isAutoBestStream = true,
                preferredSubtitleLang = effectiveSubLang,
                subtitleFontSizeSp = prefs.subtitleFontSizeSp,
                subtitleStyle = prefs.subtitleStyle,
                skipMarkers = session.currentEpisodeMeta?.skipMarkers.orEmpty(),
                activeDrawer = if (args.openServersSheet) PlaybackDrawer.SERVERS else PlaybackDrawer.NONE,
                isLoading = true,
                isResolvingStreams = true,
                isOfflinePlayback = false,
                noStreamAddonsConfigured = false,
                errorMessage = null,
            )
        }
        return effectiveSubLang
    }

    private suspend fun tryLoadOfflineDownload(
        args: PlayerLaunchArgs,
        seedIds: CanonicalIds,
        prefs: UserPreferences,
        effectiveSubLang: String,
        resumeMs: Long,
        generation: Long,
    ): Boolean {
        val offlinePlayback = downloadStore?.getCompletedOfflinePlayback(seedIds, args.episodeNumber, args.category)
            ?: return false
        if (generation != session.loadGeneration) return true
        val title = uiState.value.animeTitle
        val offlineSource = playerManager.loadOfflineDownload(
            resolved = offlinePlayback,
            title = "$title · Ep ${args.episodeNumber}",
            startPositionMs = resumeMs,
            isDubMode = args.category == PlayCategory.DUB,
            preferLibass = prefs.preferLibassSubtitles,
            preferredSubLang = effectiveSubLang,
            subtitlesDisabledByUser = session.subtitlesExplicitlyOff,
            subtitleStyle = prefs.subtitleStyle,
        )
        val offlineGroup = ProviderStreamGroup(
            addonId = offlineSource.addonId,
            addonName = "Offline Download",
            isLoading = false,
            servers = listOf(ServerCardModel(stream = offlineSource, badges = listOf(StreamBadge("OFFLINE", true)), isSelected = true)),
        )
        uiState.update {
            it.copy(
                isLoading = false,
                isResolvingStreams = false,
                isOfflinePlayback = true,
                noStreamAddonsConfigured = false,
                streams = listOf(offlineSource),
                activeStream = offlineSource,
                providerGroups = listOf(offlineGroup),
                statusBanner = "Playing offline download",
                errorMessage = null,
            )
        }
        return true
    }

    fun applyCategoryAndSubFilter(
        sources: List<StreamSource>,
        category: PlayCategory,
        subFilterMode: SubFilterMode,
    ): List<StreamSource> = PlayerStreamHelper.applyCategoryAndSubFilter(
        sources = sources,
        category = category,
        subFilterMode = subFilterMode,
        preferredQuality = session.currentPrefs.preferredQuality,
        animePrefs = session.currentAnimePrefs,
        addonPriorityById = session.addonPriorityById,
    )

    fun rebuildGroups(
        addons: List<ManifestAddon>,
        streams: List<StreamSource>,
        activeStream: StreamSource?,
        subtitles: List<SubtitleTrack>,
        loadingAddonIds: Set<String>,
    ): List<ProviderStreamGroup> = PlayerStreamHelper.rebuildProviderGroups(
        addons = addons,
        streams = streams,
        activeStream = activeStream,
        subtitles = subtitles,
        loadingAddonIds = loadingAddonIds,
        resolveLogo = addonRepository::resolveAddonLogoModel,
    )
}
