package com.anima.app.feature.player.state

import com.anima.app.core.common.Formatters
import com.anima.app.core.data.AnimePlaybackPrefsEntity
import com.anima.app.core.data.SeasonGraphNode
import com.anima.app.core.model.AnimeMeta
import com.anima.app.core.model.ManifestAddon
import com.anima.app.core.model.MergedEpisode
import com.anima.app.core.model.PlayCategory
import com.anima.app.core.model.RelationType
import com.anima.app.core.model.StreamPresentation
import com.anima.app.core.model.StreamSource
import com.anima.app.core.model.SubtitleTrack
import com.anima.app.core.playback.StreamSelector
import java.util.Locale

internal data class StreamCategoryCounts(
    val subCount: Int,
    val dubCount: Int,
    val dualCount: Int,
    val hasHardsubInSub: Boolean,
)

internal object PlayerStreamHelper {
    private val watchOrderRelationTypes = setOf(
        RelationType.PREQUEL,
        RelationType.SEQUEL,
        RelationType.SIDE_STORY,
        RelationType.SPIN_OFF,
        RelationType.PARENT,
        RelationType.ALTERNATIVE,
    )

    fun applyCategoryAndSubFilter(
        sources: List<StreamSource>,
        category: PlayCategory,
        subFilterMode: SubFilterMode,
        preferredQuality: String,
        animePrefs: AnimePlaybackPrefsEntity?,
        addonPriorityById: Map<String, Int>,
    ): List<StreamSource> {
        val catFiltered = StreamSelector.filterByCategory(sources, category)
        val presFiltered = if (category == PlayCategory.SUB) {
            when (subFilterMode) {
                SubFilterMode.ALL -> catFiltered
                SubFilterMode.SOFTSUB_ONLY -> catFiltered.filter {
                    it.presentation == StreamPresentation.SOFTSUB ||
                        it.presentation == StreamPresentation.DUAL_AUDIO ||
                        it.presentation == StreamPresentation.MULTI_AUDIO
                }
                SubFilterMode.HARDSUB_ONLY -> catFiltered.filter {
                    it.presentation == StreamPresentation.HARDSUB
                }
            }
        } else {
            catFiltered
        }
        return StreamSelector.rankSources(
            sources = presFiltered,
            preferredQuality = preferredQuality,
            animePrefs = animePrefs,
            addonPriorityById = addonPriorityById,
        )
    }

    fun computeStreamCounts(sources: List<StreamSource>): StreamCategoryCounts {
        val subs = StreamSelector.deduplicateStreams(StreamSelector.filterByCategory(sources, PlayCategory.SUB))
        val dubs = StreamSelector.deduplicateStreams(StreamSelector.filterByCategory(sources, PlayCategory.DUB))
        val dual = StreamSelector.deduplicateStreams(sources).count {
            it.presentation == StreamPresentation.DUAL_AUDIO || it.presentation == StreamPresentation.MULTI_AUDIO
        }
        val hard = subs.any { it.presentation == StreamPresentation.HARDSUB }
        return StreamCategoryCounts(subs.size, dubs.size, dual, hard)
    }

    fun rebuildProviderGroups(
        addons: List<ManifestAddon>,
        streams: List<StreamSource>,
        activeStream: StreamSource?,
        subtitles: List<SubtitleTrack>,
        loadingAddonIds: Set<String>,
        resolveLogo: (String, ManifestAddon) -> String?,
    ): List<ProviderStreamGroup> {
        val groupedByAddon = streams.groupBy { it.addonId }
        val sortedAddons = addons.sortedBy { it.priority }
        val groups = mutableListOf<ProviderStreamGroup>()
        val activeKey = activeStream?.let { StreamSelector.streamIdentityKey(it) }

        for (addon in sortedAddons) {
            val addonStreams = groupedByAddon[addon.id].orEmpty()
            val isLoading = addon.id in loadingAddonIds
            if (addonStreams.isEmpty() && !isLoading) continue
            val cards = addonStreams.map { src ->
                ServerCardModel(
                    stream = src,
                    badges = StreamSelector.buildConsumerBadges(src, subtitles),
                    isSelected = activeKey != null && StreamSelector.streamIdentityKey(src) == activeKey,
                )
            }
            groups += ProviderStreamGroup(
                addonId = addon.id,
                addonName = addon.name,
                logoModel = resolveLogo(addon.id, addon),
                isLoading = isLoading,
                servers = cards,
            )
        }
        return groups
    }

