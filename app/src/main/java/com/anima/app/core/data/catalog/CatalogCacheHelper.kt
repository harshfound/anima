package com.anima.app.core.data

import com.anima.app.core.data.CanonicalIdHelper.toSeedMeta
import com.anima.app.core.model.AnimeCard
import com.anima.app.core.model.AnimeMeta
import com.anima.app.core.model.CanonicalIds
import com.anima.app.core.model.EpisodeGuide
import com.anima.app.core.model.HomeFeeds
import com.anima.app.core.model.SchedulePage
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

internal object CatalogCacheHelper {
    const val HOME_FEEDS_TTL_MS = 6L * 60L * 60L * 1000L
    const val META_TTL_MS = 12L * 60L * 60L * 1000L
    const val EPISODE_GUIDE_TTL_MS = 6L * 60L * 60L * 1000L
    const val SCHEDULE_TTL_MS = 3L * 60L * 60L * 1000L
    const val RECENT_SEARCHES_TTL_MS = 365L * 24L * 60L * 60L * 1000L
    const val RECENT_SEARCHES_KEY = "ui_recent_searches"

    fun homeFeedsKey(includeAdult: Boolean): String =
        if (includeAdult) "home_feeds:all" else "home_feeds:sfw"

    fun metaKey(primaryId: String): String = "meta:v2:$primaryId"

    fun episodeGuideKey(primaryId: String): String = "episodes:v2:$primaryId"

    fun scheduleKey(startUnix: Long?, endUnix: Long?, page: Int, sfw: Boolean): String =
        "schedule:${startUnix ?: 0}:${endUnix ?: 0}:p$page:${if (sfw) "sfw" else "all"}"

    suspend inline fun <reified T> read(
        dao: CatalogCacheDao,
        json: Json,
        key: String,
    ): T? {
        val entity = dao.getByKey(key) ?: return null
        return runCatching { json.decodeFromString<T>(entity.payloadJson) }.getOrNull()
    }

    suspend inline fun <reified T> write(
        dao: CatalogCacheDao,
        json: Json,
        key: String,
        value: T,
        fetchedAtEpochMs: Long,
        ttlMs: Long,
    ) {
        val payload = runCatching { json.encodeToString(value) }.getOrNull() ?: return
        dao.upsert(
            CatalogCacheEntity(
                cacheKey = key,
                payloadJson = payload,
                fetchedAtEpochMs = fetchedAtEpochMs,
                ttlMs = ttlMs,
            ),
        )
    }

    suspend fun writeHomeFeeds(
        dao: CatalogCacheDao,
        json: Json,
        includeAdult: Boolean,
        feeds: HomeFeeds,
        fetchedAtEpochMs: Long,
    ) {
        write(dao, json, homeFeedsKey(includeAdult), feeds, fetchedAtEpochMs, HOME_FEEDS_TTL_MS)
    }

    suspend fun readHomeFeeds(
        dao: CatalogCacheDao,
        json: Json,
        includeAdult: Boolean,
    ): HomeFeeds? = read(dao, json, homeFeedsKey(includeAdult))

    suspend fun writeMeta(
        dao: CatalogCacheDao,
        json: Json,
        primaryId: String,
        meta: AnimeMeta,
        fetchedAtEpochMs: Long,
    ) {
        write(dao, json, metaKey(primaryId), meta, fetchedAtEpochMs, META_TTL_MS)
    }

    suspend fun readMeta(
        dao: CatalogCacheDao,
        json: Json,
        primaryId: String,
    ): AnimeMeta? = read(dao, json, metaKey(primaryId))

    suspend fun writeEpisodeGuide(
        dao: CatalogCacheDao,
        json: Json,
        primaryId: String,
        guide: EpisodeGuide,
        fetchedAtEpochMs: Long,
    ) {
        write(dao, json, episodeGuideKey(primaryId), guide, fetchedAtEpochMs, EPISODE_GUIDE_TTL_MS)
    }

    suspend fun readEpisodeGuide(
        dao: CatalogCacheDao,
        json: Json,
        primaryId: String,
    ): EpisodeGuide? = read(dao, json, episodeGuideKey(primaryId))

    suspend fun writeSchedule(
        dao: CatalogCacheDao,
        json: Json,
        startUnix: Long?,
        endUnix: Long?,
        page: Int,
        sfw: Boolean,
        schedule: SchedulePage,
        fetchedAtEpochMs: Long,
    ) {
        write(
            dao,
            json,
            scheduleKey(startUnix, endUnix, page, sfw),
            schedule,
            fetchedAtEpochMs,
            SCHEDULE_TTL_MS,
        )
    }

    suspend fun readSchedule(
        dao: CatalogCacheDao,
        json: Json,
        startUnix: Long?,
        endUnix: Long?,
        page: Int,
        sfw: Boolean,
    ): SchedulePage? = read(dao, json, scheduleKey(startUnix, endUnix, page, sfw))

    suspend fun readRecentSearches(dao: CatalogCacheDao, json: Json): List<String> {
        val raw = dao.getByKey(RECENT_SEARCHES_KEY)?.payloadJson ?: return emptyList()
        if (raw.isBlank()) return emptyList()
        return runCatching {
            json.decodeFromString(ListSerializer(String.serializer()), raw)
        }.getOrDefault(emptyList())
    }

    suspend fun writeRecentSearches(
        dao: CatalogCacheDao,
        json: Json,
        items: List<String>,
        fetchedAtEpochMs: Long,
    ) {
        val payload = runCatching {
            json.encodeToString(ListSerializer(String.serializer()), items)
        }.getOrNull() ?: return
        dao.upsert(
            CatalogCacheEntity(
                cacheKey = RECENT_SEARCHES_KEY,
                payloadJson = payload,
                fetchedAtEpochMs = fetchedAtEpochMs,
                ttlMs = RECENT_SEARCHES_TTL_MS,
            ),
        )
    }
}

/**
 * Thread-safe bounded LRU cache of recently seen [AnimeCard] seeds used to render
 * instant provisional metadata on detail screens before network hydration completes.
 */
class SeedCardCache(
    private val maxEntries: Int = 400,
) {
    private val lock = Any()
    private val entries = object : LinkedHashMap<String, AnimeCard>(128, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, AnimeCard>?): Boolean =
            size > maxEntries
    }

    fun putAll(cards: Iterable<AnimeCard>) {
        synchronized(lock) {
            cards.forEach { card ->
                entries[card.id] = card
                val primary = CanonicalIdHelper.fromCard(card).primary
                if (primary.isNotBlank()) entries[primary] = card
            }
        }
    }

    fun findSeedMeta(
        id: String,
        canonical: CanonicalIds,
    ): AnimeMeta? {
        val card = synchronized(lock) {
            entries[id] ?: entries[canonical.primary]
        } ?: return null
        val seed = card.toSeedMeta()
        return seed.copy(ids = CanonicalIdHelper.merge(canonical, seed.ids))
    }
}
