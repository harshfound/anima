package com.anima.app.feature.details.state

import com.anima.app.core.common.Formatters
import com.anima.app.core.data.SeasonGraphNode
import com.anima.app.core.data.WatchHistoryEntity
import com.anima.app.core.model.AnimeFormat
import com.anima.app.core.model.AnimeMeta
import com.anima.app.core.model.AudioCategory
import com.anima.app.core.model.CanonicalIds
import com.anima.app.core.model.MergedEpisode
import com.anima.app.core.model.RelationType
import java.util.Locale

internal object DetailsSeasonMapper {
    private val extraRelationTypes = setOf(
        RelationType.SIDE_STORY,
        RelationType.ALTERNATIVE,
        RelationType.PARENT,
        RelationType.SPIN_OFF,
    )

    private val franchiseSuffixRegex = Regex(
        """(?i)(?:\s*[:\-–]\s*(?:the\s+)?(?:final\s+)?(?:season|part|cour)\s*\d*|\s+(?:season|part|cour)\s*\d+|\s+\d+(?:st|nd|rd|th)\s+season|\s+(?:ii|iii|iv|v|vi))\s*$""",
    )

    fun cleanFranchiseTitle(rawTitle: String): String {
        var current = rawTitle.trim()
        repeat(2) {
            val stripped = franchiseSuffixRegex.replace(current, "").trim().trimEnd(':', '-', '–')
            if (stripped.length >= 2 && stripped != current) {
                current = stripped
            }
        }
        return current.ifBlank { rawTitle.trim() }
    }

    fun formatAiringEta(timeUntilAiringSeconds: Long): String {
        val days = timeUntilAiringSeconds / 86_400L
        val hours = (timeUntilAiringSeconds % 86_400L) / 3_600L
        return if (days > 0) "${days}d ${hours}h" else "${hours.coerceAtLeast(1)}h"
    }

    fun mapSeasonChainToChips(
        detail: AnimeMeta,
        chain: List<SeasonGraphNode>,
        activeSeasonId: String = detail.id,
    ): List<SeasonRelationChip> {
        val seen = HashSet<String>()
        val mainSeriesNodes = chain.filter { it.format != AnimeFormat.MOVIE }
        val mainSeriesLabels = LinkedHashMap<String, String>()
        mainSeriesNodes.forEachIndexed { idx, node ->
            mainSeriesLabels[node.animeId] = "Season ${idx + 1}"
        }

        val chainChips = chain.mapNotNull { node ->
            if (!seen.add(node.animeId)) return@mapNotNull null
            val isMainSeries = node.format != AnimeFormat.MOVIE
            val seasonBadge = mainSeriesLabels[node.animeId] ?: node.seasonLabel
            val isActive = node.animeId == activeSeasonId || (activeSeasonId.isBlank() && node.isCurrent)
            val metaLine = Formatters.formatMetaLine(
                year = node.year,
                formatLabel = node.format.name,
                episodeCount = node.episodeCount,
            )
            SeasonRelationChip(
                animeId = node.animeId,
                label = node.title,
                subtitle = metaLine ?: seasonBadge,
                isCurrent = isActive,
                poster = node.poster,
                relationBadge = if (isActive) "$seasonBadge · Current" else seasonBadge,
                shortSeasonLabel = seasonBadge,
                metaLine = metaLine,
                isMainSeason = isMainSeries,
                format = node.format,
                episodeCount = node.episodeCount,
                year = node.year,
            )
        }

        val sortedExtras = detail.relations
            .asSequence()
            .filter { it.relationType in extraRelationTypes && seen.add(it.id) }
            .map { rel ->
                val relLabel = if (rel.format == AnimeFormat.MOVIE) {
                    "Movie"
                } else {
                    rel.relationType.name.lowercase(Locale.ROOT).replace('_', ' ')
                        .replaceFirstChar { ch -> ch.uppercase(Locale.ROOT) }
                }
                val relMeta = Formatters.formatMetaLine(
                    year = rel.year,
                    formatLabel = rel.format.name,
                    episodeCount = rel.episodeCount,
                )
                SeasonRelationChip(
                    animeId = rel.id,
                    label = rel.title,
                    subtitle = relMeta ?: relLabel,
                    isCurrent = false,
                    poster = rel.poster,
                    relationBadge = relLabel,
                    shortSeasonLabel = relLabel,
                    metaLine = relMeta,
                    isMainSeason = false,
                    format = rel.format,
                    episodeCount = rel.episodeCount,
                    year = rel.year,
                )
            }
            .sortedWith(
                compareBy<SeasonRelationChip> { it.year ?: Int.MAX_VALUE }
                    .thenBy { it.label },
            )
            .toList()

        return chainChips + sortedExtras
    }

    fun buildWatchedHistoryEntry(
        primaryId: String,
        ids: CanonicalIds,
        detail: AnimeMeta,
        episodeNumber: Int,
        episode: MergedEpisode?,
        preferredCategory: AudioCategory,
        nowEpochMs: Long = System.currentTimeMillis(),
    ): WatchHistoryEntity {
        val durMs = (episode?.durationSeconds?.toLong() ?: 1440L) * 1000L
        return WatchHistoryEntity(
            primaryId = primaryId,
            anilistId = ids.anilist,
            malId = ids.mal,
            kitsuId = ids.kitsu,
            imdbId = ids.imdb,
            title = detail.displayTitle,
            posterUrl = episode?.thumbnail ?: detail.poster ?: detail.banner,
            episodeNumber = episodeNumber,
            episodeTitle = episode?.displayTitle,
            positionMs = durMs,
            durationMs = durMs,
            category = preferredCategory.name,
            completed = true,
            updatedAtEpochMs = nowEpochMs,
        )
    }
}
