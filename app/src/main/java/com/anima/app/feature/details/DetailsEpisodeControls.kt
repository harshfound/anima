package com.anima.app.feature.details

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import com.anima.app.core.data.MergedEpisode
import com.anima.app.core.designsystem.components.AnimaAsyncImage
import com.anima.app.core.designsystem.theme.AnimaColors
import com.anima.app.core.designsystem.theme.animaPressScale

@Composable
internal fun UnderlineTabBar(
    activeTab: DetailsTab,
    hasRecommendations: Boolean,
    onSelectTab: (DetailsTab) -> Unit,
) {
    val tabs = if (hasRecommendations) DetailsTab.entries else listOf(DetailsTab.EPISODES)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            tabs.forEach { tab ->
                val selected = tab == activeTab
                Column(
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .clickable(role = Role.Tab) { onSelectTab(tab) }
                        .padding(vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Bottom,
                ) {
                    Text(
                        text = tab.label,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        ),
                        color = if (selected) AnimaColors.TextPrimary else AnimaColors.TextMuted,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Box(
                        modifier = Modifier
                            .width(36.dp)
                            .height(2.5.dp)
                            .clip(CircleShape)
                            .background(if (selected) AnimaColors.PrimaryAccent else Color.Transparent),
                    )
                }
            }
        }
        HorizontalDivider(thickness = 0.5.dp, color = Color.White.copy(alpha = 0.08f))
    }
}

