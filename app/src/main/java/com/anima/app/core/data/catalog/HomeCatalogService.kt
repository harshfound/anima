package com.anima.app.core.data

import co.touchlab.kermit.Logger
import com.anima.app.core.datastore.UserPreferencesStore
import com.anima.app.core.engine.AddonRepository
import com.anima.app.core.model.AddonResource
import com.anima.app.core.model.AnimeCard
import com.anima.app.core.model.AnimeFormat
import com.anima.app.core.model.AnimeStatus
import com.anima.app.core.model.CatalogFilter
import com.anima.app.core.common.suspendRunCatching
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlin.random.Random

/**
 * Handles SWR home discovery rails and progressive Hero Spotlight HD artwork hydration.
 */
internal class HomeCatalogService(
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
        forceRefresh: Boolean,
        limitPerRail: Int,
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
                                heroSpotlight = buildHeroSpotlight(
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
                            val hydratedHero = hydrateHeroSpotlightArtwork(rotated.heroSpotlight)
                            if (hydratedHero != rotated.heroSpotlight || needsHeroRotation) {
                                val finalized = rotated.copy(heroSpotlight = prioritizeHeroWithArtwork(hydratedHero))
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
                    buildHeroSpotlight(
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
                        hydrateHeroSpotlightArtwork(fresh.heroSpotlight)
                    } else {
                        fresh.heroSpotlight
                    }
                    val orderedHero = prioritizeHeroWithArtwork(hydratedHero)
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

    private fun applyDubFlags(cards: List<AnimeCard>): List<AnimeCard> =
        dubInfoRepository?.decorateCards(cards) ?: cards

    private fun applyDubFlagsToHomeFeeds(feeds: HomeFeeds): HomeFeeds = feeds.copy(
        heroSpotlight = applyDubFlags(feeds.heroSpotlight),
        trending = applyDubFlags(feeds.trending),
        seasonal = applyDubFlags(feeds.seasonal),
        popular = applyDubFlags(feeds.popular),
        movies = applyDubFlags(feeds.movies),
        topRated = applyDubFlags(feeds.topRated),
        upcoming = applyDubFlags(feeds.upcoming),
    )

    private suspend fun hydrateHeroSpotlightArtwork(spotlight: List<AnimeCard>): List<AnimeCard> {
        if (spotlight.isEmpty()) return spotlight
        return coroutineScope {
            spotlight.map { card ->
                async {
                    if (hdArtworkResolver != null) {
                        suspendRunCatching {
                            withTimeoutOrNull(HERO_ARTWORK_TIMEOUT_MS) { hdArtworkResolver.enrichCard(card) }
                        }.getOrNull() ?: card
                    } else {
                        val existing = CanonicalIdHelper.resolveMetahubLogoUrl(card.logoUrl, card.ids)
                        if (existing != null) {
                            if (existing == card.logoUrl) card else card.copy(logoUrl = existing)
                        } else {
                            val reconciled = suspendRunCatching {
                                withTimeoutOrNull(4_000L) { addonRepository.resolveMappings(card.id, card.ids).data }
                            }.getOrNull()
                            val mergedIds = if (reconciled != null) {
                                CanonicalIdHelper.merge(card.ids, reconciled)
                            } else {
                                card.ids
                            }
                            val logoUrl = CanonicalIdHelper.resolveMetahubLogoUrl(card.logoUrl, mergedIds)
                            if (logoUrl != card.logoUrl || mergedIds != card.ids) {
                                card.copy(ids = mergedIds, logoUrl = logoUrl)
                            } else {
                                card
                            }
                        }
                    }
                }
            }.awaitAll()
        }
    }

    private fun prioritizeHeroWithArtwork(spotlight: List<AnimeCard>): List<AnimeCard> =
        spotlight.sortedWith(
            compareByDescending<AnimeCard> { !it.logoUrl.isNullOrBlank() }
                .thenByDescending { !it.banner.isNullOrBlank() },
        )

    private fun buildHeroSpotlight(
        trending: List<AnimeCard>,
        seasonal: List<AnimeCard>,
        popular: List<AnimeCard>,
        topRated: List<AnimeCard>,
        movies: List<AnimeCard>,
        epochDay: Long,
    ): List<AnimeCard> {
        val weightedSources = buildList {
            trending.forEachIndexed { idx, card -> add(card to (22.0 - idx.coerceAtMost(15))) }
            seasonal.forEachIndexed { idx, card -> add(card to (18.0 - idx.coerceAtMost(12))) }
            topRated.forEachIndexed { idx, card -> add(card to (14.0 - idx.coerceAtMost(10))) }
            movies.forEachIndexed { idx, card -> add(card to (10.0 - idx.coerceAtMost(8))) }
            popular.forEachIndexed { idx, card -> add(card to (8.0 - idx.coerceAtMost(8))) }
        }
        val bestBoostById = LinkedHashMap<String, Double>()
        val uniqueCards = LinkedHashMap<String, AnimeCard>()
        weightedSources.forEach { (card, sourceBoost) ->
            uniqueCards.putIfAbsent(card.id, card)
            val prev = bestBoostById[card.id] ?: 0.0
            if (sourceBoost > prev) bestBoostById[card.id] = sourceBoost
        }

        val allEligible = uniqueCards.values.filter { card ->
            !card.isAdult &&
                card.status != AnimeStatus.NOT_YET_RELEASED &&
                card.status != AnimeStatus.CANCELLED &&
                card.format != AnimeFormat.MUSIC &&
                card.format != AnimeFormat.SPECIAL &&
                card.format != AnimeFormat.OVA
        }

        fun curationScore(card: AnimeCard): Double {
            val normalizedScore = card.score?.let { if (it > 10.0) it else it * 10.0 } ?: 70.0
            val popularityBonus = ((card.popularity ?: 0) / 25_000.0).coerceAtMost(12.0)
            val artworkBonus = (if (!card.banner.isNullOrBlank()) 8.0 else 0.0) +
                (if (!card.poster.isNullOrBlank()) 4.0 else 0.0) +
                (if (!card.logoUrl.isNullOrBlank()) 6.0 else 0.0)
            val airingBonus = if (card.status == AnimeStatus.RELEASING) 4.0 else 0.0
            val synopsisBonus = if (!card.synopsis.isNullOrBlank()) 2.0 else 0.0
            return normalizedScore + (bestBoostById[card.id] ?: 0.0) + popularityBonus + artworkBonus + airingBonus + synopsisBonus
        }

        val hasArtwork: (AnimeCard) -> Boolean = { !it.banner.isNullOrBlank() || !it.poster.isNullOrBlank() }
        val normalizedScoreOf: (AnimeCard) -> Double? = { card ->
            card.score?.let { if (it > 10.0) it else it * 10.0 }
        }

        val tier1 = allEligible.filter { card ->
            hasArtwork(card) && ((normalizedScoreOf(card) ?: 0.0) >= 76.0 || (card.popularity ?: 0) >= 35_000)
        }.sortedByDescending(::curationScore)

        val tier2 = allEligible.filter { card ->
            hasArtwork(card) && ((normalizedScoreOf(card) ?: 68.0) >= 68.0)
        }.sortedByDescending(::curationScore)

        val tier3 = if (allEligible.isNotEmpty()) {
            allEligible.sortedByDescending(::curationScore)
        } else {
            uniqueCards.values.sortedByDescending(::curationScore)
        }

        val candidatePool = buildList {
            addAll(tier1.take(14))
            if (size < MAX_HERO_SPOTLIGHT_ITEMS) {
                tier2.filter { candidate -> none { it.id == candidate.id } }.forEach { add(it) }
            }
            if (size < MAX_HERO_SPOTLIGHT_ITEMS) {
                tier3.filter { candidate -> none { it.id == candidate.id } }.forEach { add(it) }
            }
        }

        val rng = Random(epochDay * 1_000_003L + 31L)
        return candidatePool
            .take(HERO_CURATION_POOL_SIZE)
            .shuffled(rng)
            .take(MAX_HERO_SPOTLIGHT_ITEMS)
            .sortedByDescending(::curationScore)
    }

    companion object {
        const val ANILIST_ADDON_ID = "anilist"
        const val MAX_HERO_SPOTLIGHT_ITEMS = 6
        private const val HERO_CURATION_POOL_SIZE = 14
        private const val HERO_ARTWORK_TIMEOUT_MS = 12_000L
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
