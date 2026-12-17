package com.anima.app.core.data

import co.touchlab.kermit.Logger
import com.anima.app.core.datastore.UserPreferencesStore
import com.anima.app.core.model.AnimeCard
import com.anima.app.core.model.AnimeStatus
import com.anima.app.core.model.CanonicalIds
import com.anima.app.core.common.suspendRunCatching
import com.anima.app.core.network.SsrfBlockedException
import com.anima.app.core.network.SsrfGuard
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

/**
 * Zero-lag O(1) `Sub | Dub` engine backed by MAL-Dubs (24h TTL) & AniSchedule (30m TTL).
 * Operates strictly on non-DMCA public metadata endpoints and degrades silently offline.
 */
class DubInfoRepository(
    private val httpClient: OkHttpClient,
    private val catalogCacheDao: CatalogCacheDao,
    private val preferencesStore: UserPreferencesStore,
    private val ssrfGuard: SsrfGuard? = null,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val clockMs: () -> Long = System::currentTimeMillis,
) {
    private val log = Logger.withTag("AnimaDubInfo")
    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val refreshMutex = Mutex()

    @Volatile
    private var snapshot = DubCatalogSnapshot()

    @Volatile
    private var cacheHydrated = false

    @Volatile
    private var dubInfoEnabled = true

    private val _snapshotFlow = MutableStateFlow(DubCatalogSnapshot())
    val snapshotFlow: StateFlow<DubCatalogSnapshot> = _snapshotFlow.asStateFlow()

    init {
        scope.launch {
            preferencesStore.preferencesFlow
                .map { DUB_INFO_ADDON_ID !in it.disabledAddonIds }
                .distinctUntilChanged()
                .collect { enabled ->
                    dubInfoEnabled = enabled
                    val next = snapshot.copy(enabled = enabled)
                    snapshot = next
                    _snapshotFlow.value = next
                    if (enabled) {
                        suspendRunCatching { warmAndRefreshIfStale() }
                    }
                }
        }
    }

    fun isDubInfoEnabled(): Boolean = dubInfoEnabled

    suspend fun ensureInitialized(forceRefresh: Boolean = false) {
        if (!cacheHydrated) hydrateFromRoomCache()
        val enabled = DUB_INFO_ADDON_ID !in preferencesStore.currentRuntimePreferences().disabledAddonIds
        dubInfoEnabled = enabled
        if (!enabled) return

        val now = clockMs()
        val current = snapshot
        val malStale = current.dubbedMalIds.isEmpty() || (now - current.malDubsUpdatedAtMs) >= MAL_DUBS_TTL_MS
        val scheduleStale = (current.scheduleLatestDubByAnilistId.isEmpty() && current.scheduleLatestDubByMalId.isEmpty()) ||
            (now - current.scheduleUpdatedAtMs) >= ANISCHEDULE_TTL_MS

        if (forceRefresh || malStale || scheduleStale) {
            refreshInternal(
                refreshMalDubs = forceRefresh || malStale,
                refreshSchedule = forceRefresh || scheduleStale,
            )
        }
    }

    suspend fun refreshAll(force: Boolean = true): DubCatalogSnapshot {
        ensureInitialized(forceRefresh = force)
        return snapshot
    }

    fun isCatalogDubbed(ids: CanonicalIds, rawCanonicalId: String? = null): Boolean {
        if (!dubInfoEnabled) return false
        val current = snapshot
        val resolved = CanonicalIdHelper.canonicalize(rawCanonicalId.orEmpty(), ids)
        val malId = resolved.mal
        val anilistId = resolved.anilist
        if (malId != null && malId in current.dubbedMalIds) return true
        if (anilistId != null && anilistId in current.scheduleLatestDubByAnilistId) return true
        if (malId != null && malId in current.scheduleLatestDubByMalId) return true
        return false
    }

    fun isEpisodeDubbed(
        ids: CanonicalIds,
        status: AnimeStatus?,
        episodeNumber: Int,
        rawCanonicalId: String? = null,
    ): Boolean = dubInfoEnabled && DubInfoParser.evaluateEpisodeDubAvailable(
        snapshot = snapshot,
        ids = ids,
        status = status,
        episodeNumber = episodeNumber,
        rawCanonicalId = rawCanonicalId,
    )

    fun decorateCards(cards: List<AnimeCard>): List<AnimeCard> {
        if (cards.isEmpty()) return cards
        if (!dubInfoEnabled) {
            return if (cards.any { it.hasDub }) cards.map { it.copy(hasDub = false) } else cards
        }
        return cards.map { card ->
            val dubbed = isCatalogDubbed(card.ids, card.id)
            if (card.hasDub == dubbed) card else card.copy(hasDub = dubbed)
        }
    }

    private suspend fun warmAndRefreshIfStale() {
        hydrateFromRoomCache()
        if (dubInfoEnabled) ensureInitialized(forceRefresh = false)
    }

    private suspend fun hydrateFromRoomCache() = withContext(ioDispatcher) {
        val malRow = catalogCacheDao.getByKey(CACHE_KEY_MAL_DUBS)
        val scheduleRow = catalogCacheDao.getByKey(CACHE_KEY_ANISCHEDULE)
        val decodedMal = malRow?.payloadJson?.let { raw ->
            runCatching { json.decodeFromString(MalDubsCachedPayload.serializer(), raw) }.getOrNull()
        }
        val decodedSchedule = scheduleRow?.payloadJson?.let { raw ->
            runCatching { json.decodeFromString(AniScheduleCachedPayload.serializer(), raw) }.getOrNull()
        }

        val next = DubCatalogSnapshot(
            enabled = dubInfoEnabled,
            dubbedMalIds = decodedMal?.dubbedIds?.toHashSet() ?: emptySet(),
            scheduleLatestDubByAnilistId = decodedSchedule?.anilistLatest ?: emptyMap(),
            scheduleLatestDubByMalId = decodedSchedule?.malLatest ?: emptyMap(),
            malDubsUpdatedAtMs = malRow?.fetchedAtEpochMs ?: 0L,
            scheduleUpdatedAtMs = scheduleRow?.fetchedAtEpochMs ?: 0L,
        )
        snapshot = next
        _snapshotFlow.value = next
        cacheHydrated = true
    }

    private suspend fun refreshInternal(
        refreshMalDubs: Boolean,
        refreshSchedule: Boolean,
    ) = refreshMutex.withLock {
        if (!dubInfoEnabled) return@withLock
        if (!cacheHydrated) hydrateFromRoomCache()

        withContext(ioDispatcher) {
            coroutineScope {
                val malDeferred = if (refreshMalDubs) {
                    async { suspendRunCatching { fetchAndCacheMalDubs(clockMs()) }.getOrNull() }
                } else {
                    null
                }
                val scheduleDeferred = if (refreshSchedule) {
                    async { suspendRunCatching { fetchAndCacheAniSchedule(clockMs()) }.getOrNull() }
                } else {
                    null
                }

                val malUpdated = malDeferred?.await()
                val scheduleUpdated = scheduleDeferred?.await()

                val latest = snapshot
                val merged = latest.copy(
                    enabled = dubInfoEnabled,
                    dubbedMalIds = malUpdated?.first ?: latest.dubbedMalIds,
                    malDubsUpdatedAtMs = malUpdated?.second ?: latest.malDubsUpdatedAtMs,
                    scheduleLatestDubByAnilistId = scheduleUpdated?.first?.latestByAnilistId
                        ?: latest.scheduleLatestDubByAnilistId,
                    scheduleLatestDubByMalId = scheduleUpdated?.first?.latestByMalId
                        ?: latest.scheduleLatestDubByMalId,
                    scheduleUpdatedAtMs = scheduleUpdated?.second ?: latest.scheduleUpdatedAtMs,
                )
                snapshot = merged
                _snapshotFlow.value = merged
            }
        }
    }

    private suspend fun fetchAndCacheMalDubs(nowMs: Long): Pair<Set<Int>, Long>? {
        val body = fetchText(MAL_DUBS_URL) ?: return null
        val ids = DubInfoParser.parseMalDubsJson(body)
        if (ids.isEmpty()) return null
        val payload = json.encodeToString(MalDubsCachedPayload.serializer(), MalDubsCachedPayload(ids.toList()))
        catalogCacheDao.upsert(
            CatalogCacheEntity(
                cacheKey = CACHE_KEY_MAL_DUBS,
                payloadJson = payload,
                fetchedAtEpochMs = nowMs,
                ttlMs = MAL_DUBS_TTL_MS,
            ),
        )
        return ids.toHashSet() to nowMs
    }

    private suspend fun fetchAndCacheAniSchedule(nowMs: Long): Pair<AniScheduleParsedIndex, Long>? = coroutineScope {
        val feedDeferred = async { suspendRunCatching { fetchText(ANISCHEDULE_EPISODE_FEED_URL) }.getOrNull() }
        val scheduleDeferred = async { suspendRunCatching { fetchText(ANISCHEDULE_SCHEDULE_URL) }.getOrNull() }

        val feedRaw = feedDeferred.await()
        val scheduleRaw = scheduleDeferred.await()
        if (feedRaw.isNullOrBlank() && scheduleRaw.isNullOrBlank()) return@coroutineScope null

        val mergedIndex = DubInfoParser.mergeAniScheduleIndices(
            first = feedRaw?.let(DubInfoParser::parseAniScheduleEpisodeFeedJson) ?: AniScheduleParsedIndex(),
            second = scheduleRaw?.let(DubInfoParser::parseAniScheduleScheduleJson) ?: AniScheduleParsedIndex(),
        )
        if (mergedIndex.latestByAnilistId.isEmpty() && mergedIndex.latestByMalId.isEmpty()) {
            return@coroutineScope null
        }

        val payload = json.encodeToString(
            AniScheduleCachedPayload.serializer(),
            AniScheduleCachedPayload(mergedIndex.latestByAnilistId, mergedIndex.latestByMalId),
        )
        catalogCacheDao.upsert(
            CatalogCacheEntity(
                cacheKey = CACHE_KEY_ANISCHEDULE,
                payloadJson = payload,
                fetchedAtEpochMs = nowMs,
                ttlMs = ANISCHEDULE_TTL_MS,
            ),
        )
        mergedIndex to nowMs
    }

    private fun fetchText(url: String): String? {
        try {
            ssrfGuard?.validateUrl(url)
        } catch (e: SsrfBlockedException) {
            log.w(e) { "Blocked unsafe DubInfo URL: $url" }
            return null
        }
        val req = Request.Builder().url(url).header("Accept", "application/json").get().build()
        return try {
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    log.w { "DubInfo HTTP ${resp.code} for $url" }
                    return null
                }
                resp.body.string()
            }
        } catch (e: IOException) {
            log.w(e) { "DubInfo fetch failed for $url" }
            null
        }
    }

    companion object {
        const val DUB_INFO_ADDON_ID = "dubinfo"
        const val MAL_DUBS_URL =
            "https://raw.githubusercontent.com/MAL-Dubs/MAL-Dubs/main/data/dubInfo.json"
        const val ANISCHEDULE_EPISODE_FEED_URL =
            "https://raw.githubusercontent.com/RockinChaos/AniSchedule/master/raw/dub-episode-feed.json"
        const val ANISCHEDULE_SCHEDULE_URL =
            "https://raw.githubusercontent.com/RockinChaos/AniSchedule/master/raw/dub-schedule.json"

        internal const val CACHE_KEY_MAL_DUBS = "dubinfo:mal_dubs_v1"
        internal const val CACHE_KEY_ANISCHEDULE = "dubinfo:anischedule_v1"
        internal const val MAL_DUBS_TTL_MS = 24L * 60L * 60L * 1000L
        internal const val ANISCHEDULE_TTL_MS = 30L * 60L * 1000L

        private val json = Json {
            ignoreUnknownKeys = true
            isLenient = true
        }

        fun evaluateEpisodeDubAvailable(
            snapshot: DubCatalogSnapshot,
            ids: CanonicalIds,
            status: AnimeStatus?,
            episodeNumber: Int,
            rawCanonicalId: String? = null,
        ): Boolean = DubInfoParser.evaluateEpisodeDubAvailable(snapshot, ids, status, episodeNumber, rawCanonicalId)

        fun parseMalDubsJson(raw: String): Set<Int> = DubInfoParser.parseMalDubsJson(raw)

        fun parseAniScheduleEpisodeFeedJson(raw: String): AniScheduleParsedIndex =
            DubInfoParser.parseAniScheduleEpisodeFeedJson(raw)

        fun parseAniScheduleScheduleJson(raw: String): AniScheduleParsedIndex =
            DubInfoParser.parseAniScheduleScheduleJson(raw)

        fun mergeAniScheduleIndices(
            first: AniScheduleParsedIndex,
            second: AniScheduleParsedIndex,
        ): AniScheduleParsedIndex = DubInfoParser.mergeAniScheduleIndices(first, second)
    }
}