@Composable
internal fun EpisodeHeaderControls(
    episodeCount: Int,
    activeRangeLabel: String?,
    mainSeasons: List<SeasonRelationChip>,
    hasExtraSeasonsSheet: Boolean,
    sortDescending: Boolean,
    compactGridMode: Boolean,
    showSortMenu: Boolean,
    onSelectSeason: (String) -> Unit,
    onOpenSeasonPicker: () -> Unit,
    onOpenSortMenu: () -> Unit,
    onDismissSortMenu: () -> Unit,
    onSelectSortOrder: (Boolean) -> Unit,
    onToggleGridMode: () -> Unit,
    onRefreshEpisodes: () -> Unit,
    onDownloadAll: () -> Unit,
) {
    val hasSeasonPosters = remember(mainSeasons) { mainSeasons.any { !it.poster.isNullOrBlank() } }
    var usePosterCards by rememberSaveable { mutableStateOf(true) }
    val showPosterMode = hasSeasonPosters && usePosterCards

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(animationSpec = tween(220))
            .padding(top = 10.dp),
    ) {
        if (mainSeasons.size > 1) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Seasons",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = AnimaColors.TextPrimary,
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    if (hasSeasonPosters) {
                        Text(
                            text = if (showPosterMode) "Compact" else "Posters",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                            color = AnimaColors.TextSecondary,
                            modifier = Modifier
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { usePosterCards = !usePosterCards }
                                .padding(horizontal = 8.dp, vertical = 12.dp),
                        )
                    }
                    if (hasExtraSeasonsSheet) {
                        Row(
                            modifier = Modifier
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .clickable(onClick = onOpenSeasonPicker)
                                .padding(horizontal = 8.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = "All",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = AnimaColors.TextPrimary,
                            )
                            Icon(
                                painter = painterResource(R.drawable.ic_chevron_right),
                                contentDescription = "View all seasons and related",
                                tint = AnimaColors.TextSecondary,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    }
                }
            }

            Crossfade(
                targetState = showPosterMode,
                animationSpec = tween(220),
                label = "season_selector_mode",
            ) { cardsMode ->
                if (cardsMode) {
                    LazyRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp, bottom = 6.dp),
                        contentPadding = PaddingValues(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(mainSeasons, key = { "season_card_${it.animeId}" }) { season ->
                            SeasonPosterMiniCard(
                                season = season,
                                onClick = { if (!season.isCurrent) onSelectSeason(season.animeId) },
                            )
                        }
                    }
                } else {
                    LazyRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp, bottom = 6.dp),
                        contentPadding = PaddingValues(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(mainSeasons, key = { "season_pill_${it.animeId}" }) { season ->
                            val label = season.shortSeasonLabel ?: season.label
                            val epTag = season.episodeCount?.takeIf { it > 0 }?.let { " · $it" }.orEmpty()
                            val selected = season.isCurrent
                            Box(
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(if (selected) AnimaColors.PrimaryAccent else Color.White.copy(alpha = 0.08f))
                                    .animaPressScale(
                                        pressedScale = 0.95f,
                                        onClick = { if (!selected) onSelectSeason(season.animeId) },
                                    )
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "$label$epTag",
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    ),
                                    color = if (selected) AnimaColors.OnPrimary else AnimaColors.TextPrimary,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        }

        // Single Clean Episodes Ledger Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 12.dp, top = 4.dp, bottom = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = if (episodeCount == 1) "1 Episode" else "$episodeCount Episodes",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = AnimaColors.TextPrimary,
                )
                if (!activeRangeLabel.isNullOrBlank()) {
                    Row(
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color.White.copy(alpha = 0.09f))
                            .animaPressScale(pressedScale = 0.95f, onClick = onOpenSeasonPicker)
                            .padding(horizontal = 12.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Text(
                            text = activeRangeLabel,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                            color = AnimaColors.TextPrimary,
                        )
                        Icon(
                            painter = painterResource(R.drawable.ic_chevron_down),
                            contentDescription = "Select episode range",
                            tint = AnimaColors.TextSecondary,
                            modifier = Modifier.size(12.dp),
                        )
                    }
                } else if (mainSeasons.size <= 1 && hasExtraSeasonsSheet) {
                    Row(
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color.White.copy(alpha = 0.08f))
                            .animaPressScale(pressedScale = 0.95f, onClick = onOpenSeasonPicker)
                            .padding(start = 12.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = "Related",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                            color = AnimaColors.TextPrimary,
                        )
                        Icon(
                            painter = painterResource(R.drawable.ic_chevron_right),
                            contentDescription = "View related movies and specials",
                            tint = AnimaColors.TextSecondary,
                            modifier = Modifier.size(12.dp),
                        )
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Box {
                    Row(
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(role = Role.Button) { onOpenSortMenu() }
                            .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_sort),
                            contentDescription = "Sort and view options",
                            tint = AnimaColors.TextPrimary,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = buildString {
                                append(if (sortDescending) "Newest" else "Oldest")
                                if (compactGridMode) append(" · Grid")
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = AnimaColors.TextSecondary,
                        )
                    }

                    DropdownMenu(
                        expanded = showSortMenu,
                        onDismissRequest = onDismissSortMenu,
                        containerColor = AnimaColors.SurfaceHigh,
                    ) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = "Oldest first (1 → N)",
                                    color = if (!sortDescending) AnimaColors.PrimaryAccent else AnimaColors.TextPrimary,
                                )
                            },
                            onClick = { onSelectSortOrder(false) },
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = "Newest first (N → 1)",
                                    color = if (sortDescending) AnimaColors.PrimaryAccent else AnimaColors.TextPrimary,
                                )
                            },
                            onClick = { onSelectSortOrder(true) },
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = if (compactGridMode) "Switch to List view" else "Switch to Grid view",
                                    color = AnimaColors.TextPrimary,
                                )
                            },
                            onClick = onToggleGridMode,
                        )
                        DropdownMenuItem(
                            text = { Text("Refresh episodes", color = AnimaColors.TextPrimary) },
                            onClick = onRefreshEpisodes,
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .animaPressScale(pressedScale = 0.92f, onClick = onDownloadAll),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_download),
                        contentDescription = "Download all episodes",
                        tint = AnimaColors.TextPrimary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun SeasonPosterMiniCard(
    season: SeasonRelationChip,
    onClick: () -> Unit,
) {
    val selected = season.isCurrent
    val titleLabel = season.shortSeasonLabel ?: season.label
    val subMeta = buildList {
        season.episodeCount?.takeIf { it > 0 }?.let { add(if (it == 1) "1 Ep" else "$it Eps") }
        season.year?.let { add(it.toString()) }
    }.joinToString(" · ")

    Box(
        modifier = Modifier
            .width(134.dp)
            .height(82.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White.copy(alpha = 0.06f))
            .then(
                if (selected) Modifier.border(1.5.dp, AnimaColors.PrimaryAccent, RoundedCornerShape(12.dp)) else Modifier,
            )
            .animaPressScale(pressedScale = 0.95f, onClick = onClick),
    ) {
        if (!season.poster.isNullOrBlank()) {
            AnimaAsyncImage(
                url = season.poster,
                contentDescription = titleLabel,
                alignment = Alignment.TopCenter,
                enableCrossfade = true,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to Color.Black.copy(alpha = if (selected) 0.14f else 0.30f),
                        0.55f to Color.Black.copy(alpha = 0.52f),
                        1.0f to Color.Black.copy(alpha = 0.88f),
                    ),
                ),
        )
        if (selected) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(7.dp)
                    .size(18.dp)
                    .clip(CircleShape)
                    .background(AnimaColors.PrimaryAccent),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_check),
                    contentDescription = "Active season",
                    tint = AnimaColors.OnPrimary,
                    modifier = Modifier.size(11.dp),
                )
            }
        }
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            Text(
                text = titleLabel,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = FontWeight.Bold,
                ),
                color = AnimaColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subMeta.isNotBlank()) {
                Text(
                    text = subMeta,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 10.5.sp,
                        fontFeatureSettings = "tnum",
                    ),
                    color = AnimaColors.TextSecondary,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
internal fun CompactEpisodeTile(
    episode: MergedEpisode,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(8.dp)
    val bgColor = when {
        episode.isInProgress -> AnimaColors.SurfaceHigh
        episode.isWatched -> Color.White.copy(alpha = 0.04f)
        else -> Color.White.copy(alpha = 0.08f)
    }
    val borderColor = when {
        episode.isInProgress -> AnimaColors.PrimaryAccent
        episode.isFiller -> AnimaColors.SemanticFiller.copy(alpha = 0.45f)
        else -> Color.Transparent
    }

    Box(
        modifier = modifier
            .height(48.dp)
            .clip(shape)
            .background(bgColor)
            .then(
                if (borderColor != Color.Transparent) Modifier.border(1.dp, borderColor, shape) else Modifier,
            )
            .animaPressScale(pressedScale = 0.94f, onClick = onClick),
    ) {
        Text(
            text = episode.number.toString(),
            style = MaterialTheme.typography.titleSmall,
            // Number stays full-contrast; state is carried by markers, not alpha.
            color = if (episode.isWatched && !episode.isInProgress) {
                AnimaColors.TextSecondary
            } else {
                AnimaColors.TextPrimary
            },
            maxLines = 1,
            modifier = Modifier.align(Alignment.Center),
        )

        // Distinct signals: amber dot = filler, calendar glyph = unreleased.
        if (episode.isFiller && episode.isReleased) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(5.dp)
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(AnimaColors.SemanticFiller),
            )
        }
        if (!episode.isReleased) {
            Icon(
                painter = painterResource(R.drawable.ic_calendar),
                contentDescription = "Episode ${episode.number} not released yet",
                tint = AnimaColors.TextSecondary,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(4.dp)
                    .size(11.dp),
            )
        }
        if (episode.isWatched && !episode.isInProgress) {
            Icon(
                painter = painterResource(R.drawable.ic_check),
                contentDescription = "Episode ${episode.number} watched",
                tint = AnimaColors.SemanticAiring,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(4.dp)
                    .size(11.dp),
            )
        }

        if (episode.progressFraction > 0f) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth(episode.progressFraction)
                    .height(2.dp)
                    .background(AnimaColors.PrimaryAccent),
            )
        }
    }
}


/** Legend for compact grid markers; shown once above the grid. */
@Composable
internal fun CompactGridLegend() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(AnimaColors.SemanticFiller),
            )
            Text(
                text = "Filler",
                style = MaterialTheme.typography.labelSmall,
                color = AnimaColors.TextSecondary,
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_calendar),
                contentDescription = null,
                tint = AnimaColors.TextSecondary,
                modifier = Modifier.size(12.dp),
            )
            Text(
                text = "Not released",
                style = MaterialTheme.typography.labelSmall,
                color = AnimaColors.TextSecondary,
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_check),
                contentDescription = null,
                tint = AnimaColors.SemanticAiring,
                modifier = Modifier.size(12.dp),
            )
            Text(
                text = "Watched",
                style = MaterialTheme.typography.labelSmall,
                color = AnimaColors.TextSecondary,
            )
        }
    }
}
