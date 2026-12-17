package com.anima.app.core.engine

import com.anima.app.core.model.AddonInstallState
import com.anima.app.core.model.AddonManifest
import com.anima.app.core.model.AddonResource
import com.anima.app.core.model.AnimeIdentity
import com.anima.app.core.model.AnimeMeta
import com.anima.app.core.model.CanonicalIds
import com.anima.app.core.model.CatalogDescriptor
import com.anima.app.core.model.CatalogFilter
import com.anima.app.core.model.CatalogPage
import com.anima.app.core.model.EpisodeGuide
import com.anima.app.core.model.EpisodeRef
import com.anima.app.core.model.ManifestAddon
import com.anima.app.core.model.ProgressiveEvent
import com.anima.app.core.model.ResourceEnvelope
import com.anima.app.core.model.SchedulePage
import com.anima.app.core.model.SettingField
import com.anima.app.core.model.SkipMarker
import com.anima.app.core.model.StreamQueryCategory
import com.anima.app.core.model.UninstallAddonResult
import com.anima.app.core.network.StreamHeaderRegistry
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/**
 * Central Anima v1.1.0 orchestrator:
 * - O(1) capability routing over `manifest.resourceIndex` & `idPrefixes`
 * - Manifest + `mirrors.json` OTA sync & asset fallback
 * - Delegates resource queries to [AddonResourceExecutor], playback fan-out to
 *   [AddonPlaybackOrchestrator], and self-tests to [AddonDiagnosticRunner]
 */
