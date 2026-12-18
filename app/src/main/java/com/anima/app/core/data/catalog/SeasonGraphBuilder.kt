package com.anima.app.core.data

import androidx.compose.runtime.Immutable
import com.anima.app.core.model.AnimeFormat
import com.anima.app.core.model.AnimeMeta
import com.anima.app.core.model.AnimeRelation
import com.anima.app.core.model.RelationType
import java.util.PriorityQueue
import java.util.Locale

@Immutable
data class SeasonGraphNode(
    val animeId: String,
    val title: String,
    val seasonLabel: String,
    val format: AnimeFormat,
    val year: Int?,
    val episodeCount: Int?,
    val poster: String?,
    val isCurrent: Boolean,
)

/**
 * Deterministic, cycle-safe AniList season chain builder restricted to main-story
 * formats (`TV`, `TV_SHORT`, `ONA`, `MOVIE`) traversed strictly over `PREQUEL` / `SEQUEL` edges.
 */
object SeasonGraphBuilder {

    private val MAIN_STORY_FORMATS = setOf(
        AnimeFormat.TV,
        AnimeFormat.TV_SHORT,
        AnimeFormat.ONA,
        AnimeFormat.MOVIE,
    )

    private val CHAIN_RELATIONS = setOf(
        RelationType.PREQUEL,
        RelationType.SEQUEL,
    )

    private const val MAX_CHAIN_NODES = 32

    fun isMainStoryFormat(format: AnimeFormat): Boolean = format in MAIN_STORY_FORMATS

    fun buildChain(
        rootMeta: AnimeMeta,
        extraMetasById: Map<String, AnimeMeta> = emptyMap(),
    ): List<SeasonGraphNode> {
        val normalizedExtras = HashMap<String, AnimeMeta>(extraMetasById.size * 2)
        extraMetasById.forEach { (k, v) ->
            normalizedExtras[normalizeKey(k)] = v
            v.ids.anilist?.let { normalizedExtras["anilist:$it"] = v }
        }

        val rootKey = normalizeKey(rootMeta.id, rootMeta.ids.anilist)
        val nodesByKey = LinkedHashMap<String, AnimeRelation>()
        val outgoingNext = LinkedHashMap<String, MutableSet<String>>()
        val visited = HashSet<String>()
        val queue = ArrayDeque<AnimeMeta>()

        nodesByKey[rootKey] = AnimeRelation(
            id = rootMeta.id,
            ids = rootMeta.ids,
            relationType = RelationType.OTHER,
            title = rootMeta.displayTitle,
            format = rootMeta.format,
            status = rootMeta.status,
            year = rootMeta.year,
            episodeCount = rootMeta.episodeCount,
            poster = rootMeta.poster,
        )
        visited += rootKey
        queue.addLast(rootMeta)

        while (queue.isNotEmpty() && nodesByKey.size < MAX_CHAIN_NODES) {
            val current = queue.removeFirst()
            val currentKey = normalizeKey(current.id, current.ids.anilist)

            for (rel in current.relations) {
                if (rel.relationType !in CHAIN_RELATIONS) continue
                if (!isMainStoryFormat(rel.format)) continue

                val relKey = normalizeKey(rel.id, rel.ids.anilist)
                if (relKey.isBlank() || relKey == currentKey) continue

                if (!nodesByKey.containsKey(relKey)) {
                    nodesByKey[relKey] = rel
                } else {
                    val prev = nodesByKey.getValue(relKey)
                    nodesByKey[relKey] = prev.copy(
                        year = prev.year ?: rel.year,
                        episodeCount = prev.episodeCount ?: rel.episodeCount,
                        poster = prev.poster ?: rel.poster,
                    )
                }

                when (rel.relationType) {
                    RelationType.PREQUEL -> outgoingNext.getOrPut(relKey) { LinkedHashSet() }.add(currentKey)
                    RelationType.SEQUEL -> outgoingNext.getOrPut(currentKey) { LinkedHashSet() }.add(relKey)
                    else -> Unit
                }

                if (visited.add(relKey)) {
                    normalizedExtras[relKey]?.let { nextMeta ->
                        queue.addLast(nextMeta)
                    }
                }
            }
        }

        if (nodesByKey.size <= 1) return emptyList()

        val orderedKeys = topologicalChronologicalSort(nodesByKey, outgoingNext)
        var seriesCounter = 0
        var movieCounter = 0
        val totalMovies = orderedKeys.count { nodesByKey.getValue(it).format == AnimeFormat.MOVIE }

        return orderedKeys.map { key ->
            val rel = nodesByKey.getValue(key)
            val label = if (rel.format == AnimeFormat.MOVIE) {
                movieCounter++
                if (totalMovies > 1) "Movie $movieCounter" else "Movie"
            } else {
                seriesCounter++
                "Season $seriesCounter"
            }
            SeasonGraphNode(
                animeId = rel.id,
                title = rel.title,
                seasonLabel = label,
                format = rel.format,
                year = rel.year,
                episodeCount = rel.episodeCount,
                poster = rel.poster,
                isCurrent = key == rootKey,
            )
        }
    }

    private fun topologicalChronologicalSort(
        nodesByKey: Map<String, AnimeRelation>,
        outgoingNext: Map<String, Set<String>>,
    ): List<String> {
        val inDegree = nodesByKey.keys.associateWithTo(LinkedHashMap()) { 0 }
        outgoingNext.forEach { (from, tos) ->
            if (from !in inDegree) return@forEach
            tos.forEach { to ->
                if (to in inDegree && to != from) {
                    inDegree[to] = (inDegree[to] ?: 0) + 1
                }
            }
        }

        val comparator = Comparator<String> { a, b ->
            val na = nodesByKey.getValue(a)
            val nb = nodesByKey.getValue(b)
            val yearCmp = (na.year ?: Int.MAX_VALUE).compareTo(nb.year ?: Int.MAX_VALUE)
            if (yearCmp != 0) yearCmp else na.title.compareTo(nb.title, ignoreCase = true)
        }

        val ready = PriorityQueue(comparator)
        inDegree.forEach { (key, deg) ->
            if (deg == 0) ready.add(key)
        }

        val result = ArrayList<String>(nodesByKey.size)
        val emitted = HashSet<String>(nodesByKey.size)

        while (result.size < nodesByKey.size) {
            val next = if (ready.isNotEmpty()) {
                ready.poll()
            } else {
                nodesByKey.keys
                    .filter { it !in emitted }
                    .minWithOrNull(comparator)
            } ?: break

            if (!emitted.add(next)) continue
            result += next

            outgoingNext[next].orEmpty().forEach { neighbor ->
                if (neighbor !in emitted) {
                    val updated = ((inDegree[neighbor] ?: 0) - 1).coerceAtLeast(0)
                    inDegree[neighbor] = updated
                    if (updated == 0) ready.add(neighbor)
                }
            }
        }
        return result
    }

    private fun normalizeKey(id: String, anilistId: Int? = null): String {
        val trimmed = id.trim()
        val parsedAl = anilistId ?: trimmed.removePrefix("anilist:").toIntOrNull()
        return if (parsedAl != null) "anilist:$parsedAl" else trimmed.lowercase(Locale.ROOT)
    }
}
