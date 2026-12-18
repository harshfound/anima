package com.anima.app.feature.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.anima.app.core.data.ContinueWatchingItem
import com.anima.app.core.designsystem.components.ContinueWatchingCard
import com.anima.app.core.designsystem.components.HeroSpotlightShimmer
import com.anima.app.core.designsystem.components.MonochromePill
import com.anima.app.core.designsystem.components.PillTone
import com.anima.app.core.designsystem.components.PosterCard
import com.anima.app.core.designsystem.components.PosterCardShimmer
import com.anima.app.core.designsystem.components.SectionHeader
import com.anima.app.core.designsystem.theme.AnimaColors
import com.anima.app.core.model.AnimeCard

@Composable
internal fun ContinueWatchingRail(
    items: List<ContinueWatchingItem>,
    onEntryClick: (ContinueWatchingItem) -> Unit,
    onEntryLongClick: (ContinueWatchingItem) -> Unit,
) {
    Column {
        SectionHeader(
            title = "Continue Watching",
            subtitle = if (items.size > 1) "${items.size} in your queue" else null,
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(
                items = items,
                key = { "${it.primaryId}_${it.targetEpisodeNumber}_${it.isUpNext}" },
                contentType = { "continue_watching_card" },
            ) { item ->
                ContinueWatchingCard(
                    item = item,
                    onClick = { onEntryClick(item) },
                    onLongClick = { onEntryLongClick(item) },
                    modifier = Modifier.animateItem(),
                )
            }
        }
    }
}

@Composable
internal fun AnimePosterRail(
    title: String,
    prefix: String,
    items: List<AnimeCard>,
    savedAnimeIds: Set<String>,
    showRankBadges: Boolean = false,
    onSeeAllClick: (() -> Unit)? = null,
    onAnimeClick: (AnimeCard) -> Unit,
    onAnimeLongClick: (AnimeCard) -> Unit,
) {
    Column {
        SectionHeader(
            title = title,
            actionLabel = if (onSeeAllClick != null) "See All" else null,
            onActionClick = onSeeAllClick,
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            itemsIndexed(
                items = items,
                key = { _, anime -> "${prefix}_${anime.id}" },
                contentType = { _, _ -> "poster_card" },
            ) { index, anime ->
                PosterCard(
                    anime = anime,
                    sharedElementPrefix = prefix,
                    rankNumber = if (showRankBadges && index < 10) index + 1 else null,
                    isSaved = anime.id in savedAnimeIds,
                    onClick = { onAnimeClick(anime) },
                    onLongClick = { onAnimeLongClick(anime) },
                )
            }
        }
    }
}

/**
 * Renders only Hero + Discovery row skeletons on initial load (never Continue Watching shimmer
 * on cold/first launch when watch history is empty).
 */
internal fun LazyListScope.homeLoadingSkeletonItems(
    continueWatching: List<ContinueWatchingItem> = emptyList(),
    onContinueWatchingClick: (ContinueWatchingItem) -> Unit = {},
    onContinueWatchingLongClick: (ContinueWatchingItem) -> Unit = {},
) {
    item(key = "hero_shimmer", contentType = "hero") {
        HeroSpotlightShimmer()
    }
    if (continueWatching.isNotEmpty()) {
        item(key = "continue_watching", contentType = "continue_watching") {
            ContinueWatchingRail(
                items = continueWatching,
                onEntryClick = onContinueWatchingClick,
                onEntryLongClick = onContinueWatchingLongClick,
            )
        }
    }
    items(3, key = { "rail_s_$it" }, contentType = { "rail" }) { railIdx ->
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionHeader(
                title = when (railIdx) {
                    0 -> "Trending Now"
                    1 -> "Popular This Season"
                    else -> "Top Rated"
                },
            )
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                userScrollEnabled = false,
            ) {
                items(5, key = { "p_s_${railIdx}_$it" }, contentType = { "poster_shimmer" }) {
                    PosterCardShimmer()
                }
            }
        }
    }
}

@Composable
internal fun HomeErrorBanner(
    message: String,
    onRetry: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(horizontal = 24.dp, vertical = 80.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodyLarge,
                color = AnimaColors.TextSecondary,
            )
            MonochromePill(text = "Retry", tone = PillTone.Selected, onClick = onRetry)
        }
    }
}
