package com.anima.app.core.engine

import co.touchlab.kermit.Logger
import com.anima.app.core.model.AddonResource
import com.anima.app.core.model.AnimeMeta
import com.anima.app.core.model.CanonicalIds
import com.anima.app.core.model.CatalogDescriptor
import com.anima.app.core.model.CatalogFilter
import com.anima.app.core.model.CatalogPage
import com.anima.app.core.model.DiagnosticCode
import com.anima.app.core.model.DiagnosticEvent
import com.anima.app.core.model.DiagnosticSeverity
import com.anima.app.core.model.DiagnosticStage
import com.anima.app.core.model.EpisodeGuide
import com.anima.app.core.model.ManifestAddon
import com.anima.app.core.model.ResourceEnvelope
import com.anima.app.core.model.SchedulePage
import com.anima.app.core.model.SettingField
import com.anima.app.core.model.SkipMarker
import com.anima.app.core.common.suspendRunCatching
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/**
 * Executes non-stream addon queries (catalog, schedule, mappings, meta, episodes, skip markers)
 * with capability routing, health tracking, and OTA execution telemetry.
 */
internal class AddonResourceExecutor(
    private val otaUpdateManager: OtaUpdateManager,
    private val addonRuntime: AddonRuntime,
    private val preferencesProvider: EnginePreferencesProvider,
    private val healthTracker: AddonHealthTracker,
    private val getEnabledAddons: suspend (AddonResource?) -> List<ManifestAddon>,
    private val getAddonsFor: suspend (AddonResource, String?) -> List<ManifestAddon>,
) {
    private val log = Logger.withTag("AddonResourceExec")

    suspend fun getSettingsSchema(addonId: String): List<SettingField> {
        val bundle = otaUpdateManager.readActiveBundle(addonId) ?: return emptyList()
        return addonRuntime.getSettingsSchema(addonId, bundle)
    }

    suspend fun getCatalogs(addonId: String? = null): List<CatalogDescriptor> {
        val addons = if (addonId != null) {
            listOfNotNull(getEnabledAddons(AddonResource.CATALOG).firstOrNull { it.id == addonId })
        } else {
            getEnabledAddons(AddonResource.CATALOG)
        }
        val first = addons.firstOrNull() ?: return emptyList()
        if (first.catalogs.isNotEmpty()) return first.catalogs
        val bundle = otaUpdateManager.readActiveBundle(first.id) ?: return emptyList()
        return suspendRunCatching { addonRuntime.getCatalogs(first.id, bundle) }.getOrDefault(emptyList())
    }

    suspend fun getCatalog(
        catalogId: String,
        page: Int,
        limit: Int,
        filter: CatalogFilter,
        addonId: String?,
    ): ResourceEnvelope<CatalogPage> {
        val prefs = preferencesProvider.currentRuntimePreferences()
        val addon = pickAddon(AddonResource.CATALOG, addonId = addonId)
            ?: return emptyEnvelope(CatalogPage(catalogId = catalogId, page = page), DiagnosticCode.NO_MATCH, DiagnosticStage.CATALOG, message = "No catalog source is currently enabled")
        val bundle = otaUpdateManager.readActiveBundle(addon.id)
            ?: return emptyEnvelope(CatalogPage(catalogId = catalogId, page = page), DiagnosticCode.NO_MATCH, DiagnosticStage.CATALOG, addon.id, "${addon.name} is temporarily unavailable")
        val effectiveFilter = applyContentPreferences(filter, prefs)
        val settingsJson = prefs.addonSettingsJson[addon.id] ?: "{}"
        return executeTracked(addon, DiagnosticStage.CATALOG, "catalog") {
            addonRuntime.getCatalog(addon.id, bundle, catalogId, page, limit, effectiveFilter, settingsJson, addon.defaultTimeoutBudgetMs)
        } ?: emptyEnvelope(CatalogPage(catalogId = catalogId, page = page), DiagnosticCode.INTERNAL_ERROR, DiagnosticStage.CATALOG, addon.id, "Unable to load catalog right now")
    }

    suspend fun getCatalogBatch(
        catalogIds: List<String>,
        limit: Int,
        filter: CatalogFilter,
        addonId: String?,
    ): ResourceEnvelope<Map<String, CatalogPage>> {
        val prefs = preferencesProvider.currentRuntimePreferences()
        val addon = pickAddon(AddonResource.CATALOG, addonId = addonId)
            ?: return emptyEnvelope(emptyMap(), DiagnosticCode.NO_MATCH, DiagnosticStage.CATALOG, message = "No catalog source is currently enabled")
        val effectiveFilter = applyContentPreferences(filter, prefs)
        val bundle = otaUpdateManager.readActiveBundle(addon.id)
            ?: return emptyEnvelope(emptyMap(), DiagnosticCode.NO_MATCH, DiagnosticStage.CATALOG, addon.id, "${addon.name} is temporarily unavailable")
        val settingsJson = prefs.addonSettingsJson[addon.id] ?: "{}"
        val supportsBatch = addon.supportsBatchCatalog ||
            suspendRunCatching { addonRuntime.supportsMethod(addon.id, bundle, "getCatalogBatch") }.getOrDefault(false)

        if (supportsBatch) {
            executeTracked(addon, DiagnosticStage.CATALOG, "catalog") {
                addonRuntime.getCatalogBatch(addon.id, bundle, catalogIds, limit, effectiveFilter, settingsJson, addon.defaultTimeoutBudgetMs)
            }?.let { return it }
        }

        val startedMs = System.currentTimeMillis()
        val pages = coroutineScope {
            catalogIds.map { id ->
                async { id to getCatalog(id, page = 1, limit = limit, filter = effectiveFilter, addonId = addon.id) }
            }.awaitAll()
        }
        return ResourceEnvelope(
            data = pages.associate { (id, env) -> id to env.data },
            diagnostics = pages.flatMap { it.second.diagnostics },
            partial = pages.any { it.second.partial || it.second.data.items.isEmpty() },
            elapsedMs = System.currentTimeMillis() - startedMs,
        )
    }

    suspend fun getSchedule(
        startUnix: Long?,
        endUnix: Long?,
        page: Int,
        limit: Int,
        sfw: Boolean?,
        addonId: String?,
    ): ResourceEnvelope<SchedulePage> {
        val prefs = preferencesProvider.currentRuntimePreferences()
        val addon = pickAddon(AddonResource.SCHEDULE, addonId = addonId)
            ?: return emptyEnvelope(SchedulePage(page = page), DiagnosticCode.NO_MATCH, DiagnosticStage.SCHEDULE, message = "No schedule source is currently enabled")
        val bundle = otaUpdateManager.readActiveBundle(addon.id)
            ?: return emptyEnvelope(SchedulePage(page = page), DiagnosticCode.NO_MATCH, DiagnosticStage.SCHEDULE, addon.id, "${addon.name} is temporarily unavailable")
        val settingsJson = prefs.addonSettingsJson[addon.id] ?: "{}"
        val effectiveSfw = sfw ?: !prefs.showAdultContent
        return executeTracked(addon, DiagnosticStage.SCHEDULE, "schedule") {
            addonRuntime.getSchedule(addon.id, bundle, startUnix, endUnix, page, limit, effectiveSfw, settingsJson, addon.defaultTimeoutBudgetMs)
        } ?: emptyEnvelope(SchedulePage(page = page), DiagnosticCode.INTERNAL_ERROR, DiagnosticStage.SCHEDULE, addon.id, "Unable to load airing schedule right now")
    }

    suspend fun resolveMappings(id: String, ids: CanonicalIds?, addonId: String?): ResourceEnvelope<CanonicalIds?> {
        val prefs = preferencesProvider.currentRuntimePreferences()
        val candidates = candidatesFor(AddonResource.MAPPINGS, id, addonId)
        val diagnostics = mutableListOf<DiagnosticEvent>()
        val startedMs = System.currentTimeMillis()
        for (addon in candidates) {
            val bundle = otaUpdateManager.readActiveBundle(addon.id) ?: continue
            val settingsJson = prefs.addonSettingsJson[addon.id] ?: "{}"
            val env = executeTracked(addon, DiagnosticStage.MAPPINGS, "mappings") {
                addonRuntime.resolveMappings(addon.id, bundle, id, ids, settingsJson, addon.defaultTimeoutBudgetMs)
            }
            if (env != null) {
                diagnostics += env.diagnostics
                if (env.data != null) return env.copy(diagnostics = diagnostics)
            }
        }
        return ResourceEnvelope(data = ids, diagnostics = diagnostics, elapsedMs = System.currentTimeMillis() - startedMs)
    }

    suspend fun getMeta(id: String, ids: CanonicalIds?, addonId: String?): ResourceEnvelope<AnimeMeta?> {
        val prefs = preferencesProvider.currentRuntimePreferences()
        val candidates = candidatesFor(AddonResource.META, id, addonId)
        val diagnostics = mutableListOf<DiagnosticEvent>()
        val startedMs = System.currentTimeMillis()
        for (addon in candidates) {
            val bundle = otaUpdateManager.readActiveBundle(addon.id) ?: continue
            val settingsJson = prefs.addonSettingsJson[addon.id] ?: "{}"
            val env = executeTracked(addon, DiagnosticStage.META, "meta") {
                addonRuntime.getMeta(addon.id, bundle, id, ids, settingsJson, addon.defaultTimeoutBudgetMs)
            }
            if (env != null) {
                diagnostics += env.diagnostics
                if (env.data != null) return env.copy(diagnostics = diagnostics)
            }
        }
        return ResourceEnvelope(data = null, diagnostics = diagnostics, elapsedMs = System.currentTimeMillis() - startedMs)
    }

    suspend fun getEpisodes(
        id: String,
        ids: CanonicalIds?,
        includeSpecials: Boolean,
        includeFillerTags: Boolean,
        animeTitle: String?,
        addonId: String?,
    ): ResourceEnvelope<EpisodeGuide> {
        val prefs = preferencesProvider.currentRuntimePreferences()
        val candidates = candidatesFor(AddonResource.EPISODES, id, addonId)
        val diagnostics = mutableListOf<DiagnosticEvent>()
        val startedMs = System.currentTimeMillis()
        for (addon in candidates) {
            val bundle = otaUpdateManager.readActiveBundle(addon.id) ?: continue
            val settingsJson = prefs.addonSettingsJson[addon.id] ?: "{}"
            val env = executeTracked(addon, DiagnosticStage.EPISODES, "episodes") {
                addonRuntime.getEpisodes(addon.id, bundle, id, ids, includeSpecials, includeFillerTags, animeTitle, settingsJson, addon.defaultTimeoutBudgetMs)
            }
            if (env != null) {
                diagnostics += env.diagnostics
                if (env.data.episodes.isNotEmpty() || env.data.specials.isNotEmpty()) return env.copy(diagnostics = diagnostics)
            }
        }
        return ResourceEnvelope(
            data = EpisodeGuide(animeId = id, ids = ids ?: CanonicalIds(primary = id)),
            diagnostics = diagnostics,
            elapsedMs = System.currentTimeMillis() - startedMs,
        )
    }

    suspend fun getSkipMarkers(
        id: String,
        ids: CanonicalIds?,
        episodeNumber: Int,
        episodeLengthSeconds: Int?,
        addonId: String?,
    ): ResourceEnvelope<List<SkipMarker>> {
        val prefs = preferencesProvider.currentRuntimePreferences()
        val addon = pickAddon(AddonResource.SKIP, canonicalId = id, addonId = addonId)
            ?: return emptyEnvelope(emptyList(), DiagnosticCode.NO_MATCH, DiagnosticStage.SKIP, message = "No skip-marker source enabled")
        val bundle = otaUpdateManager.readActiveBundle(addon.id)
            ?: return emptyEnvelope(emptyList(), DiagnosticCode.NO_MATCH, DiagnosticStage.SKIP, addon.id, "${addon.name} is temporarily unavailable")
        val settingsJson = prefs.addonSettingsJson[addon.id] ?: "{}"
        return executeTracked(addon, DiagnosticStage.SKIP, "skip") {
            addonRuntime.getSkipMarkers(addon.id, bundle, id, ids, episodeNumber, episodeLengthSeconds, settingsJson, addon.defaultTimeoutBudgetMs)
        } ?: emptyEnvelope(emptyList(), DiagnosticCode.INTERNAL_ERROR, DiagnosticStage.SKIP, addon.id, "Unable to load skip markers")
    }

    private suspend fun candidatesFor(resource: AddonResource, id: String, addonId: String?): List<ManifestAddon> =
        if (addonId != null) listOfNotNull(getEnabledAddons(resource).firstOrNull { it.id == addonId })
        else getAddonsFor(resource, id)

    private suspend fun pickAddon(resource: AddonResource, canonicalId: String? = null, addonId: String? = null): ManifestAddon? {
        val list = getAddonsFor(resource, canonicalId)
        return if (addonId != null) list.firstOrNull { it.id == addonId } else list.firstOrNull()
    }

    private suspend fun <T> executeTracked(
        addon: ManifestAddon,
        stage: DiagnosticStage,
        resource: String,
        block: suspend () -> ResourceEnvelope<T>,
    ): ResourceEnvelope<T>? {
        val startMs = System.currentTimeMillis()
        return suspendRunCatching { block() }
            .onSuccess { env ->
                val latency = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                val firstErr = env.diagnostics.firstOrNull { it.severity == DiagnosticSeverity.ERROR }
                healthTracker.recordSuccess(addon.id, latency, env.diagnostics, firstErr?.code ?: DiagnosticCode.OK, emptyResult = false)
                otaUpdateManager.recordExecutionSuccess(addon.id)
            }
            .onFailure { err ->
                val latency = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                log.w(err) { "Source ${addon.id} failed during $stage/$resource" }
                healthTracker.recordFailure(addon.id, latency, err.message, healthTracker.classifyErrorCode(err))
                otaUpdateManager.recordExecutionFailure(addon.id)
            }
            .getOrNull()
    }

    private fun applyContentPreferences(filter: CatalogFilter, prefs: EngineRuntimePreferences): CatalogFilter =
        if (filter.sfw != null) filter else filter.copy(sfw = !prefs.showAdultContent)

    private fun <T> emptyEnvelope(
        data: T,
        code: DiagnosticCode,
        stage: DiagnosticStage,
        addonId: String? = null,
        message: String,
    ): ResourceEnvelope<T> = ResourceEnvelope(
        data = data,
        diagnostics = listOf(DiagnosticEvent(code = code, severity = DiagnosticSeverity.WARN, stage = stage, message = message, addonId = addonId, retryable = false)),
        elapsedMs = 0L,
    )
}
