package com.anima.app.core.data

import co.touchlab.kermit.Logger
import com.anima.app.core.common.suspendRunCatching
import com.anima.app.core.datastore.UserPreferencesStore
import com.anima.app.core.engine.AddonRepository
import com.anima.app.core.model.AddonResource
import com.anima.app.core.model.CatalogFilter
import com.anima.app.core.model.DubCatalogSnapshot
import com.anima.app.core.model.HomeFeeds
import com.anima.app.core.model.SwrResource
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json

/**
 * Handles SWR home discovery rails and progressive Hero Spotlight HD artwork hydration.
 */
class HomeCatalogService(
    private val addonRepository: AddonRepository,
    private val catalogCacheDao: CatalogCacheDao,
    private val userPreferencesStore: UserPreferencesStore,
    private val seedCardCache: SeedCardCache,
    private val hdArtworkResolver: HdArtworkResolver?,
    private val dubInfoRepository: DubInfoRepository?,
    private val json: Json,
    private val ioDispatcher: CoroutineDispatcher,
    private val clockMs: () -> Long,
) {
    private val log = Logger.withTag("HomeCatalogService")

    fun observeHomeFeeds(
        forceRefresh: Boolean = false,
        limitPerRail: Int = DEFAULT_HOME_RAIL_LIMIT,
    ): Flow<SwrResource<HomeFeeds>> {
        val networkFlow = flow<SwrResource<HomeFeeds>> {
            coroutineScope {
                val includeAdult = suspendRunCatching { userPreferencesStore.current().showAdultContent }
                    .getOrDefault(false)
                val cached = CatalogCacheHelper.readHomeFeeds(catalogCacheDao, json, includeAdult)
                val nowMs = clockMs()
                val currentEpochDay = nowMs / MILLIS_PER_DAY
                val cacheFresh = !forceRefresh &&
                    cached != null &&
                    !cached.isEmpty &&
                    (nowMs - cached.fetchedAtEpochMs) < HOME_SILENT_REVALIDATE_MIN_AGE_MS

                if (dubInfoRepository != null) {
                    launch {
                        if (!forceRefresh && cached != null && !cached.isEmpty) {
                            delay(350L)
                        }
                        suspendRunCatching { dubInfoRepository.ensureInitialized(forceRefresh = forceRefresh) }
                    }
                }

                if (cached != null && !cached.isEmpty) {
                    seedCardCache.putAll(
                        cached.heroSpotlight + cached.trending + cached.seasonal + cached.popular +
                            cached.movies + cached.topRated + cached.upcoming,
                    )
                    if (cacheFresh) {
                        val dayRolledOver = cached.heroSpotlightEpochDay != currentEpochDay
                        val needsHeroRotation = dayRolledOver &&
                            (cached.trending.isNotEmpty() || cached.seasonal.isNotEmpty())
                        val rotated = if (needsHeroRotation) {
                            cached.copy(
                                heroSpotlight = HeroSpotlightCurator.buildHeroSpotlight(
                                    trending = cached.trending,
                                    seasonal = cached.seasonal,
                                    popular = cached.popular,
                                    topRated = cached.topRated,
                                    movies = cached.movies,
                                    epochDay = currentEpochDay,
                                ),
                                heroSpotlightEpochDay = currentEpochDay,
                            )
                        } else {
                            cached
                        }
                        emit(SwrResource(data = rotated, isFromCache = true, isRefreshing = false))

                        val needsHeroArtwork = rotated.heroSpotlight.any {
                            it.logoUrl.isNullOrBlank() || it.banner.isNullOrBlank()
                        }
                        if (needsHeroRotation || needsHeroArtwork) {
                            val hydratedHero = HeroSpotlightCurator.hydrateHeroSpotlightArtwork(
                                spotlight = rotated.heroSpotlight,
                                hdArtworkResolver = hdArtworkResolver,
                                addonRepository = addonRepository,
                            )
                            if (hydratedHero != rotated.heroSpotlight || needsHeroRotation) {
                                val finalized = rotated.copy(
                                    heroSpotlight = HeroSpotlightCurator.prioritizeHeroWithArtwork(hydratedHero),
                                )
                                CatalogCacheHelper.writeHomeFeeds(
                                    dao = catalogCacheDao,
                                    json = json,
                                    includeAdult = includeAdult,
                                    feeds = finalized,
                                    fetchedAtEpochMs = finalized.fetchedAtEpochMs,
                                )
                                emit(SwrResource(data = finalized, isFromCache = true, isRefreshing = false))
                            }
                        }
                        return@coroutineScope
                    }
                    emit(SwrResource(data = cached, isFromCache = true, isRefreshing = true))
                } else {
                    emit(SwrResource(data = null, isFromCache = false, isRefreshing = true))
                }

                val preferredAddonId = addonRepository.getEnabledAddons(AddonResource.CATALOG)
                    .firstOrNull { it.id == ANILIST_ADDON_ID }
                    ?.id

                val env = suspendRunCatching {
                    addonRepository.getCatalogBatch(
                        catalogIds = HOME_CATALOG_IDS,
                        limit = limitPerRail,
                        filter = CatalogFilter(sfw = !includeAdult),
                        addonId = preferredAddonId,
                    )
                }.getOrElse { error ->
                    log.w(error) { "Home catalog batch refresh failed" }
                    emit(
                        SwrResource(
                            data = cached,
                            isFromCache = cached != null,
                            isRefreshing = false,
                            error = error,
                        ),
                    )
                    return@coroutineScope
                }

                val trending = env.data["trending"]?.items.orEmpty()
                val seasonal = env.data["seasonal"]?.items.orEmpty()
                val popular = env.data["popular"]?.items.orEmpty()
                val movies = env.data["movies"]?.items.orEmpty()
                val topRated = env.data["top_rated"]?.items.orEmpty()
                val upcoming = env.data["upcoming"]?.items.orEmpty()

                val reuseSameDayHero = cached != null &&
                    cached.heroSpotlight.isNotEmpty() &&
                    cached.heroSpotlightEpochDay == currentEpochDay &&
                    cached.heroSpotlightEpochDay > 0L

                val spotlight = if (reuseSameDayHero) {
                    cached.heroSpotlight
                } else {
                    HeroSpotlightCurator.buildHeroSpotlight(
                        trending = trending,
                        seasonal = seasonal,
                        popular = popular,
                        topRated = topRated,
                        movies = movies,
                        epochDay = currentEpochDay,
                    )
                }

                val fresh = HomeFeeds(
                    heroSpotlight = spotlight,
                    heroSpotlightEpochDay = currentEpochDay,
                    trending = trending,
                    seasonal = seasonal,
                    popular = popular,
                    movies = movies,
                    topRated = topRated,
                    upcoming = upcoming,
                    fetchedAtEpochMs = clockMs(),
                    diagnostics = env.diagnostics,
                )

                if (!fresh.isEmpty) {
                    seedCardCache.putAll(
                        fresh.heroSpotlight + fresh.trending + fresh.seasonal + fresh.popular +
                            fresh.movies + fresh.topRated + fresh.upcoming,
                    )
                    CatalogCacheHelper.writeHomeFeeds(
                        dao = catalogCacheDao,
                        json = json,
                        includeAdult = includeAdult,
                        feeds = fresh,
                        fetchedAtEpochMs = fresh.fetchedAtEpochMs,
                    )
                    emit(
                        SwrResource(
                            data = fresh,
                            isFromCache = false,
                            isRefreshing = true,
                            diagnostics = env.diagnostics,
                        ),
                    )

                    val needsArtwork = fresh.heroSpotlight.any {
                        it.logoUrl.isNullOrBlank() || it.banner.isNullOrBlank()
                    }
                    val hydratedHero = if (needsArtwork) {
                        HeroSpotlightCurator.hydrateHeroSpotlightArtwork(
                            spotlight = fresh.heroSpotlight,
                            hdArtworkResolver = hdArtworkResolver,
                            addonRepository = addonRepository,
                        )
                    } else {
                        fresh.heroSpotlight
                    }
                    val orderedHero = HeroSpotlightCurator.prioritizeHeroWithArtwork(hydratedHero)
                    val finalized = if (orderedHero != fresh.heroSpotlight) {
                        fresh.copy(heroSpotlight = orderedHero).also { withArtwork ->
                            CatalogCacheHelper.writeHomeFeeds(
                                dao = catalogCacheDao,
                                json = json,
                                includeAdult = includeAdult,
                                feeds = withArtwork,
                                fetchedAtEpochMs = withArtwork.fetchedAtEpochMs,
                            )
                        }
                    } else {
                        fresh
                    }
                    emit(
                        SwrResource(
                            data = finalized,
                            isFromCache = false,
                            isRefreshing = false,
                            diagnostics = env.diagnostics,
                        ),
                    )
                } else {
                    emit(
                        SwrResource(
                            data = cached,
                            isFromCache = cached != null,
                            isRefreshing = false,
                            diagnostics = env.diagnostics,
                        ),
                    )
                }
            }
        }
        val dubFlow = dubInfoRepository?.snapshotFlow ?: flowOf(DubCatalogSnapshot())
        return combine(networkFlow, dubFlow) { resource, _ ->
            val current = resource.data ?: return@combine resource
            resource.copy(data = applyDubFlagsToHomeFeeds(current))
        }.flowOn(ioDispatcher)
    }

    private fun applyDubFlagsToHomeFeeds(feeds: HomeFeeds): HomeFeeds {
        val repo = dubInfoRepository ?: return feeds
        return feeds.copy(
            heroSpotlight = repo.decorateCards(feeds.heroSpotlight),
            trending = repo.decorateCards(feeds.trending),
            seasonal = repo.decorateCards(feeds.seasonal),
            popular = repo.decorateCards(feeds.popular),
            movies = repo.decorateCards(feeds.movies),
            topRated = repo.decorateCards(feeds.topRated),
            upcoming = repo.decorateCards(feeds.upcoming),
        )
    }

    companion object {
        const val ANILIST_ADDON_ID = "anilist"
        const val DEFAULT_HOME_RAIL_LIMIT = 12
        const val MAX_HERO_SPOTLIGHT_ITEMS = HeroSpotlightCurator.MAX_HERO_SPOTLIGHT_ITEMS
        private const val MILLIS_PER_DAY = 86_400_000L
        private const val HOME_SILENT_REVALIDATE_MIN_AGE_MS = 30L * 60L * 1000L
        val HOME_CATALOG_IDS = listOf(
            "trending",
            "seasonal",
            "popular",
            "movies",
            "top_rated",
            "upcoming",
        )
    }
}
