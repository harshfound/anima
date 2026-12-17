package com.anima.app.core.engine

import com.anima.app.core.model.AnimeIdentity
import com.anima.app.core.model.CanonicalIds
import com.anima.app.core.model.CatalogFilter
import com.anima.app.core.model.EpisodeRef
import com.anima.app.core.model.StreamQueryCategory
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.put

/**
 * Serializes typed QuickJS addon request envelopes paired with fresh cancellation tokens.
 */
internal class AddonRequestCodec(
    private val decoder: AddonProgressiveDecoder,
    private val json: Json,
) {
    fun encodeCatalog(
        catalogId: String,
        page: Int,
        limit: Int,
        filter: CatalogFilter?,
        settingsJson: String,
        budgetMs: Long,
        allowStale: Boolean,
    ): Pair<String, String> {
        val token = decoder.newCancelToken()
        val req = decoder.buildReqObject(settingsJson, token, budgetMs, allowStale) {
            put("catalogId", catalogId)
            put("page", page)
            put("limit", limit)
            if (filter != null) put("filter", json.encodeToJsonElement(CatalogFilter.serializer(), filter))
        }
        return token to req.toString()
    }

    fun encodeCatalogBatch(
        catalogIds: List<String>,
        limit: Int,
        filter: CatalogFilter?,
        settingsJson: String,
        budgetMs: Long,
        allowStale: Boolean,
    ): Pair<String, String> {
        val token = decoder.newCancelToken()
        val req = decoder.buildReqObject(settingsJson, token, budgetMs, allowStale) {
            put("catalogIds", json.encodeToJsonElement(ListSerializer(String.serializer()), catalogIds))
            put("limit", limit)
            if (filter != null) put("filter", json.encodeToJsonElement(CatalogFilter.serializer(), filter))
        }
        return token to req.toString()
    }

    fun encodeSchedule(
        startUnix: Long?,
        endUnix: Long?,
        page: Int,
        limit: Int,
        sfw: Boolean?,
        settingsJson: String,
        budgetMs: Long,
        allowStale: Boolean,
    ): Pair<String, String> {
        val token = decoder.newCancelToken()
        val req = decoder.buildReqObject(settingsJson, token, budgetMs, allowStale) {
            if (startUnix != null) put("startUnix", startUnix)
            if (endUnix != null) put("endUnix", endUnix)
            put("page", page)
            put("limit", limit)
            if (sfw != null) put("sfw", sfw)
        }
        return token to req.toString()
    }

    fun encodeIdLookup(
        id: String,
        ids: CanonicalIds?,
        settingsJson: String,
        budgetMs: Long,
        allowStale: Boolean,
    ): Pair<String, String> {
        val token = decoder.newCancelToken()
        val req = decoder.buildReqObject(settingsJson, token, budgetMs, allowStale) {
            put("id", id)
            if (ids != null) put("ids", json.encodeToJsonElement(CanonicalIds.serializer(), ids))
        }
        return token to req.toString()
    }

    fun encodeEpisodes(
        id: String,
        ids: CanonicalIds?,
        includeSpecials: Boolean,
        includeFillerTags: Boolean,
        animeTitle: String?,
        settingsJson: String,
        budgetMs: Long,
        allowStale: Boolean,
    ): Pair<String, String> {
        val token = decoder.newCancelToken()
        val req = decoder.buildReqObject(settingsJson, token, budgetMs, allowStale) {
            put("id", id)
            if (ids != null) put("ids", json.encodeToJsonElement(CanonicalIds.serializer(), ids))
            put("includeSpecials", includeSpecials)
            put("includeFillerTags", includeFillerTags)
            if (!animeTitle.isNullOrBlank()) put("animeTitle", animeTitle)
        }
        return token to req.toString()
    }

    fun encodeSkipMarkers(
        id: String,
        ids: CanonicalIds?,
        episodeNumber: Int,
        episodeLengthSeconds: Int?,
        settingsJson: String,
        budgetMs: Long,
        allowStale: Boolean,
    ): Pair<String, String> {
        val token = decoder.newCancelToken()
        val req = decoder.buildReqObject(settingsJson, token, budgetMs, allowStale) {
            put("id", id)
            if (ids != null) put("ids", json.encodeToJsonElement(CanonicalIds.serializer(), ids))
            put("episodeNumber", episodeNumber)
            if (episodeLengthSeconds != null) put("episodeLengthSeconds", episodeLengthSeconds)
        }
        return token to req.toString()
    }

    fun encodeStreams(
        anime: AnimeIdentity,
        episode: EpisodeRef,
        category: StreamQueryCategory,
        settingsJson: String,
        budgetMs: Long,
        allowStale: Boolean,
    ): Pair<String, String> {
        val token = decoder.newCancelToken()
        val req = decoder.buildReqObject(settingsJson, token, budgetMs, allowStale) {
            put("anime", json.encodeToJsonElement(AnimeIdentity.serializer(), anime))
            put("episode", json.encodeToJsonElement(EpisodeRef.serializer(), episode))
            put("category", category.wireValue)
        }
        return token to req.toString()
    }

    fun encodeSubtitles(
        anime: AnimeIdentity,
        episode: EpisodeRef,
        preferredLanguages: List<String>,
        settingsJson: String,
        budgetMs: Long,
        allowStale: Boolean,
    ): Pair<String, String> {
        val token = decoder.newCancelToken()
        val req = decoder.buildReqObject(settingsJson, token, budgetMs, allowStale) {
            put("anime", json.encodeToJsonElement(AnimeIdentity.serializer(), anime))
            put("episode", json.encodeToJsonElement(EpisodeRef.serializer(), episode))
            put("preferredLanguages", json.encodeToJsonElement(ListSerializer(String.serializer()), preferredLanguages))
        }
        return token to req.toString()
    }
}
