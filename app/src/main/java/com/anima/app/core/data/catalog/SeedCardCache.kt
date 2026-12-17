package com.anima.app.core.data

import com.anima.app.core.data.CanonicalIdHelper.toSeedMeta
import com.anima.app.core.model.AnimeCard
import com.anima.app.core.model.AnimeMeta
import com.anima.app.core.model.CanonicalIds

/**
 * Thread-safe bounded LRU cache of recently seen [AnimeCard] seeds used to render
 * instant provisional metadata on detail screens before network hydration completes.
 */
internal class SeedCardCache(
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
