package com.anima.app.core.engine

import co.touchlab.kermit.Logger
import com.anima.app.core.model.AddonResource
import com.anima.app.core.model.AnimeIdentity
import com.anima.app.core.model.DiagnosticCode
import com.anima.app.core.model.DiagnosticEvent
import com.anima.app.core.model.EpisodeRef
import com.anima.app.core.model.ManifestAddon
import com.anima.app.core.model.ProgressiveEvent
import com.anima.app.core.model.StreamQueryCategory
import com.anima.app.core.common.suspendRunCatching
import com.anima.app.core.network.StreamHeaderRegistry
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.channels.ProducerScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

internal class AddonPlaybackOrchestrator(
    private val otaUpdateManager: OtaUpdateManager,
    private val addonRuntime: AddonRuntime,
    private val preferencesProvider: EnginePreferencesProvider,
    private val headerRegistry: StreamHeaderRegistry,
    private val healthTracker: AddonHealthTracker,
    private val ioDispatcher: CoroutineDispatcher,
    private val getAddonsFor: suspend (AddonResource, String?) -> List<ManifestAddon>,
) {
    private val log = Logger.withTag("AddonPlaybackOrchestrator")

    fun resolvePlaybackProgressive(
        anime: AnimeIdentity,
        episode: EpisodeRef,
        category: StreamQueryCategory = StreamQueryCategory.ALL,
        preferredLanguages: List<String> = listOf("en"),
        addonIds: List<String>? = null,
    ): Flow<ProgressiveEvent> = channelFlow {
        val prefs = preferencesProvider.currentRuntimePreferences()
        val streamAddons = filterTargets(getAddonsFor(AddonResource.STREAMS, anime.id), addonIds)
        val streamAddonIds = streamAddons.mapTo(HashSet()) { it.id }

        val standaloneSkipAddons = if (addonIds.isNullOrEmpty()) {
            getAddonsFor(AddonResource.SKIP, anime.id).filter { it.id !in streamAddonIds }
        } else {
            emptyList()
        }

        val standaloneSubtitleAddons = if (addonIds.isNullOrEmpty()) {
            getAddonsFor(AddonResource.SUBTITLES, anime.id).filter { it.id !in streamAddonIds }
        } else {
            emptyList()
        }

        for (addon in streamAddons) {
            launch { collectStreamAddon(addon, anime, episode, category, prefs) }
        }

        for (skipAddon in standaloneSkipAddons) {
            launch { collectStandaloneSkipAddon(skipAddon, anime, episode, prefs) }
        }

        for (subAddon in standaloneSubtitleAddons) {
            launch { collectSubtitleAddon(subAddon, anime, episode, preferredLanguages, prefs) }
        }
    }.flowOn(ioDispatcher)

    fun resolveStreams(
        anime: AnimeIdentity,
        episode: EpisodeRef,
        category: StreamQueryCategory = StreamQueryCategory.SUB,
        addonIds: List<String>? = null,
    ): Flow<ProgressiveEvent> = channelFlow {
        val prefs = preferencesProvider.currentRuntimePreferences()
        val targets = filterTargets(getAddonsFor(AddonResource.STREAMS, anime.id), addonIds)
        if (targets.isEmpty()) return@channelFlow
        for (addon in targets) {
            launch { collectStreamAddon(addon, anime, episode, category, prefs) }
        }
    }.flowOn(ioDispatcher)

    fun resolveSubtitles(
        anime: AnimeIdentity,
        episode: EpisodeRef,
        preferredLanguages: List<String> = listOf("en"),
        addonIds: List<String>? = null,
    ): Flow<ProgressiveEvent> = channelFlow {
        val prefs = preferencesProvider.currentRuntimePreferences()
        val targets = filterTargets(getAddonsFor(AddonResource.SUBTITLES, anime.id), addonIds)
        if (targets.isEmpty()) return@channelFlow
        for (addon in targets) {
            launch { collectSubtitleAddon(addon, anime, episode, preferredLanguages, prefs) }
        }
    }.flowOn(ioDispatcher)

    private suspend fun ProducerScope<ProgressiveEvent>.collectStreamAddon(
        addon: ManifestAddon,
        anime: AnimeIdentity,
        episode: EpisodeRef,
        category: StreamQueryCategory,
        prefs: EngineRuntimePreferences,
    ) {
        val bundle = otaUpdateManager.readActiveBundle(addon.id)
        if (bundle == null) {
            send(ProgressiveEvent.AddonCompleted(addon.id, elapsedMs = 0L, error = "${addon.name} unavailable"))
            return
        }
        val settingsJson = prefs.addonSettingsJson[addon.id] ?: "{}"
        var sourceCount = 0
        val diagnostics = mutableListOf<DiagnosticEvent>()
        var completedError: String? = null
        var elapsedMs = 0L

        addonRuntime.streamStreams(
            addonId = addon.id,
            bundleSource = bundle,
            anime = anime,
            episode = episode,
            category = category,
            settingsJson = settingsJson,
            budgetMs = addon.defaultTimeoutBudgetMs,
        ).collect { event ->
            when (event) {
                is ProgressiveEvent.Source -> {
                    sourceCount++
                    if (event.source.headers.isNotEmpty()) {
                        headerRegistry.register(event.source.url, event.source.headers)
                    }
                }
                is ProgressiveEvent.Subtitle -> {
                    if (event.subtitle.headers.isNotEmpty()) {
                        headerRegistry.register(event.subtitle.url, event.subtitle.headers)
                    }
                }
                is ProgressiveEvent.Diagnostic -> diagnostics += event.diagnostic
                is ProgressiveEvent.AddonCompleted -> {
                    elapsedMs = event.elapsedMs
                    completedError = event.error
                }
                is ProgressiveEvent.Skip, is ProgressiveEvent.Progress -> Unit
            }
            send(event)
        }

        recordStreamOutcome(addon.id, elapsedMs, sourceCount, completedError, diagnostics)
    }

    private suspend fun ProducerScope<ProgressiveEvent>.collectStandaloneSkipAddon(
        skipAddon: ManifestAddon,
        anime: AnimeIdentity,
        episode: EpisodeRef,
        prefs: EngineRuntimePreferences,
    ) {
        val bundle = otaUpdateManager.readActiveBundle(skipAddon.id) ?: return
        val settingsJson = prefs.addonSettingsJson[skipAddon.id] ?: "{}"
        val startedMs = System.currentTimeMillis()
        val res = withTimeoutOrNull(skipAddon.defaultTimeoutBudgetMs + 500L) {
            suspendRunCatching {
                addonRuntime.getSkipMarkers(
                    addonId = skipAddon.id,
                    bundleSource = bundle,
                    id = anime.id,
                    ids = anime.ids,
                    episodeNumber = episode.number,
                    episodeLengthSeconds = episode.durationSeconds,
                    settingsJson = settingsJson,
                    budgetMs = skipAddon.defaultTimeoutBudgetMs,
                )
            }
        }
        val env = res?.getOrNull()
        val err = res?.exceptionOrNull()
        if (env != null) {
            env.data.forEach { marker -> send(ProgressiveEvent.Skip(marker = marker, addonId = skipAddon.id)) }
            env.diagnostics.forEach { diag -> send(ProgressiveEvent.Diagnostic(diag)) }
            send(ProgressiveEvent.AddonCompleted(skipAddon.id, env.elapsedMs))
        } else {
            if (err != null) log.w(err) { "Standalone skip addon ${skipAddon.id} failed" }
            send(
                ProgressiveEvent.AddonCompleted(
                    addonId = skipAddon.id,
                    elapsedMs = System.currentTimeMillis() - startedMs,
                    error = err?.message,
                ),
            )
        }
    }

    private suspend fun ProducerScope<ProgressiveEvent>.collectSubtitleAddon(
        subAddon: ManifestAddon,
        anime: AnimeIdentity,
        episode: EpisodeRef,
        preferredLanguages: List<String>,
        prefs: EngineRuntimePreferences,
    ) {
        val bundle = otaUpdateManager.readActiveBundle(subAddon.id) ?: return
        val settingsJson = prefs.addonSettingsJson[subAddon.id] ?: "{}"
        addonRuntime.streamSubtitles(
            addonId = subAddon.id,
            bundleSource = bundle,
            anime = anime,
            episode = episode,
            preferredLanguages = preferredLanguages,
            settingsJson = settingsJson,
            budgetMs = subAddon.defaultTimeoutBudgetMs,
        ).collect { event ->
            if (event is ProgressiveEvent.Subtitle && event.subtitle.headers.isNotEmpty()) {
                headerRegistry.register(event.subtitle.url, event.subtitle.headers)
            }
            send(event)
        }
    }

    private suspend fun recordStreamOutcome(
        addonId: String,
        elapsedMs: Long,
        sourceCount: Int,
        completedError: String?,
        diagnostics: List<DiagnosticEvent>,
    ) {
        if (completedError != null) {
            healthTracker.recordFailure(
                addonId = addonId,
                latencyMs = elapsedMs,
                errorMessage = completedError,
                code = diagnostics.firstOrNull { it.code != DiagnosticCode.OK }?.code ?: DiagnosticCode.INTERNAL_ERROR,
                diagnostics = diagnostics,
            )
            otaUpdateManager.recordExecutionFailure(addonId)
        } else {
            val bestDiag = diagnostics.firstOrNull { it.code != DiagnosticCode.OK }?.code ?: DiagnosticCode.OK
            healthTracker.recordSuccess(addonId, elapsedMs, diagnostics, bestDiag, emptyResult = sourceCount == 0)
            otaUpdateManager.recordExecutionSuccess(addonId)
        }
    }

    private fun filterTargets(enabled: List<ManifestAddon>, addonIds: List<String>?): List<ManifestAddon> {
        if (addonIds.isNullOrEmpty()) return enabled
        val wanted = addonIds.toSet()
        return enabled.filter { it.id in wanted }
    }
}
