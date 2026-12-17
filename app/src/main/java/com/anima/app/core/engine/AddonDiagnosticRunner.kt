package com.anima.app.core.engine

import com.anima.app.core.model.AddonManifest
import com.anima.app.core.model.AddonResource
import com.anima.app.core.model.AnimeIdentity
import com.anima.app.core.model.CanonicalIds
import com.anima.app.core.model.DiagnosticCode
import com.anima.app.core.model.EpisodeRef
import com.anima.app.core.model.StreamQueryCategory
import com.anima.app.core.common.suspendRunCatching

internal class AddonDiagnosticRunner(
    private val otaUpdateManager: OtaUpdateManager,
    private val addonRuntime: AddonRuntime,
    private val preferencesProvider: EnginePreferencesProvider,
    private val healthTracker: AddonHealthTracker,
    private val getManifest: suspend () -> AddonManifest?,
) {
    suspend fun testAddon(addonId: String): AddonTestResult {
        val manifest = getManifest()
        val meta = manifest?.addons?.firstOrNull { it.id == addonId }
        val bundle = otaUpdateManager.readActiveBundle(addonId)
            ?: return AddonTestResult(
                addonId = addonId,
                success = false,
                latencyMs = 0L,
                diagnosticCode = DiagnosticCode.NO_MATCH,
                errorMessage = "Source not installed",
            )
        val prefs = preferencesProvider.currentRuntimePreferences()
        val settingsJson = prefs.addonSettingsJson[addonId] ?: "{}"
        val startedMs = System.currentTimeMillis()
        val sampleId = when {
            meta?.idPrefixes?.any { it.equals("kitsu:", ignoreCase = true) } == true &&
                meta.idPrefixes.none { it.equals("anilist:", ignoreCase = true) } -> "kitsu:12"
            else -> "anilist:21"
        }
        val primaryResource = meta?.resources?.firstOrNull() ?: AddonResource.STREAMS

        return suspendRunCatching {
            when (primaryResource) {
                AddonResource.CATALOG -> {
                    val catalogId = meta?.catalogs?.firstOrNull()?.id ?: "trending"
                    val env = addonRuntime.getCatalog(
                        addonId = addonId,
                        bundleSource = bundle,
                        catalogId = catalogId,
                        page = 1,
                        limit = 3,
                        settingsJson = settingsJson,
                    )
                    val latency = (System.currentTimeMillis() - startedMs).coerceAtLeast(1L)
                    val ok = env.data.items.isNotEmpty()
                    val code = if (ok) DiagnosticCode.OK else env.diagnostics.firstOrNull()?.code ?: DiagnosticCode.NOT_FOUND
                    healthTracker.recordTestHealth(addonId, ok, latency, code, env.diagnostics)
                    AddonTestResult(addonId, ok, latency, env.data.items.size, code, env.diagnostics)
                }
                AddonResource.MAPPINGS -> {
                    val env = addonRuntime.resolveMappings(addonId, bundle, sampleId, settingsJson = settingsJson)
                    val latency = (System.currentTimeMillis() - startedMs).coerceAtLeast(1L)
                    val ok = env.data != null
                    val code = if (ok) DiagnosticCode.OK else DiagnosticCode.ID_UNMAPPED
                    healthTracker.recordTestHealth(addonId, ok, latency, code, env.diagnostics)
                    AddonTestResult(addonId, ok, latency, if (ok) 1 else 0, code, env.diagnostics)
                }
                AddonResource.EPISODES -> {
                    val env = addonRuntime.getEpisodes(addonId, bundle, sampleId, settingsJson = settingsJson)
                    val latency = (System.currentTimeMillis() - startedMs).coerceAtLeast(1L)
                    val count = env.data.episodes.size
                    val ok = count > 0
                    val code = if (ok) DiagnosticCode.OK else DiagnosticCode.NO_EPISODES
                    healthTracker.recordTestHealth(addonId, ok, latency, code, env.diagnostics)
                    AddonTestResult(addonId, ok, latency, count, code, env.diagnostics)
                }
                AddonResource.SKIP -> {
                    val env = addonRuntime.getSkipMarkers(addonId, bundle, "mal:21", episodeNumber = 1, settingsJson = settingsJson)
                    val latency = (System.currentTimeMillis() - startedMs).coerceAtLeast(1L)
                    val ok = env.data.isNotEmpty()
                    val code = if (ok) DiagnosticCode.OK else DiagnosticCode.NOT_FOUND
                    healthTracker.recordTestHealth(addonId, ok, latency, code, env.diagnostics)
                    AddonTestResult(addonId, ok, latency, env.data.size, code, env.diagnostics)
                }
                AddonResource.META -> {
                    val env = addonRuntime.getMeta(addonId, bundle, sampleId, settingsJson = settingsJson)
                    val latency = (System.currentTimeMillis() - startedMs).coerceAtLeast(1L)
                    val ok = env.data != null
                    val code = if (ok) DiagnosticCode.OK else DiagnosticCode.NOT_FOUND
                    healthTracker.recordTestHealth(addonId, ok, latency, code, env.diagnostics)
                    AddonTestResult(addonId, ok, latency, if (ok) 1 else 0, code, env.diagnostics)
                }
                AddonResource.SCHEDULE -> {
                    val env = addonRuntime.getSchedule(addonId, bundle, limit = 5, settingsJson = settingsJson)
                    val latency = (System.currentTimeMillis() - startedMs).coerceAtLeast(1L)
                    val ok = env.data.entries.isNotEmpty()
                    val code = if (ok) DiagnosticCode.OK else DiagnosticCode.NOT_FOUND
                    healthTracker.recordTestHealth(addonId, ok, latency, code, env.diagnostics)
                    AddonTestResult(addonId, ok, latency, env.data.entries.size, code, env.diagnostics)
                }
                AddonResource.SUBTITLES -> {
                    val identity = AnimeIdentity(
                        id = "anilist:21",
                        ids = CanonicalIds(primary = "anilist:21", anilist = 21, mal = 21, kitsu = 12, imdb = "tt0388629"),
                        title = "One Piece",
                    )
                    val env = addonRuntime.resolveSubtitles(
                        addonId = addonId,
                        bundleSource = bundle,
                        anime = identity,
                        episode = EpisodeRef(number = 1, absoluteNumber = 1, seasonNumber = 1, seasonEpisodeNumber = 1),
                        preferredLanguages = listOf("en"),
                        settingsJson = settingsJson,
                    )
                    val latency = (System.currentTimeMillis() - startedMs).coerceAtLeast(1L)
                    val count = env.data.size
                    val ok = count > 0
                    val code = if (ok) DiagnosticCode.OK else env.diagnostics.firstOrNull { it.code != DiagnosticCode.OK }?.code ?: DiagnosticCode.NOT_FOUND
                    healthTracker.recordTestHealth(addonId, ok, latency, code, env.diagnostics)
                    AddonTestResult(addonId, ok, latency, count, code, env.diagnostics)
                }
                AddonResource.STREAMS -> {
                    val identity = AnimeIdentity(
                        id = "anilist:21",
                        ids = CanonicalIds(primary = "anilist:21", anilist = 21, mal = 21, kitsu = 12),
                        title = "One Piece",
                    )
                    val env = addonRuntime.resolveStreams(
                        addonId = addonId,
                        bundleSource = bundle,
                        anime = identity,
                        episode = EpisodeRef(number = 1085, absoluteNumber = 1085),
                        category = StreamQueryCategory.SUB,
                        settingsJson = settingsJson,
                    )
                    val latency = (System.currentTimeMillis() - startedMs).coerceAtLeast(1L)
                    val count = env.data.sources.size
                    val ok = count > 0
                    val code = if (ok) DiagnosticCode.OK else env.diagnostics.firstOrNull { it.code != DiagnosticCode.OK }?.code ?: DiagnosticCode.NO_SERVERS
                    healthTracker.recordTestHealth(addonId, ok, latency, code, env.diagnostics)
                    AddonTestResult(addonId, ok, latency, count, code, env.diagnostics)
                }
            }
        }.getOrElse { err ->
            val latency = (System.currentTimeMillis() - startedMs).coerceAtLeast(1L)
            healthTracker.recordFailure(addonId, latency, err.message, DiagnosticCode.INTERNAL_ERROR)
            AddonTestResult(addonId, false, latency, 0, DiagnosticCode.INTERNAL_ERROR, emptyList(), err.message)
        }
    }
}
