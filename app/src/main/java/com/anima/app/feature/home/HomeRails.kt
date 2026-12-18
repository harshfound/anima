package com.anima.app.feature.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anima.app.R
import com.anima.app.core.data.ContinueWatchingItem
import com.anima.app.core.designsystem.components.AnimaAsyncImage
import com.anima.app.core.designsystem.components.HeroSpotlightShimmer
import com.anima.app.core.designsystem.components.PosterCardShimmer
import com.anima.app.core.designsystem.theme.AnimaColors
import com.anima.app.core.designsystem.theme.animaCombinedPressScale
import com.anima.app.core.model.AnimeCard
import com.anima.app.core.model.AnimeFormat
import com.anima.app.core.model.AnimeStatus
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Home-local cards. The shared design-system cards each own a haze blur
 * surface, which makes every rail scroll re-record blur on low-end GPUs.
 * These use solid scrims instead; blur stays on hero + nav only.
 * (Shared PosterCard/ContinueWatchingCard still need the same treatment
 * for Explore/Library/Details — out of home scope, flagged in report.)
 */

@Composable
internal fun HomeSectionHeader(
    title: String,
    subtitle: String? = null,
    actionLabel: String? = null,
    onActionClick: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f, fill = false)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge.copy(
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.3).sp,
                ),
                color = AnimaColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = AnimaColors.TextSecondary,
                    maxLines = 1,
                )
            }
        }
        if (actionLabel != null && onActionClick != null) {
            Box(
                modifier = Modifier
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .clip(CircleShape)
                    .clickable(role = Role.Button, onClick = onActionClick)
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = actionLabel,
                    style = MaterialTheme.typography.labelLarge,
                    color = AnimaColors.TextSecondary,
                )
            }
        }
    }
}

@Composable
internal fun ContinueWatchingRail(
    items: List<ContinueWatchingItem>,
    onEntryClick: (ContinueWatchingItem) -> Unit,
    onEntryLongClick: (ContinueWatchingItem) -> Unit,
) {
    Column {
        HomeSectionHeader(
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
                HomeContinueWatchingCard(
                    item = item,
                    onClick = { onEntryClick(item) },
                    onMenuClick = { onEntryLongClick(item) },
                    modifier = Modifier.animateItem(),
                )
            }
        }
    }
}

@Composable
private fun HomeContinueWatchingCard(
    item: ContinueWatchingItem,
    onClick: () -> Unit,
    onMenuClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(14.dp)
    val badgeText = remember(item) {
        when {
            item.isUpNext -> "UP NEXT · EP ${item.targetEpisodeNumber}"
            item.entry.durationMs > item.entry.positionMs && item.entry.durationMs > 0L -> {
                val minsLeft = ((item.entry.durationMs - item.entry.positionMs) / 60_000L)
                    .coerceAtLeast(1L)
                val hours = minsLeft / 60L
                val mins = minsLeft % 60L
                if (hours > 0L) "${hours}h ${mins}m left" else "${minsLeft}m left"
            }
            item.progressFraction > 0f ->
                "${(item.progressFraction * 100f).roundToInt().coerceIn(1, 99)}% watched"
            else -> item.category.uppercase()
        }
    }
    Column(modifier = modifier.width(260.dp)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(shape)
                .background(AnimaColors.SurfaceLow)
                .border(0.75.dp, AnimaColors.HairlineBorderStrong, shape)
                .animaCombinedPressScale(
                    pressedScale = 0.97f,
                    onLongClick = onMenuClick,
                    onClick = onClick,
                ),
        ) {
            AnimaAsyncImage(
                url = item.artworkUrl,
                contentDescription = item.title,
                alignment = if (item.isLandscapeArtwork) Alignment.Center else Alignment.TopCenter,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(64.dp)
                    .background(
                        Brush.verticalGradient(
                            0.0f to Color.Transparent,
                            1.0f to Color.Black.copy(alpha = 0.72f),
                        ),
                    ),
            )
            // Solid scrim badge, no blur.
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(10.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.72f))
                    .padding(horizontal = 9.dp, vertical = 4.dp),
            ) {
                Text(
                    text = badgeText,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        fontFeatureSettings = "tnum",
                    ),
                    color = Color.White,
                    maxLines = 1,
                )
            }
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.55f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_play),
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(16.dp),
                )
            }
            if (item.progressFraction > 0f) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(Color.White.copy(alpha = 0.25f)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(item.progressFraction.coerceIn(0f, 1f))
                            .fillMaxHeight()
                            .background(AnimaColors.PrimaryAccent),
                    )
                }
            }
            // Visible menu affordance: long-press alone is undiscoverable
            // and has no TalkBack equivalent.
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable(role = Role.Button, onClick = onMenuClick),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.60f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_more_vert),
                        contentDescription = "Options for ${item.title}",
                        tint = Color.White,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = item.title,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = AnimaColors.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = "Episode ${item.targetEpisodeNumber} · ${item.category.uppercase()}",
            style = MaterialTheme.typography.bodySmall,
            color = AnimaColors.TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun AnimePosterRail(
    title: String,
    prefix: String,
    items: List<AnimeCard>,
    savedAnimeIds: Set<String>,
    showRankBadges: Boolean = false,
    showScoreBadges: Boolean = false,
    onSeeAllClick: (() -> Unit)? = null,
    onAnimeClick: (AnimeCard) -> Unit,
    onAnimeLongClick: (AnimeCard) -> Unit,
) {
    Column {
        HomeSectionHeader(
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
                HomePosterCard(
                    anime = anime,
                    rankNumber = if (showRankBadges && index < 10) index + 1 else null,
                    showScore = showScoreBadges,
                    isSaved = anime.id in savedAnimeIds,
                    onClick = { onAnimeClick(anime) },
                    onLongClick = { onAnimeLongClick(anime) },
                )
            }
        }
    }
}

