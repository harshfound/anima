package com.anima.app.feature.player.portrait

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anima.app.core.data.MergedEpisode
import com.anima.app.feature.player.state.PlayerUiState

private val PortraitCanvasBg = Color(0xFF000000)

@Composable
internal fun PlayerPortraitFeed(
    uiState: PlayerUiState,
    onOpenServers: () -> Unit,
    onQuickToggleCategory: () -> Unit,
    onOpenAudioSubs: () -> Unit,
    onDownloadClick: () -> Unit,
    onToggleBookmark: () -> Unit,
    onOpenExternalPlayer: () -> Unit,
    onShareClick: () -> Unit,
    onToggleAutoNext: () -> Unit,
    onSelectRange: (Int) -> Unit,
    onSelectEpisode: (MergedEpisode) -> Unit,
    onSwitchRelatedAnime: (String) -> Unit,
    onNavigateToExtensions: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val activeRange = uiState.episodeRanges.getOrNull(uiState.selectedEpisodeRangeIndex)
    val visibleEpisodes = remember(uiState.episodes, activeRange) {
        if (activeRange == null) uiState.episodes
        else uiState.episodes.filter { it.number in activeRange.startEpisode..activeRange.endEpisode }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(PortraitCanvasBg)
            .navigationBarsPadding(),
        contentPadding = PaddingValues(bottom = 24.dp),
    ) {
        item(key = "header_title", contentType = "header") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(top = 14.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = uiState.animeTitle.ifBlank { "Loading…" },
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = 20.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = (-0.3).sp,
                    ),
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val subLine = buildString {
                    append("Episode ${uiState.episodeNumber}")
                    if (!uiState.episodeTitle.isNullOrBlank()) append(" · ").append(uiState.episodeTitle)
                }
                Text(
                    text = subLine,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                    color = Color.White.copy(alpha = 0.62f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        item(key = "active_source_bar", contentType = "source_bar") {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(top = 12.dp),
            ) {
                ActiveSourceBar(
                    uiState = uiState,
                    onClick = onOpenServers,
                    onNavigateToExtensions = onNavigateToExtensions,
                )
            }
        }

        item(key = "action_strip", contentType = "actions") {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
            ) {
                PortraitActionStrip(
                    uiState = uiState,
                    onQuickToggleCategory = onQuickToggleCategory,
                    onOpenAudioSubs = onOpenAudioSubs,
                    onDownloadClick = onDownloadClick,
                    onToggleBookmark = onToggleBookmark,
                    onToggleAutoNext = onToggleAutoNext,
                    onShareClick = onShareClick,
                )
            }
        }

        if (uiState.shouldShowWatchOrderFeed) {
            item(key = "watch_order_hdr", contentType = "section_hdr") {
                Text(
                    text = "Watch Order & Related",
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 16.dp).padding(top = 20.dp, bottom = 8.dp),
                )
            }
            items(uiState.watchOrderItems, key = { "wo_${it.animeId}" }, contentType = { "watch_order_card" }) { item ->
                Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                    WatchOrderCardRow(item = item, onClick = { onSwitchRelatedAnime(item.animeId) })
                }
            }
        } else {
            item(key = "episodes_hdr", contentType = "section_hdr") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(top = 20.dp),
                ) {
                    EpisodesHeaderRow(
                        uiState = uiState,
                        onSwitchSeason = onSwitchRelatedAnime,
                    )
                }
            }

            if (uiState.episodeRanges.size > 1) {
                item(key = "ep_ranges", contentType = "ranges") {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                        modifier = Modifier.padding(top = 10.dp),
                    ) {
                        items(uiState.episodeRanges.indices.toList(), key = { it }) { idx ->
                            val r = uiState.episodeRanges[idx]
                            val selected = idx == uiState.selectedEpisodeRangeIndex
                            Column(
                                modifier = Modifier
                                    .clickable(role = Role.Tab) { onSelectRange(idx) }
                                    .padding(vertical = 6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Text(
                                    text = r.label,
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontSize = 13.sp,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                        fontFeatureSettings = "tnum",
                                    ),
                                    color = if (selected) Color.White else Color.White.copy(alpha = 0.50f),
                                )
                                Spacer(Modifier.height(6.dp))
                                Box(
                                    modifier = Modifier
                                        .width(24.dp)
                                        .height(2.dp)
                                        .background(if (selected) Color.White else Color.Transparent),
                                )
                            }
                        }
                    }
                }
            }

            item(key = "ep_top_spacer", contentType = "spacer") {
                Spacer(Modifier.height(8.dp))
            }

            if (uiState.isLoading && visibleEpisodes.isEmpty()) {
                items(5, key = { "ep_shimmer_$it" }) {
                    PortraitEpisodeShimmerRow()
                }
            } else {
                items(visibleEpisodes, key = { "p_ep_${it.number}_${it.id.orEmpty()}" }, contentType = { "episode_row" }) { ep ->
                    PortraitEpisodeRow(
                        episode = ep,
                        fallbackThumb = uiState.posterUrl,
                        isPlaying = ep.number == uiState.episodeNumber,
                        onClick = { onSelectEpisode(ep) },
                    )
                }
            }
        }
    }
}

@Composable
private fun PortraitEpisodeShimmerRow() {
    val transition = rememberInfiniteTransition(label = "ep_shimmer")
    val shift by transition.animateFloat(
        initialValue = 0f,
        targetValue = 600f,
        animationSpec = infiniteRepeatable(tween(1100, easing = FastOutSlowInEasing), RepeatMode.Restart),
        label = "ep_shimmer_x",
    )
    val brush = Brush.linearGradient(
        colors = listOf(Color(0xFF141414), Color(0xFF1E1E1E), Color(0xFF141414)),
        start = Offset(shift - 300f, 0f),
        end = Offset(shift, 0f),
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .width(136.dp)
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(8.dp))
                .background(brush),
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.82f)
                    .height(14.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(brush),
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.36f)
                    .height(11.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(brush),
            )
        }
    }
}
