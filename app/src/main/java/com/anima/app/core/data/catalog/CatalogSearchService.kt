package com.anima.app.core.data

import com.anima.app.core.datastore.UserPreferencesStore
import com.anima.app.core.engine.AddonRepository
import com.anima.app.core.model.AnimeCard
import com.anima.app.core.model.CatalogFilter
import com.anima.app.core.model.CatalogPage
import com.anima.app.core.model.ResourceEnvelope
import com.anima.app.core.model.SchedulePage
import com.anima.app.core.common.suspendRunCatching
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

/**
 * Handles paginated catalogs, anime search, recent searches, and airing schedule SWR streams.
 */
internal class CatalogSearchService(
    private val addonRepository: AddonRepository,
    private val catalogCacheDao: CatalogCacheDao,
    private val userPreferencesStore: UserPreferencesStore,
    private val seedCardCache: SeedCardCache,
    private val dubInfoRepository: DubInfoRepository?,
    private val json: Json,
    private val ioDispatcher: CoroutineDispatcher,
    private val clockMs: () -> Long,
) {
    fun observeCatalogPage(
        catalogId: String,
        page: Int,
        limit: Int,
        filter: CatalogFilter,
        addonId: String?,
    ): Flow<SwrResource<CatalogPage>> = flow<SwrResource<CatalogPage>> {
        val includeAdult = suspendRunCatching { userPreferencesStore.current().showAdultContent }
            .getOrDefault(false)
        val cacheKey = "catalog:${addonId ?: "default"}:$catalogId:p$page:l$limit:$includeAdult:${filter.hashCode()}"
        val cached = if (filter == CatalogFilter() || filter.query.isNullOrBlank()) {
            CatalogCacheHelper.read<CatalogPage>(catalogCacheDao, json, cacheKey)
        } else {
            null
        }
        if (cached != null) {
            emit(SwrResource(data = cached, isFromCache = true, isRefreshing = true))
        } else {
            emit(SwrResource(data = null, isFromCache = false, isRefreshing = true))
        }

        val env = suspendRunCatching {
            addonRepository.getCatalog(
                catalogId = catalogId,
                page = page,
                limit = limit,
                filter = filter,
                addonId = addonId,
            )
        }.getOrElse { err ->
            emit(
                SwrResource(
                    data = cached,
                    isFromCache = cached != null,
                    isRefreshing = false,
                    error = err,
                ),
            )
            return@flow
        }

        val decoratedData = env.data.copy(items = applyDubFlags(env.data.items))
        if (decoratedData.items.isNotEmpty()) seedCardCache.putAll(decoratedData.items)
        if (decoratedData.items.isNotEmpty() && filter.query.isNullOrBlank()) {
            CatalogCacheHelper.write(
                dao = catalogCacheDao,
                json = json,
                key = cacheKey,
                value = decoratedData,
                fetchedAtEpochMs = clockMs(),
                ttlMs = CatalogCacheHelper.HOME_FEEDS_TTL_MS,
            )
        }
        val cachedDecorated = cached?.let { it.copy(items = applyDubFlags(it.items)) }
        emit(
            SwrResource(
                data = decoratedData.takeIf { it.items.isNotEmpty() } ?: cachedDecorated ?: decoratedData,
                isFromCache = decoratedData.items.isEmpty() && cachedDecorated != null,
                isRefreshing = false,
                diagnostics = env.diagnostics,
            ),
        )
    }.flowOn(ioDispatcher)

    suspend fun getCatalogPage(
        catalogId: String,
        page: Int,
        limit: Int,
        filter: CatalogFilter,
        addonId: String?,
    ): ResourceEnvelope<CatalogPage> = withContext(ioDispatcher) {
        val env = addonRepository.getCatalog(
            catalogId = catalogId,
            page = page,
            limit = limit,
            filter = filter,
            addonId = addonId,
        )
        env.copy(data = env.data.copy(items = applyDubFlags(env.data.items)))
    }

    suspend fun searchAnime(
        filter: CatalogSearchFilter,
        addonId: String?,
    ): ResourceEnvelope<CatalogPage> = withContext(ioDispatcher) {
        val env = addonRepository.getCatalog(
            catalogId = SEARCH_CATALOG_ID,
            page = filter.page,
            limit = filter.limit,
            filter = filter.toCatalogFilter(),
            addonId = addonId,
        )
        val decorated = env.copy(data = env.data.copy(items = applyDubFlags(env.data.items)))
        if (decorated.data.items.isNotEmpty()) seedCardCache.putAll(decorated.data.items)
        decorated
    }

    fun observeAiringSchedule(
        startUnix: Long?,
        endUnix: Long?,
        page: Int,
        limit: Int,
        forceRefresh: Boolean = false,
    ): Flow<SwrResource<SchedulePage>> = flow<SwrResource<SchedulePage>> {
        val sfw = !suspendRunCatching { userPreferencesStore.current().showAdultContent }.getOrDefault(false)
        val cached = if (forceRefresh) {
            null
        } else {
            CatalogCacheHelper.readSchedule(
                dao = catalogCacheDao,
                json = json,
                startUnix = startUnix,
                endUnix = endUnix,
                page = page,
                sfw = sfw,
            )
        }
        if (cached != null && cached.entries.isNotEmpty()) {
            emit(SwrResource(data = cached, isFromCache = true, isRefreshing = true))
        } else {
            emit(SwrResource(data = null, isFromCache = false, isRefreshing = true))
        }

        val env = suspendRunCatching {
            addonRepository.getSchedule(
                startUnix = startUnix,
                endUnix = endUnix,
                page = page,
                limit = limit,
                sfw = sfw,
            )
        }.getOrElse { err ->
            emit(
                SwrResource(
                    data = cached,
                    isFromCache = cached != null,
                    isRefreshing = false,
                    error = err,
                ),
            )
            return@flow
        }

        if (env.data.entries.isNotEmpty()) {
            val decoratedEntries = env.data.entries.map { entry ->
                val dubbed = dubInfoRepository?.isCatalogDubbed(entry.anime.ids, entry.anime.id)
                    ?: entry.anime.hasDub
                if (entry.anime.hasDub == dubbed) entry else entry.copy(anime = entry.anime.copy(hasDub = dubbed))
            }
            val decoratedSchedule = env.data.copy(entries = decoratedEntries)
            seedCardCache.putAll(decoratedSchedule.entries.map { it.anime })
            CatalogCacheHelper.writeSchedule(
                dao = catalogCacheDao,
                json = json,
                startUnix = startUnix,
                endUnix = endUnix,
                page = page,
                sfw = sfw,
                schedule = decoratedSchedule,
                fetchedAtEpochMs = clockMs(),
            )
            emit(
                SwrResource(
                    data = decoratedSchedule,
                    isFromCache = false,
                    isRefreshing = false,
                    diagnostics = env.diagnostics,
                ),
            )
        } else {
            emit(
                SwrResource(
                    data = cached ?: env.data,
                    isFromCache = cached != null,
                    isRefreshing = false,
                    diagnostics = env.diagnostics,
                ),
            )
        }
    }.flowOn(ioDispatcher)

    suspend fun getRecentSearches(): List<String> = withContext(ioDispatcher) {
        CatalogCacheHelper.readRecentSearches(catalogCacheDao, json)
    }

    suspend fun saveRecentSearches(items: List<String>) = withContext(ioDispatcher) {
        CatalogCacheHelper.writeRecentSearches(catalogCacheDao, json, items, clockMs())
    }

    private fun applyDubFlags(cards: List<AnimeCard>): List<AnimeCard> =
        dubInfoRepository?.decorateCards(cards) ?: cards

    companion object {
        const val SEARCH_CATALOG_ID = "search"
    }
}
