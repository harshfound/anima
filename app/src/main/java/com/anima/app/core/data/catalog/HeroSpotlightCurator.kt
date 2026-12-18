package com.anima.app.core.data

import com.anima.app.core.common.suspendRunCatching
import com.anima.app.core.engine.AddonRepository
import com.anima.app.core.model.AnimeCard
import com.anima.app.core.model.AnimeFormat
import com.anima.app.core.model.AnimeStatus
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.random.Random

/**
 * Deterministic daily Hero Spotlight curation and bounded-timeout HD artwork hydration.
 */
internal object HeroSpotlightCurator {
    const val MAX_HERO_SPOTLIGHT_ITEMS = 6
    private const val HERO_CURATION_POOL_SIZE = 14
    private const val HERO_ARTWORK_TIMEOUT_MS = 12_000L

    suspend fun hydrateHeroSpotlightArtwork(
        spotlight: List<AnimeCard>,
        hdArtworkResolver: HdArtworkResolver?,
        addonRepository: AddonRepository,
    ): List<AnimeCard> {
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

    fun prioritizeHeroWithArtwork(spotlight: List<AnimeCard>): List<AnimeCard> =
        spotlight.sortedWith(
            compareByDescending<AnimeCard> { !it.logoUrl.isNullOrBlank() }
                .thenByDescending { !it.banner.isNullOrBlank() },
        )

    fun buildHeroSpotlight(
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
}
