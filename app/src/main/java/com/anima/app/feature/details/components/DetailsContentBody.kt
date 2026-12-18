package com.anima.app.feature.details.components

import android.content.Context
import android.content.Intent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.anima.app.core.data.MergedEpisode
import com.anima.app.core.designsystem.components.EpisodeRowShimmer
import com.anima.app.core.designsystem.components.PosterCard
import com.anima.app.core.designsystem.theme.AnimaColors
import com.anima.app.core.model.AnimeMeta
import com.anima.app.core.model.AnimeStatus
import com.anima.app.core.model.AudioCategory
import com.anima.app.feature.details.CardlessEpisodeRow
import com.anima.app.feature.details.CompactGridLegend
import com.anima.app.feature.details.DetailsCtaState
import com.anima.app.feature.details.formatAiringDateTime
import com.anima.app.feature.details.isSpoilerHidden
import com.anima.app.feature.details.spoilerClearThroughEpisode
import com.anima.app.feature.details.CompactEpisodeTile
import com.anima.app.feature.details.DetailsCastRail
import com.anima.app.feature.details.DetailsCinemaHero
import com.anima.app.feature.details.DetailsTab
import com.anima.app.feature.details.DetailsUiState
import com.anima.app.feature.details.EPISODE_PAGE_SIZE
import com.anima.app.feature.details.EpisodeHeaderControls
import com.anima.app.feature.details.UnderlineTabBar