class AddonRepository(
    private val otaUpdateManager: OtaUpdateManager,
    private val mirrorRegistryManager: MirrorRegistryManager,
    private val addonRuntime: AddonRuntime,
    private val preferencesProvider: EnginePreferencesProvider,
    headerRegistry: StreamHeaderRegistry,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val healthTracker = AddonHealthTracker()
    private val resourceExecutor = AddonResourceExecutor(
        otaUpdateManager = otaUpdateManager,
        addonRuntime = addonRuntime,
        preferencesProvider = preferencesProvider,
        healthTracker = healthTracker,
        getEnabledAddons = ::getEnabledAddons,
        getAddonsFor = ::getAddonsFor,
    )
    private val playbackOrchestrator = AddonPlaybackOrchestrator(
        otaUpdateManager = otaUpdateManager,
        addonRuntime = addonRuntime,
        preferencesProvider = preferencesProvider,
        headerRegistry = headerRegistry,
        healthTracker = healthTracker,
        ioDispatcher = ioDispatcher,
        getAddonsFor = ::getAddonsFor,
    )
    private val diagnosticRunner = AddonDiagnosticRunner(
        otaUpdateManager = otaUpdateManager,
        addonRuntime = addonRuntime,
        preferencesProvider = preferencesProvider,
        healthTracker = healthTracker,
        getManifest = ::getManifest,
    )

    val healthFlow: StateFlow<Map<String, AddonRuntimeHealth>> = healthTracker.healthFlow

    fun getHealth(addonId: String): AddonRuntimeHealth = healthTracker.getHealth(addonId)

    fun resolveAddonLogoModel(addonId: String, manifestAddon: ManifestAddon? = null): String? =
        otaUpdateManager.resolveAddonLogoModel(addonId, manifestAddon)

    suspend fun ensureReady() {
        otaUpdateManager.ensureSeededFromAssets()
        mirrorRegistryManager.preload()
    }

    suspend fun syncAddons(): OtaSyncReport {
        val prefs = preferencesProvider.currentRuntimePreferences()
        val report = otaUpdateManager.syncRepos(
            primaryManifestUrl = prefs.otaManifestUrl,
            primaryMirrorUrl = prefs.otaMirrorManifestUrl,
            customRepoUrls = prefs.customRepoUrls,
        )
        for ((addonId, status) in report.addonStatuses) {
            if (status is AddonUpdateStatus.Updated) addonRuntime.invalidateAddon(addonId)
        }
        val defaultDisabled = report.manifest?.addons.orEmpty()
            .filter { !it.defaultEnabled }
            .mapTo(mutableSetOf()) { it.id }
        if (defaultDisabled.isNotEmpty()) {
            preferencesProvider.seedDefaultDisabledAddons(defaultDisabled)
        }
        val mirrorsUrl = report.manifest?.mirrorsUrl?.takeIf { it.isNotBlank() } ?: prefs.mirrorsUrl
        mirrorRegistryManager.syncIfExpired(mirrorsUrl = mirrorsUrl, fallbackMirrorUrl = prefs.mirrorsCdnUrl)
        val customMirrorsUrls = prefs.customRepoUrls.mapNotNull { repoUrl ->
            otaUpdateManager.getCachedRepositoryManifest(repoUrl)?.mirrorsUrl?.takeIf { it.isNotBlank() }
        }
        if (customMirrorsUrls.isNotEmpty()) mirrorRegistryManager.syncAdditionalMirrors(customMirrorsUrls)
        return report
    }

    suspend fun fetchRepository(repoUrl: String): RepoFetchOutcome {
        val outcome = otaUpdateManager.fetchAndCacheRepository(repoUrl)
        if (outcome is RepoFetchOutcome.Success) {
            val defaultDisabled = outcome.manifest.addons
                .filter { !it.defaultEnabled }
                .mapTo(mutableSetOf()) { it.id }
            if (defaultDisabled.isNotEmpty()) {
                preferencesProvider.seedDefaultDisabledAddons(defaultDisabled)
            }
            outcome.manifest.mirrorsUrl?.takeIf { it.isNotBlank() }?.let {
                mirrorRegistryManager.syncAdditionalMirrors(listOf(it))
            }
        }
        return outcome
    }

    suspend fun getCachedRepositoryManifest(repoUrl: String): AddonManifest? =
        otaUpdateManager.getCachedRepositoryManifest(repoUrl)

    suspend fun removeRepositoryCache(repoUrl: String) = otaUpdateManager.removeRepository(repoUrl)

    suspend fun installExternalAddon(repoUrl: String, entry: ManifestAddon): AddonUpdateStatus {
        val status = otaUpdateManager.installExternalAddon(repoUrl, entry)
        if (status is AddonUpdateStatus.Updated || status is AddonUpdateStatus.UpToDate) {
            addonRuntime.invalidateAddon(entry.id)
        }
        return status
    }

    suspend fun uninstallAddon(addonId: String): UninstallAddonResult {
        val outcome = otaUpdateManager.uninstallAddon(addonId)
        if (outcome is UninstallAddonResult.Uninstalled) addonRuntime.invalidateAddon(addonId)
        return outcome
    }

    suspend fun isCoreAddon(addonId: String): Boolean = otaUpdateManager.isCoreAddon(addonId)

    suspend fun getManifest(): AddonManifest? {
        ensureReady()
        return otaUpdateManager.getCachedManifest()
    }

    suspend fun getEnabledAddons(resource: AddonResource? = null): List<ManifestAddon> {
        val prefs = preferencesProvider.currentRuntimePreferences()
        val manifest = getManifest() ?: return emptyList()
        val byId = manifest.addons.associateBy { it.id }

        if (resource == null) {
            return manifest.addons
                .filter { it.enabled && it.id !in prefs.disabledAddonIds }
                .sortedBy { it.priority }
        }

        val indexed = manifest.resourceIndex[resource].orEmpty()
            .mapNotNull { byId[it] }
            .filter { it.enabled && it.id !in prefs.disabledAddonIds }
        val indexedIds = indexed.map(ManifestAddon::id).toSet()
        val remaining = manifest.addons
            .filter {
                it.enabled && it.id !in prefs.disabledAddonIds && resource in it.resources && it.id !in indexedIds
            }
            .sortedBy { it.priority }
        return indexed + remaining
    }

    suspend fun getAddonsFor(resource: AddonResource, canonicalId: String? = null): List<ManifestAddon> {
        val enabled = getEnabledAddons(resource)
        if (canonicalId.isNullOrBlank()) return enabled
        val matching = enabled.filter { it.matchesId(canonicalId) }
        return matching.ifEmpty { enabled }
    }

    suspend fun getInstallState(addonId: String): AddonInstallState = otaUpdateManager.getInstallState(addonId)

    suspend fun rollbackAddon(addonId: String): RollbackOutcome {
        val outcome = otaUpdateManager.rollbackAddon(addonId)
        if (outcome.rolledBack) addonRuntime.invalidateAddon(addonId)
        return outcome
    }

    suspend fun resetQuarantine(addonId: String) = otaUpdateManager.resetQuarantine(addonId)

    suspend fun getSettingsSchema(addonId: String): List<SettingField> =
        resourceExecutor.getSettingsSchema(addonId)

    suspend fun getCatalogs(addonId: String? = null): List<CatalogDescriptor> =
        resourceExecutor.getCatalogs(addonId)

    suspend fun getCatalog(
        catalogId: String,
        page: Int = 1,
        limit: Int = 20,
        filter: CatalogFilter = CatalogFilter(),
        addonId: String? = null,
    ): ResourceEnvelope<CatalogPage> = resourceExecutor.getCatalog(catalogId, page, limit, filter, addonId)

    suspend fun getCatalogBatch(
        catalogIds: List<String>,
        limit: Int = 12,
        filter: CatalogFilter = CatalogFilter(),
        addonId: String? = null,
    ): ResourceEnvelope<Map<String, CatalogPage>> = resourceExecutor.getCatalogBatch(catalogIds, limit, filter, addonId)

    suspend fun getSchedule(
        startUnix: Long? = null,
        endUnix: Long? = null,
        page: Int = 1,
        limit: Int = 50,
        sfw: Boolean? = null,
        addonId: String? = null,
    ): ResourceEnvelope<SchedulePage> = resourceExecutor.getSchedule(startUnix, endUnix, page, limit, sfw, addonId)

    suspend fun resolveMappings(id: String, ids: CanonicalIds? = null, addonId: String? = null): ResourceEnvelope<CanonicalIds?> =
        resourceExecutor.resolveMappings(id, ids, addonId)

    suspend fun getMeta(id: String, ids: CanonicalIds? = null, addonId: String? = null): ResourceEnvelope<AnimeMeta?> =
        resourceExecutor.getMeta(id, ids, addonId)

    suspend fun getEpisodes(
        id: String,
        ids: CanonicalIds? = null,
        includeSpecials: Boolean = true,
        includeFillerTags: Boolean = true,
        animeTitle: String? = null,
        addonId: String? = null,
    ): ResourceEnvelope<EpisodeGuide> = resourceExecutor.getEpisodes(id, ids, includeSpecials, includeFillerTags, animeTitle, addonId)

    suspend fun getSkipMarkers(
        id: String,
        ids: CanonicalIds? = null,
        episodeNumber: Int,
        episodeLengthSeconds: Int? = null,
        addonId: String? = null,
    ): ResourceEnvelope<List<SkipMarker>> = resourceExecutor.getSkipMarkers(id, ids, episodeNumber, episodeLengthSeconds, addonId)

    fun resolvePlaybackProgressive(
        anime: AnimeIdentity,
        episode: EpisodeRef,
        category: StreamQueryCategory = StreamQueryCategory.ALL,
        preferredLanguages: List<String> = listOf("en"),
        addonIds: List<String>? = null,
    ): Flow<ProgressiveEvent> = playbackOrchestrator.resolvePlaybackProgressive(anime, episode, category, preferredLanguages, addonIds)

    fun resolveStreams(
        anime: AnimeIdentity,
        episode: EpisodeRef,
        category: StreamQueryCategory = StreamQueryCategory.SUB,
        addonIds: List<String>? = null,
    ): Flow<ProgressiveEvent> = playbackOrchestrator.resolveStreams(anime, episode, category, addonIds)

    fun resolveSubtitles(
        anime: AnimeIdentity,
        episode: EpisodeRef,
        preferredLanguages: List<String> = listOf("en"),
        addonIds: List<String>? = null,
    ): Flow<ProgressiveEvent> = playbackOrchestrator.resolveSubtitles(anime, episode, preferredLanguages, addonIds)

    suspend fun testAddon(addonId: String): AddonTestResult = diagnosticRunner.testAddon(addonId)
}