    fun computeHasNextEpisode(
        episodes: List<MergedEpisode>,
        currentNumber: Int,
        totalEpisodes: Int?,
    ): Boolean = episodes.any { it.number > currentNumber } ||
        (totalEpisodes != null && currentNumber < totalEpisodes)

    fun buildEpisodeRanges(
        episodes: List<MergedEpisode>,
        chunkSize: Int = 50,
    ): List<EpisodeRangeTab> {
        if (episodes.isEmpty()) return emptyList()
        val distinctArcs = episodes
            .mapNotNull { it.seasonName?.trim()?.takeIf { n -> n.isNotEmpty() } }
            .distinct()
        if (distinctArcs.size > 1) {
            val arcTabs = mutableListOf<EpisodeRangeTab>()
            var currentArc: String? = null
            var startEp = 0
            var endEp = 0
            for (ep in episodes) {
                val arcName = ep.seasonName?.trim()?.takeIf { it.isNotEmpty() }
                    ?: ep.seasonNumber?.let { "Season $it" }
                    ?: "Episodes"
                if (arcName == currentArc) {
                    endEp = ep.number
                } else {
                    if (currentArc != null) {
                        val suffix = if (startEp == endEp) " ($startEp)" else " ($startEp–$endEp)"
                        val label = if (currentArc.endsWith(")")) currentArc else "$currentArc$suffix"
                        arcTabs.add(EpisodeRangeTab(label = label, startEpisode = startEp, endEpisode = endEp))
                    }
                    currentArc = arcName
                    startEp = ep.number
                    endEp = ep.number
                }
            }
            if (currentArc != null) {
                val suffix = if (startEp == endEp) " ($startEp)" else " ($startEp–$endEp)"
                val label = if (currentArc.endsWith(")")) currentArc else "$currentArc$suffix"
                arcTabs.add(EpisodeRangeTab(label = label, startEpisode = startEp, endEpisode = endEp))
            }
            return arcTabs
        }

        if (episodes.size <= chunkSize) return emptyList()
        val minEp = episodes.minOfOrNull { it.number } ?: 1
        val maxEp = episodes.maxOfOrNull { it.number } ?: episodes.size
        val ranges = mutableListOf<EpisodeRangeTab>()
        var start = minEp.coerceAtLeast(1)
        while (start <= maxEp) {
            val end = (start + chunkSize - 1).coerceAtMost(maxEp)
            if (episodes.any { it.number in start..end }) {
                ranges.add(EpisodeRangeTab(label = "$start–$end", startEpisode = start, endEpisode = end))
            }
            start = end + 1
        }
        return ranges
    }

    fun buildWatchOrderItems(
        meta: AnimeMeta,
        nodes: List<SeasonGraphNode>,
    ): Pair<List<WatchOrderItem>, List<WatchOrderItem>> {
        val seenIds = hashSetOf<String>()
        val seasonItems = nodes.map { node ->
            seenIds += node.animeId
            val metaLine = Formatters.formatMetaLine(node.year, node.format.name, node.episodeCount)
            WatchOrderItem(
                animeId = node.animeId,
                title = node.title,
                badge = if (node.isCurrent) "${node.seasonLabel} · Playing" else node.seasonLabel,
                metaLine = metaLine,
                posterUrl = node.poster,
                isCurrent = node.isCurrent,
            )
        }
        val relationItems = meta.relations
            .asSequence()
            .filter { it.relationType in watchOrderRelationTypes && seenIds.add(it.id) }
            .map { rel ->
                val badge = rel.relationType.name.lowercase(Locale.ROOT).replace('_', ' ')
                    .replaceFirstChar { c -> c.uppercase(Locale.ROOT) }
                WatchOrderItem(
                    animeId = rel.id,
                    title = rel.title,
                    badge = badge,
                    metaLine = Formatters.formatMetaLine(rel.year, rel.format.name, rel.episodeCount),
                    posterUrl = rel.poster,
                    isCurrent = false,
                )
            }
            .toList()
        val combinedOrder = (seasonItems + relationItems).filter { it.animeId.isNotBlank() }
        return seasonItems to combinedOrder
    }
}