@Composable
internal fun DetailsContentBody(
    animeId: String,
    detail: AnimeMeta,
    state: DetailsUiState,
    listState: LazyListState,
    navBarBottom: Dp,
    ctaState: DetailsCtaState,
    atmosphericTint: Color,
    currentTab: DetailsTab,
    hasRecommendations: Boolean,
    rangeChunks: List<List<MergedEpisode>>,
    safeRangeIndex: Int,
    sortDescending: Boolean,
    compactGridMode: Boolean,
    showSortMenu: Boolean,
    backdropParallaxProvider: () -> Float,
    context: Context,
    onHeroHeightMeasured: (Int) -> Unit,
    onHeroCtaBottomMeasured: (Int) -> Unit,
    onPrimaryPlayClick: () -> Unit,
    onUnreleasedEpisodeClick: (MergedEpisode) -> Unit,
    onSelectTab: (DetailsTab) -> Unit,
    onToggleSynopsis: () -> Unit,
    onToggleWatchlist: () -> Unit,
    onSetWatchlistPickerVisible: (Boolean) -> Unit,
    onOpenTrailer: (String) -> Unit,
    onOpenMoreDetails: () -> Unit,
    onSelectSeason: (String) -> Unit,
    onOpenSeasonPicker: () -> Unit,
    onDismissSortMenu: () -> Unit,
    onOpenSortMenu: () -> Unit,
    onSelectSortOrder: (Boolean) -> Unit,
    onToggleGridMode: () -> Unit,
    onRefreshEpisodes: () -> Unit,
    onDownloadAll: () -> Unit,
    onPlayEpisode: (
        animeId: String,
        episodeNumber: Int,
        episodeId: String?,
        category: AudioCategory,
        resumePositionMs: Long?,
        forceOnline: Boolean,
        openServersSheet: Boolean,
    ) -> Unit,
    onEpisodeDownloadClick: (MergedEpisode) -> Unit,
    onDeleteEpisodeDownload: (Int) -> Unit,
    onToggleEpisodeWatched: (MergedEpisode) -> Unit,
    onMarkPreviousWatched: (MergedEpisode) -> Unit,
    onNavigateToDetails: (String) -> Unit,
    onEnsureNotificationPermission: () -> Unit,
) {
    val allEpisodes = state.episodes
    val pagedEpisodes = remember(rangeChunks, safeRangeIndex, sortDescending, allEpisodes) {
        val base = rangeChunks.getOrElse(safeRangeIndex) { allEpisodes }
        if (sortDescending) base.asReversed() else base
    }
    val mainSeasons = remember(state.seasonChips) {
        state.seasonChips.filter { it.isMainSeason }
    }
    val hasExtraSeasonsSheet = remember(state.seasonChips, rangeChunks) {
        state.seasonChips.any { !it.isMainSeason } || rangeChunks.size > 1 || mainSeasons.size > 2
    }
    val currentSeasonChip = remember(state.seasonChips) {
        state.seasonChips.firstOrNull { it.isCurrent }
    }
    val activeRangeLabel = remember(rangeChunks, safeRangeIndex, state.episodeRanges) {
        formatRangePillLabel(state, rangeChunks, safeRangeIndex)
    }
    val gridRows = remember(pagedEpisodes) { pagedEpisodes.chunked(5) }
    val recRows = remember(detail.recommendations) { detail.recommendations.chunked(3) }
    val playbackAnimeId = state.activePlaybackAnimeId
    val canonicalTitle = state.displayTopBarTitle ?: detail.displayTitle
    val fallbackThumb = detail.banner ?: detail.poster
    val spoilerClearThrough = remember(allEpisodes, state.watchHistory) {
        spoilerClearThroughEpisode(allEpisodes, state.watchHistory)
    }
    var revealedSpoilers by remember(animeId, state.activeSeasonId) {
        mutableStateOf<Set<Int>>(emptySet())
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = navBarBottom + 96.dp),
    ) {
        item(key = "hero_editorial", contentType = "hero") {
            DetailsCinemaHero(
                detail = detail,
                activeSeasonDetail = state.activeSeasonDetail,
                franchiseTitle = state.displayTopBarTitle,
                activeSeasonShortLabel = if (mainSeasons.size > 1) currentSeasonChip?.shortSeasonLabel else null,
                ctaLabel = ctaState.label,
                ctaPlayable = ctaState.isPlayable,
                backgroundMode = state.backgroundMode,
                atmosphericTint = atmosphericTint,
                backdropParallaxProvider = backdropParallaxProvider,
                isSaved = state.watchlistStatus != null,
                savedLabel = state.watchlistStatus?.label,
                isSynopsisExpanded = state.isSynopsisExpanded,
                onHeroHeightMeasured = onHeroHeightMeasured,
                onHeroCtaBottomMeasured = onHeroCtaBottomMeasured,
                onPlayClick = onPrimaryPlayClick,
                onToggleSynopsis = onToggleSynopsis,
                onLibraryClick = onToggleWatchlist,
                onLibraryLongClick = { onSetWatchlistPickerVisible(true) },
                onMoreInfoClick = onOpenMoreDetails,
                onShareClick = {
                    val url = detail.siteUrl ?: "https://anilist.co/anime/${detail.ids.anilist ?: ""}"
                    sharePlainText(context, "Share Anime", "$canonicalTitle\n$url", canonicalTitle)
                },
                onTrailerClick = detail.trailer?.url?.let { url -> { onOpenTrailer(url) } },
            )
        }

        // Cast lives once, high on the page — not after a 50-row episode list.
        if (detail.characters.isNotEmpty()) {
            item(key = "cast_rail", contentType = "cast") {
                Spacer(modifier = Modifier.height(14.dp))
                DetailsCastRail(characters = detail.characters)
            }
        }

        item(key = "underline_tabs", contentType = "tabs") {
            UnderlineTabBar(activeTab = currentTab, hasRecommendations = hasRecommendations, onSelectTab = onSelectTab)
        }

        when (currentTab) {
            DetailsTab.EPISODES -> {
                item(key = "season_and_controls", contentType = "controls") {
                    EpisodeHeaderControls(
                        episodeCount = allEpisodes.size,
                        activeRangeLabel = activeRangeLabel,
                        mainSeasons = mainSeasons,
                        hasExtraSeasonsSheet = hasExtraSeasonsSheet,
                        sortDescending = sortDescending,
                        compactGridMode = compactGridMode,
                        showSortMenu = showSortMenu,
                        onSelectSeason = onSelectSeason,
                        onOpenSeasonPicker = onOpenSeasonPicker,
                        onDismissSortMenu = onDismissSortMenu,
                        onOpenSortMenu = onOpenSortMenu,
                        onSelectSortOrder = onSelectSortOrder,
                        onToggleGridMode = onToggleGridMode,
                        onRefreshEpisodes = onRefreshEpisodes,
                        onDownloadAll = { onEnsureNotificationPermission(); onDownloadAll() },
                    )
                }

                val activeSeasonMeta = state.activeSeasonDetail ?: detail
                val upcomingNext = activeSeasonMeta.nextAiring?.takeIf {
                    activeSeasonMeta.status == AnimeStatus.RELEASING && it.timeUntilAiringSeconds > 0L
                }
                if (upcomingNext != null && !state.isLoadingEpisodes && !state.isSwitchingSeason) {
                    item(key = "upcoming_airing_${state.activeSeasonId}", contentType = "airing_schedule") {
                        val days = upcomingNext.timeUntilAiringSeconds / 86_400L
                        val hours = (upcomingNext.timeUntilAiringSeconds % 86_400L) / 3_600L
                        val eta = if (days > 0) "${days}d ${hours}h" else "${hours.coerceAtLeast(1)}h"
                        val airingDateTime = formatAiringDateTime(upcomingNext.airingAtUnix)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(AnimaColors.SemanticAiring.copy(alpha = 0.11f))
                                .border(0.5.dp, AnimaColors.SemanticAiring.copy(alpha = 0.30f), RoundedCornerShape(12.dp))
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(AnimaColors.SemanticAiring),
                                )
                                Text(
                                    text = if (airingDateTime != null) {
                                        "Episode ${upcomingNext.episode} · $airingDateTime"
                                    } else {
                                        "Episode ${upcomingNext.episode} Airing Soon"
                                    },
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                    color = AnimaColors.TextPrimary,
                                )
                            }
                            Text(
                                text = "in $eta",
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontFeatureSettings = "tnum",
                                ),
                                color = AnimaColors.SemanticAiring,
                            )
                        }
                    }
                }

                if (state.isLoadingEpisodes || state.isSwitchingSeason) {
                    items(5, key = { "ep_shimmer_$it" }, contentType = { "episode_shimmer" }) {
                        EpisodeRowShimmer(
                            modifier = Modifier.animateItem(
                                fadeInSpec = tween(180),
                                fadeOutSpec = tween(140),
                            ),
                        )
                    }
                } else if (pagedEpisodes.isEmpty()) {
                    item(key = "episodes_empty", contentType = "empty") {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 20.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("No episodes available yet", style = MaterialTheme.typography.bodyMedium, color = AnimaColors.TextSecondary)
                            TextButton(onClick = onRefreshEpisodes, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) {
                                Text("Retry", color = AnimaColors.PrimaryAccent)
                            }
                        }
                    }
                } else if (compactGridMode) {
                    item(key = "compact_grid_legend", contentType = "legend") {
                        CompactGridLegend()
                    }
                    items(
                        items = gridRows,
                        key = { "grid_${playbackAnimeId}_${it.firstOrNull()?.number ?: 0}" },
                        contentType = { "episode_grid_row" },
                    ) { row ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .animateItem(
                                    fadeInSpec = tween(200),
                                    fadeOutSpec = tween(140),
                                    placementSpec = spring(stiffness = Spring.StiffnessMediumLow),
                                )
                                .padding(horizontal = 16.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            row.forEach { ep ->
                                CompactEpisodeTile(
                                    episode = ep,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        if (!ep.isReleased) onUnreleasedEpisodeClick(ep)
                                        else onPlayEpisode(playbackAnimeId, ep.number, ep.id, state.preferredCategory, ep.watchPositionMs.takeIf { it > 0L }, false, false)
                                    },
                                )
                            }
                            repeat((5 - row.size).coerceAtLeast(0)) { Spacer(modifier = Modifier.weight(1f)) }
                        }
                    }
                } else {
                    items(
                        items = pagedEpisodes,
                        key = { "ep_${playbackAnimeId}_${it.number}_${it.id}" },
                        contentType = { "episode_row" },
                    ) { ep ->
                        val spoilerHidden = isSpoilerHidden(ep, spoilerClearThrough, revealedSpoilers)
                        CardlessEpisodeRow(
                            episode = ep,
                            fallbackThumbnail = fallbackThumb,
                            download = state.visibleDownloadsByEpisode[ep.number],
                            spoilerHidden = spoilerHidden,
                            onRevealSpoiler = { revealedSpoilers = revealedSpoilers + ep.number },
                            modifier = Modifier.animateItem(
                                fadeInSpec = tween(220),
                                fadeOutSpec = tween(140),
                                placementSpec = spring(stiffness = Spring.StiffnessMediumLow),
                            ),
                            onPlayClick = {
                                if (!ep.isReleased) onUnreleasedEpisodeClick(ep)
                                else onPlayEpisode(playbackAnimeId, ep.number, ep.id, state.preferredCategory, ep.watchPositionMs.takeIf { it > 0L }, false, false)
                            },
                            onDownloadClick = { onEnsureNotificationPermission(); onEpisodeDownloadClick(ep) },
                            onDeleteDownload = { onDeleteEpisodeDownload(ep.number) },
                            onMarkWatchedToggle = { onToggleEpisodeWatched(ep) },
                            onMarkPreviousWatched = { onMarkPreviousWatched(ep) },
                            onPlayWithSpecificServer = {
                                onPlayEpisode(playbackAnimeId, ep.number, ep.id, state.preferredCategory, ep.watchPositionMs.takeIf { it > 0L }, true, true)
                            },
                            onPlayFromStart = {
                                onPlayEpisode(playbackAnimeId, ep.number, ep.id, state.preferredCategory, null, false, false)
                            },
                            onShareEpisode = {
                                val url = detail.siteUrl ?: "https://anilist.co/anime/${detail.ids.anilist ?: ""}"
                                val episodePart = if (spoilerHidden) {
                                    "Episode ${ep.number}"
                                } else {
                                    "Episode ${ep.number}: ${ep.displayTitle}"
                                }
                                sharePlainText(context, "Share Episode", "$canonicalTitle · $episodePart\n$url")
                            },
                        )
                    }
                }

            }

            DetailsTab.MORE_LIKE_THIS -> {
                items(recRows, key = { "rec_row_${it.firstOrNull()?.id ?: ""}" }, contentType = { "rec_grid_row" }) { row ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        row.forEach { rec ->
                            PosterCard(
                                anime = rec,
                                width = null,
                                sharedElementPrefix = "details_$animeId",
                                onClick = { onNavigateToDetails(rec.id) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        if (row.size < 3) {
                            repeat(3 - row.size) { Spacer(modifier = Modifier.weight(1f)) }
                        }
                    }
                }

            }
        }
    }
}

private fun formatRangePillLabel(
    state: DetailsUiState,
    rangeChunks: List<List<MergedEpisode>>,
    safeRangeIndex: Int,
): String? {
    if (rangeChunks.size <= 1) return null
    val rangeLabel = state.episodeRanges.getOrNull(safeRangeIndex)?.label ?: run {
        val chunk = rangeChunks[safeRangeIndex]
        val firstEp = chunk.firstOrNull()?.number ?: (safeRangeIndex * EPISODE_PAGE_SIZE + 1)
        val lastEp = chunk.lastOrNull()?.number ?: ((safeRangeIndex + 1) * EPISODE_PAGE_SIZE)
        "$firstEp–$lastEp"
    }
    return if (rangeLabel.contains('(')) rangeLabel else "Ep $rangeLabel"
}

private fun sharePlainText(context: Context, chooserTitle: String, text: String, subject: String? = null) {
    val sendIntent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        if (subject != null) putExtra(Intent.EXTRA_SUBJECT, subject)
        putExtra(Intent.EXTRA_TEXT, text)
    }
    runCatching { context.startActivity(Intent.createChooser(sendIntent, chooserTitle)) }
}
