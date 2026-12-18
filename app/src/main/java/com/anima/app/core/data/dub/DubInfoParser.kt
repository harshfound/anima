package com.anima.app.core.data

import com.anima.app.core.model.AniScheduleParsedIndex
import com.anima.app.core.model.AnimeStatus
import com.anima.app.core.model.CanonicalIds
import com.anima.app.core.model.DubCatalogSnapshot
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive

@Serializable
internal data class MalDubsCachedPayload(
    val dubbedIds: List<Int> = emptyList(),
)

@Serializable
internal data class AniScheduleCachedPayload(
    val anilistLatest: Map<Int, Int> = emptyMap(),
    val malLatest: Map<Int, Int> = emptyMap(),
)

internal object DubInfoParser {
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
    ): Boolean {
        if (!snapshot.enabled || episodeNumber <= 0) return false
        val resolved = CanonicalIdHelper.canonicalize(rawCanonicalId.orEmpty(), ids)
        val malId = resolved.mal
        val anilistId = resolved.anilist
        val latestDubEpisode =
            anilistId?.let { snapshot.scheduleLatestDubByAnilistId[it] }
                ?: malId?.let { snapshot.scheduleLatestDubByMalId[it] }

        return if (status == AnimeStatus.RELEASING) {
            latestDubEpisode != null && episodeNumber <= latestDubEpisode
        } else {
            (malId != null && malId in snapshot.dubbedMalIds) ||
                (latestDubEpisode != null && episodeNumber <= latestDubEpisode)
        }
    }

    fun parseMalDubsJson(raw: String): Set<Int> {
        if (raw.isBlank()) return emptySet()
        val obj = runCatching { json.parseToJsonElement(raw) }.getOrNull() as? JsonObject ?: return emptySet()
        val out = HashSet<Int>()
        collectIntIds(obj["dubbed"] as? JsonArray, out)
        collectIntIds(obj["incomplete"] as? JsonArray, out)
        return out
    }

    fun parseAniScheduleEpisodeFeedJson(raw: String): AniScheduleParsedIndex {
        if (raw.isBlank()) return AniScheduleParsedIndex()
        val root = runCatching { json.parseToJsonElement(raw) }.getOrNull() as? JsonArray
            ?: return AniScheduleParsedIndex()
        val byAnilist = HashMap<Int, Int>()
        val byMal = HashMap<Int, Int>()
        for (el in root) {
            val obj = el as? JsonObject ?: continue
            val anilistId = obj["id"]?.jsonPrimitive?.intOrNull
            val malId = obj["idMal"]?.jsonPrimitive?.intOrNull
            val aired = (obj["episode"] as? JsonObject)?.get("aired")?.jsonPrimitive?.intOrNull
            if (aired == null || aired <= 0) continue
            if (anilistId != null && anilistId > 0) {
                byAnilist[anilistId] = maxOf(byAnilist[anilistId] ?: 0, aired)
            }
            if (malId != null && malId > 0) {
                byMal[malId] = maxOf(byMal[malId] ?: 0, aired)
            }
        }
        return AniScheduleParsedIndex(byAnilist, byMal)
    }

    fun parseAniScheduleScheduleJson(raw: String): AniScheduleParsedIndex {
        if (raw.isBlank()) return AniScheduleParsedIndex()
        val root = runCatching { json.parseToJsonElement(raw) }.getOrNull() as? JsonArray
            ?: return AniScheduleParsedIndex()
        val byAnilist = HashMap<Int, Int>()
        val byMal = HashMap<Int, Int>()
        for (el in root) {
            val obj = el as? JsonObject ?: continue
            val unaired = obj["unaired"]?.jsonPrimitive?.booleanOrNull ?: false
            if (unaired) continue
            val epNum = obj["episodeNumber"]?.jsonPrimitive?.intOrNull ?: continue
            if (epNum <= 0) continue
            val mediaOuter = obj["media"] as? JsonObject ?: continue
            val mediaInner = (mediaOuter["media"] as? JsonObject) ?: mediaOuter
            val anilistId = mediaInner["id"]?.jsonPrimitive?.intOrNull
            val malId = mediaInner["idMal"]?.jsonPrimitive?.intOrNull
            if (anilistId != null && anilistId > 0) {
                byAnilist[anilistId] = maxOf(byAnilist[anilistId] ?: 0, epNum)
            }
            if (malId != null && malId > 0) {
                byMal[malId] = maxOf(byMal[malId] ?: 0, epNum)
            }
        }
        return AniScheduleParsedIndex(byAnilist, byMal)
    }

    fun mergeAniScheduleIndices(
        first: AniScheduleParsedIndex,
        second: AniScheduleParsedIndex,
    ): AniScheduleParsedIndex {
        val anilistMerged = HashMap(first.latestByAnilistId)
        second.latestByAnilistId.forEach { (id, ep) ->
            anilistMerged[id] = maxOf(anilistMerged[id] ?: 0, ep)
        }
        val malMerged = HashMap(first.latestByMalId)
        second.latestByMalId.forEach { (id, ep) ->
            malMerged[id] = maxOf(malMerged[id] ?: 0, ep)
        }
        return AniScheduleParsedIndex(anilistMerged, malMerged)
    }

    private fun collectIntIds(array: JsonArray?, target: MutableSet<Int>) {
        if (array == null) return
        for (el in array) {
            val id = el.jsonPrimitive.intOrNull ?: el.jsonPrimitive.contentOrNull?.toIntOrNull()
            if (id != null && id > 0) target += id
        }
    }
}