@Composable
private fun HomePosterCard(
    anime: AnimeCard,
    rankNumber: Int?,
    showScore: Boolean,
    isSaved: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val shape = RoundedCornerShape(12.dp)
    val scoreText = remember(anime.score, showScore) {
        if (!showScore) {
            null
        } else {
            anime.score?.let { score ->
                val normalized = if (score > 10.0) score / 10.0 else score
                if (normalized > 0.0) String.format(Locale.US, "%.1f", normalized) else null
            }
        }
    }
    // One badge max per poster: rank wins, then score (Top Rated only),
    // then airing. Saved state is a separate solid check.
    val badgeText = when {
        rankNumber != null -> "#$rankNumber"
        scoreText != null -> "★ $scoreText"
        anime.status == AnimeStatus.RELEASING -> "AIRING"
        anime.status == AnimeStatus.NOT_YET_RELEASED -> "SOON"
        else -> null
    }
    Column(
        modifier = Modifier
            .width(124.dp)
            .animaCombinedPressScale(
                pressedScale = 0.96f,
                onLongClick = onLongClick,
                onClick = onClick,
            ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(shape)
                .background(AnimaColors.SurfaceLow)
                .border(0.75.dp, AnimaColors.HairlineBorderStrong, shape),
        ) {
            AnimaAsyncImage(
                url = anime.poster ?: anime.banner,
                contentDescription = anime.displayTitle,
                enableCrossfade = true,
                modifier = Modifier.fillMaxSize(),
            )
            if (badgeText != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(8.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.72f))
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                ) {
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            fontFeatureSettings = "tnum",
                        ),
                        color = if (badgeText == "AIRING") AnimaColors.SemanticAiring else Color.White,
                        maxLines = 1,
                    )
                }
            }
            if (isSaved) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.72f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_check),
                        contentDescription = "In Library",
                        tint = Color.White,
                        modifier = Modifier.size(13.dp),
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(7.dp))
        Text(
            text = anime.displayTitle,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = AnimaColors.TextPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        val meta = listOfNotNull(
            anime.year?.toString(),
            when (anime.format) {
                AnimeFormat.MOVIE -> "Movie"
                AnimeFormat.OVA -> "OVA"
                AnimeFormat.ONA -> "ONA"
                else -> anime.genres.firstOrNull()
            },
            if (anime.hasDub) "DUB" else null,
        ).joinToString(" · ")
        if (meta.isNotEmpty()) {
            Text(
                text = meta,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                color = AnimaColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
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
            HomeSectionHeader(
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
