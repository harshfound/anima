package com.anima.app.feature.details.state

import com.anima.app.core.common.Formatters
import com.anima.app.core.common.suspendRunCatching
import com.anima.app.core.datastore.UserPreferences
import com.anima.app.core.download.AnimaDownloadStore
import com.anima.app.core.engine.AddonRepository
import com.anima.app.core.model.AddonResource
import com.anima.app.core.model.AnimeIdentity
import com.anima.app.core.model.AnimeMeta
import com.anima.app.core.model.CanonicalIds
import com.anima.app.core.model.EpisodeKind
import com.anima.app.core.model.EpisodeRef
import com.anima.app.core.model.MergedEpisode
import com.anima.app.core.model.ProgressiveEvent
import com.anima.app.core.model.StreamPresentation
import com.anima.app.core.model.StreamQueryCategory
import com.anima.app.core.model.StreamSource
import com.anima.app.core.model.SubtitleFormat
import com.anima.app.core.model.SubtitleTrack
import com.anima.app.core.playback.StreamFormatting
import com.anima.app.core.playback.StreamSelector
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

internal class DetailsDownloadResolver(
    private val addonRepository: AddonRepository,
    private val downloadStore: AnimaDownloadStore?,
) {
    companion object {
        private const val RESOLVE_TIMEOUT_MS = 22_000L

        fun buildCandidateSnapshot(
            rawSources: List<StreamSource>,
            rawSubtitles: List<SubtitleTrack>,
            sizeLabels: Map<String, String>,
            addonNames: Map<String, String>,
            addonPriority: Map<String, Int>,
            preferredQuality: String,
        ): List<DownloadStreamCandidate> {
            val ranked = StreamSelector.rankDownloadSources(
                sources = rawSources,
                preferredQuality = preferredQuality,
                addonPriorityById = addonPriority,
            )
            return ranked.map { src ->
                val key = StreamSelector.streamIdentityKey(src)
                val matchingSubs = rawSubtitles.filter {
                    it.boundStreamId == null || it.boundStreamId == src.streamId
                }
                val subSummary = when {
                    src.presentation == StreamPresentation.HARDSUB -> "Hardsub"
                    matchingSubs.isNotEmpty() -> {
                        val hasAss = matchingSubs.any {
                            it.format == SubtitleFormat.ASS || it.format == SubtitleFormat.SSA
                        }
                        "${matchingSubs.size} sub${if (matchingSubs.size == 1) "" else "s"}${if (hasAss) " · ASS" else ""}"
                    }
                    else -> null
                }
                val isHls = isHlsSource(src)
                DownloadStreamCandidate(
                    source = src,
                    addonName = StreamFormatting.addonDisplayName(addonNames[src.addonId], src.addonId),
                    sizeLabel = sizeLabels[key] ?: if (isHls) "HLS" else null,
                    subtitleSummary = subSummary,
                )
            }
        }

        private fun isHlsSource(src: StreamSource): Boolean {
            return src.url.contains(".m3u8", ignoreCase = true) ||
                !src.inlinePlaylist.isNullOrBlank() ||
                src.url.startsWith("data:", ignoreCase = true)
        }
    }

    suspend fun resolveCandidates(
        detail: AnimeMeta,
        ids: CanonicalIds,
        episode: MergedEpisode,
        prefs: UserPreferences,
        onStateUpdate: (EpisodeDownloadPickerState) -> Unit,
    ) {
        val streamAddons = addonRepository.getEnabledAddons(AddonResource.STREAMS)
        if (streamAddons.isEmpty()) {
            onStateUpdate(
                EpisodeDownloadPickerState(
                    episode = episode,
                    isResolving = false,
                    noStreamAddonsConfigured = true,
                ),
            )
            return
        }

        val addonNames = streamAddons.associate { it.id to it.name }
        val addonPriority = streamAddons.associate { it.id to it.priority }
        onStateUpdate(EpisodeDownloadPickerState(episode = episode, isResolving = true, selectedCategory = null))

        val mutex = Mutex()
        val rawSources = mutableListOf<StreamSource>()
        val rawSubtitles = mutableListOf<SubtitleTrack>()
        val sizeLabels = ConcurrentHashMap<String, String>()

        suspend fun publish(isResolving: Boolean = true, errorMessage: String? = null) {
            if (!currentCoroutineContext().isActive) return
            val snapshot = mutex.withLock {
                val candidates = buildCandidateSnapshot(
                    rawSources = rawSources.toList(),
                    rawSubtitles = rawSubtitles.toList(),
                    sizeLabels = sizeLabels,
                    addonNames = addonNames,
                    addonPriority = addonPriority,
                    preferredQuality = prefs.preferredQuality,
                )
                EpisodeDownloadPickerState(
                    episode = episode,
                    isResolving = isResolving,
                    selectedCategory = null,
                    candidates = candidates,
                    subtitles = rawSubtitles.toList(),
                    errorMessage = errorMessage,
                )
            }
            if (currentCoroutineContext().isActive) onStateUpdate(snapshot)
        }

        val anime = AnimeIdentity(id = ids.primary, title = detail.displayTitle, ids = ids)
        val epRef = EpisodeRef(number = episode.number, kind = EpisodeKind.REGULAR)

        // Child probe coroutines are structured inside coroutineScope so cancelling the picker
        // immediately cancels in-flight size probes and stops all state updates.
        withTimeoutOrNull(RESOLVE_TIMEOUT_MS) {
            coroutineScope {
                addonRepository.resolvePlaybackProgressive(
                    anime = anime,
                    episode = epRef,
                    category = StreamQueryCategory.ALL,
                    preferredLanguages = listOf(prefs.preferredSubtitleLang),
                ).collect { event ->
                    when (event) {
                        is ProgressiveEvent.Source -> {
                            val src = event.source
                            mutex.withLock { rawSources += src }
                            publish(isResolving = true)
                            val key = StreamSelector.streamIdentityKey(src)
                            if (!sizeLabels.containsKey(key) && downloadStore != null) {
                                launch(Dispatchers.IO) {
                                    val probed = suspendRunCatching {
                                        downloadStore.probeStreamSizeBytes(src, episode.durationSeconds)
                                    }.getOrNull()
                                    if (probed != null && probed > 0L) {
                                        sizeLabels[key] = (if (isHlsSource(src)) "~" else "") + Formatters.formatBytes(probed)
                                        publish(isResolving = true)
                                    }
                                }
                            }
                        }
                        is ProgressiveEvent.Subtitle -> {
                            mutex.withLock { rawSubtitles += event.subtitle }
                            publish(isResolving = true)
                        }
                        else -> Unit
                    }
                }
            }
        }

        val finalError = if (mutex.withLock { rawSources.isEmpty() }) {
            "No downloadable streams available from installed add-ons."
        } else {
            null
        }
        publish(isResolving = false, errorMessage = finalError)
    }
}
