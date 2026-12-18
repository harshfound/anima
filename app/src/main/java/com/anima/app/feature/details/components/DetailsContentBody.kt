package com.anima.app.feature.details.components

import android.content.Context
import android.content.Intent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.anima.app.core.designsystem.components.EpisodeRowShimmer
import com.anima.app.core.designsystem.components.PosterCard
import com.anima.app.core.designsystem.theme.AnimaColors
import com.anima.app.core.model.AnimeMeta
import com.anima.app.core.model.AnimeStatus
import com.anima.app.core.model.MergedEpisode
import com.anima.app.feature.details.state.DetailsCallbacks
import com.anima.app.feature.details.state.DetailsSeasonMapper
import com.anima.app.feature.details.state.DetailsTab
import com.anima.app.feature.details.state.DetailsUiState
import com.anima.app.feature.details.state.EPISODE_PAGE_SIZE

@Composable
internal fun DetailsContentBody(
    animeId: String,
    detail: AnimeMeta,
    state: DetailsUiState,
    listState: LazyListState,
    navBarBottom: Dp,
    primaryEpisodeNumber: Int,
    hasWatchHistory: Boolean,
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
    callbacks: DetailsCallbacks,
    onHeroHeightMeasured: (Int) -> Unit,
    onPrimaryPlayClick: () -> Unit,
    onSelectTab: (DetailsTab) -> Unit,
    onOpenTrailer: (String) -> Unit,
    onOpenMoreDetails: () -> Unit,
    onOpenSeasonPicker: () -> Unit,
    onDismissSortMenu: () -> Unit,
    onOpenSortMenu: () -> Unit,
    onSelectSortOrder: (Boolean) -> Unit,
    onToggleGridMode: () -> Unit,
    onEnsureNotificationPermission: () -> Unit,
) {
    val allEpisodes = state.episodes
    val pagedEpisodes = remember(rangeChunks, safeRangeIndex, sortDescending, allEpisodes) {
        val base = rangeChunks.getOrElse(safeRangeIndex) { allEpisodes }
        if (sortDescending) base.asReversed() else base
    }
    val mainSeasons = remember(state.seasonChips) { state.seasonChips.filter { it.isMainSeason } }
    val hasExtraSeasonsSheet = remember(state.seasonChips, rangeChunks, mainSeasons) {
        state.seasonChips.any { !it.isMainSeason } || rangeChunks.size > 1 || mainSeasons.size > 2
    }
    val currentSeasonChip = remember(state.seasonChips) { state.seasonChips.firstOrNull { it.isCurrent } }
    val activeRangeLabel = remember(rangeChunks, safeRangeIndex, state.episodeRanges) {
        formatRangePillLabel(state, rangeChunks, safeRangeIndex)
    }
    val gridRows = remember(pagedEpisodes) { pagedEpisodes.chunked(5) }
    val recRows = remember(detail.recommendations) { detail.recommendations.chunked(3) }
    val playbackAnimeId = state.activePlaybackAnimeId
    val canonicalTitle = remember(state.displayTopBarTitle, detail.displayTitle) {
        state.displayTopBarTitle ?: detail.displayTitle
    }
    val shareUrl = remember(detail.siteUrl, detail.ids.anilist) {
        detail.siteUrl ?: "https://anilist.co/anime/${detail.ids.anilist ?: ""}"
    }
    val fallbackThumb = detail.banner ?: detail.poster
    val upcomingBannerData = remember(state.activeSeasonDetail, detail) {
        val activeSeasonMeta = state.activeSeasonDetail ?: detail
        activeSeasonMeta.nextAiring
            ?.takeIf { activeSeasonMeta.status == AnimeStatus.RELEASING && it.timeUntilAiringSeconds > 0L }
            ?.let { it.episode to DetailsSeasonMapper.formatAiringEta(it.timeUntilAiringSeconds) }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = navBarBottom + 96.dp),
    ) {
        item(key = "hero_editorial", contentType = "hero") {
            DetailsCinemaHero(
                detail = detail, activeSeasonDetail = state.activeSeasonDetail,
                franchiseTitle = state.displayTopBarTitle,
                activeSeasonShortLabel = if (mainSeasons.size > 1) currentSeasonChip?.shortSeasonLabel else null,
                primaryEpisodeNumber = primaryEpisodeNumber, hasWatchHistory = hasWatchHistory,
                backgroundMode = state.backgroundMode, atmosphericTint = atmosphericTint,
                backdropParallaxProvider = backdropParallaxProvider,
                isSaved = state.watchlistStatus != null, savedLabel = state.watchlistStatus?.label,
                isSynopsisExpanded = state.isSynopsisExpanded,
                onHeroHeightMeasured = onHeroHeightMeasured, onPlayClick = onPrimaryPlayClick,
                onToggleSynopsis = callbacks.onToggleSynopsis, onLibraryClick = callbacks.onToggleWatchlist,
                onLibraryLongClick = { callbacks.onSetWatchlistPickerVisible(true) },
                onMoreInfoClick = onOpenMoreDetails,
                onShareClick = { sharePlainText(context, "Share Anime", "$canonicalTitle\n$shareUrl", canonicalTitle) },
                onTrailerClick = detail.trailer?.url?.let { url -> { onOpenTrailer(url) } },
            )
        }

        item(key = "underline_tabs", contentType = "tabs") {
            UnderlineTabBar(activeTab = currentTab, hasRecommendations = hasRecommendations, onSelectTab = onSelectTab)
        }

        when (currentTab) {
            DetailsTab.EPISODES -> {
                item(key = "season_and_controls", contentType = "controls") {
                    EpisodeHeaderControls(
                        episodeCount = allEpisodes.size, activeRangeLabel = activeRangeLabel,
                        mainSeasons = mainSeasons, hasExtraSeasonsSheet = hasExtraSeasonsSheet,
                        sortDescending = sortDescending, compactGridMode = compactGridMode, showSortMenu = showSortMenu,
                        onSelectSeason = callbacks.onSelectSeason, onOpenSeasonPicker = onOpenSeasonPicker,
                        onDismissSortMenu = onDismissSortMenu, onOpenSortMenu = onOpenSortMenu,
                        onSelectSortOrder = onSelectSortOrder, onToggleGridMode = onToggleGridMode,
                        onRefreshEpisodes = { onDismissSortMenu(); callbacks.onRefreshEpisodes() },
                    )
                }

                if (upcomingBannerData != null && !state.isLoadingEpisodes && !state.isSwitchingSeason) {
                    item(key = "upcoming_airing_${state.activeSeasonId}", contentType = "airing_schedule") {
                        EpisodeAiringBanner(
                            titleText = "Episode ${upcomingBannerData.first} Airing Soon",
                            etaText = upcomingBannerData.second,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                        )
                    }
                }

                if (state.isLoadingEpisodes || state.isSwitchingSeason) {
                    items(5, key = { "ep_shimmer_$it" }, contentType = { "episode_shimmer" }) {
                        EpisodeRowShimmer(modifier = Modifier.animateItem(fadeInSpec = tween(180), fadeOutSpec = tween(140)))
                    }
                } else if (pagedEpisodes.isEmpty()) {
                    item(key = "episodes_empty", contentType = "empty") {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 20.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("No episodes available yet", style = MaterialTheme.typography.bodyMedium, color = AnimaColors.TextSecondary)
                            TextButton(onClick = callbacks.onRefreshEpisodes, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) {
                                Text("Retry", color = AnimaColors.PrimaryAccent)
                            }
                        }
                    }
                } else if (compactGridMode) {
                    items(gridRows, key = { "grid_${playbackAnimeId}_${it.firstOrNull()?.number ?: 0}" }, contentType = { "episode_grid_row" }) { row ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .animateItem(fadeInSpec = tween(200), fadeOutSpec = tween(140), placementSpec = spring(stiffness = Spring.StiffnessMediumLow))
                                .padding(horizontal = 16.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            row.forEach { ep ->
                                CompactEpisodeTile(
                                    episode = ep,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        if (!ep.isReleased) callbacks.onEpisodeDownloadClick(ep)
                                        else callbacks.onPlayEpisode(playbackAnimeId, ep.number, ep.id, state.preferredCategory, ep.watchPositionMs.takeIf { it > 0L }, false, false)
                                    },
                                )
                            }
                            repeat((5 - row.size).coerceAtLeast(0)) { Spacer(modifier = Modifier.weight(1f)) }
                        }
                    }
                } else {
                    items(pagedEpisodes, key = { "ep_${playbackAnimeId}_${it.number}_${it.id}" }, contentType = { "episode_row" }) { ep ->
                        CardlessEpisodeRow(
                            episode = ep, fallbackThumbnail = fallbackThumb, download = state.downloadsByEpisode[ep.number],
                            modifier = Modifier.animateItem(fadeInSpec = tween(220), fadeOutSpec = tween(140), placementSpec = spring(stiffness = Spring.StiffnessMediumLow)),
                            onPlayClick = {
                                if (!ep.isReleased) callbacks.onEpisodeDownloadClick(ep)
                                else callbacks.onPlayEpisode(playbackAnimeId, ep.number, ep.id, state.preferredCategory, ep.watchPositionMs.takeIf { it > 0L }, false, false)
                            },
                            onDownloadClick = { onEnsureNotificationPermission(); callbacks.onEpisodeDownloadClick(ep) },
                            onDeleteDownload = { callbacks.onDeleteEpisodeDownload(ep.number) },
                            onMarkWatchedToggle = { callbacks.onToggleEpisodeWatched(ep) },
                            onMarkPreviousWatched = { callbacks.onMarkPreviousWatched(ep) },
                            onPlayWithSpecificServer = {
                                callbacks.onPlayEpisode(playbackAnimeId, ep.number, ep.id, state.preferredCategory, ep.watchPositionMs.takeIf { it > 0L }, true, true)
                            },
                            onPlayFromStart = {
                                callbacks.onPlayEpisode(playbackAnimeId, ep.number, ep.id, state.preferredCategory, null, false, false)
                            },
                            onShareEpisode = {
                                sharePlainText(context, "Share Episode", "$canonicalTitle · Episode ${ep.number}: ${ep.displayTitle}\n$shareUrl")
                            },
                        )
                    }
                }

                detail.trailer?.takeIf { it.url.isNotBlank() }?.let { trailer ->
                    item(key = "trailer_spotlight", contentType = "trailer") {
                        Spacer(modifier = Modifier.height(16.dp))
                        DetailsTrailerCard(canonicalTitle, trailer, fallbackThumb) { onOpenTrailer(trailer.url) }
                    }
                }
                if (detail.characters.isNotEmpty()) {
                    item(key = "cast_rail", contentType = "cast") {
                        Spacer(modifier = Modifier.height(18.dp))
                        DetailsCastRail(characters = detail.characters)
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
                                anime = rec, width = null, sharedElementPrefix = "details_$animeId",
                                onClick = { callbacks.onNavigateToDetails(rec.id) }, modifier = Modifier.weight(1f),
                            )
                        }
                        if (row.size < 3) repeat(3 - row.size) { Spacer(modifier = Modifier.weight(1f)) }
                    }
                }
                if (detail.characters.isNotEmpty()) {
                    item(key = "cast_rail_rec", contentType = "cast") {
                        Spacer(modifier = Modifier.height(14.dp))
                        DetailsCastRail(characters = detail.characters)
                    }
                }
            }
        }
    }
}

private fun formatRangePillLabel(state: DetailsUiState, rangeChunks: List<List<MergedEpisode>>, safeRangeIndex: Int): String? {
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
