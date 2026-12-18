package com.anima.app.feature.details.components

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anima.app.core.designsystem.components.AnimaAsyncImage
import com.anima.app.core.designsystem.components.AnimaIcons
import com.anima.app.core.designsystem.theme.AnimaColors
import com.anima.app.core.designsystem.theme.animaPressScale
import com.anima.app.core.model.MergedEpisode
import com.anima.app.feature.details.state.SeasonRelationChip

@Composable
internal fun SeasonSelectorStrip(
    mainSeasons: List<SeasonRelationChip>,
    hasExtraSeasonsSheet: Boolean,
    onSelectSeason: (String) -> Unit,
    onOpenSeasonPicker: () -> Unit,
) {
    val hasSeasonPosters = remember(mainSeasons) { mainSeasons.any { !it.poster.isNullOrBlank() } }
    var usePosterCards by rememberSaveable { mutableStateOf(true) }
    val showPosterMode = hasSeasonPosters && usePosterCards

    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Seasons", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = AnimaColors.TextPrimary)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (hasSeasonPosters) {
                Box(
                    modifier = Modifier.defaultMinSize(minHeight = 44.dp).clip(RoundedCornerShape(8.dp))
                        .clickable { usePosterCards = !usePosterCards }.padding(horizontal = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (showPosterMode) "Compact" else "Posters",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                        color = AnimaColors.TextSecondary,
                    )
                }
            }
            if (hasExtraSeasonsSheet) {
                Row(
                    modifier = Modifier.defaultMinSize(minHeight = 44.dp).clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onOpenSeasonPicker).padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text("All", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold), color = AnimaColors.TextPrimary)
                    Icon(painterResource(AnimaIcons.ChevronRight), "View all seasons and related", tint = AnimaColors.TextSecondary, modifier = Modifier.size(14.dp))
                }
            }
        }
    }

    Crossfade(targetState = showPosterMode, animationSpec = tween(220), label = "season_selector_mode") { cardsMode ->
        if (cardsMode) {
            LazyRow(
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 6.dp),
                contentPadding = PaddingValues(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(mainSeasons, key = { "season_card_${it.animeId}" }, contentType = { "season_card" }) { season ->
                    SeasonPosterMiniCard(season = season, onClick = { if (!season.isCurrent) onSelectSeason(season.animeId) })
                }
            }
        } else {
            LazyRow(
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 6.dp),
                contentPadding = PaddingValues(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(mainSeasons, key = { "season_pill_${it.animeId}" }, contentType = { "season_pill" }) { season ->
                    val label = season.shortSeasonLabel ?: season.label
                    val epTag = season.episodeCount?.takeIf { it > 0 }?.let { " · $it" }.orEmpty()
                    val selected = season.isCurrent
                    Box(
                        modifier = Modifier
                            .defaultMinSize(minHeight = 44.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (selected) AnimaColors.PrimaryAccent else Color.White.copy(alpha = 0.08f))
                            .animaPressScale(pressedScale = 0.95f, onClick = { if (!selected) onSelectSeason(season.animeId) })
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "$label$epTag",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium),
                            color = if (selected) AnimaColors.OnPrimary else AnimaColors.TextPrimary,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun SeasonPosterMiniCard(season: SeasonRelationChip, onClick: () -> Unit) {
    val selected = season.isCurrent
    val titleLabel = season.shortSeasonLabel ?: season.label
    val subMeta = remember(season.episodeCount, season.year) {
        buildList {
            season.episodeCount?.takeIf { it > 0 }?.let { add(if (it == 1) "1 Ep" else "$it Eps") }
            season.year?.let { add(it.toString()) }
        }.joinToString(" · ")
    }

    Box(
        modifier = Modifier
            .width(134.dp).height(82.dp).clip(RoundedCornerShape(12.dp))
            .background(Color.White.copy(alpha = 0.06f))
            .then(if (selected) Modifier.border(1.5.dp, AnimaColors.PrimaryAccent, RoundedCornerShape(12.dp)) else Modifier)
            .animaPressScale(pressedScale = 0.95f, onClick = onClick),
    ) {
        if (!season.poster.isNullOrBlank()) {
            AnimaAsyncImage(url = season.poster, contentDescription = titleLabel, alignment = Alignment.TopCenter, enableCrossfade = true, modifier = Modifier.fillMaxSize())
        }
        Box(
            modifier = Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0.0f to Color.Black.copy(alpha = if (selected) 0.14f else 0.30f),
                    0.55f to Color.Black.copy(alpha = 0.52f),
                    1.0f to Color.Black.copy(alpha = 0.88f),
                ),
            ),
        )
        if (selected) {
            Box(
                modifier = Modifier.align(Alignment.TopEnd).padding(7.dp).size(18.dp).clip(CircleShape).background(AnimaColors.PrimaryAccent),
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(AnimaIcons.Check), "Active season", tint = AnimaColors.OnPrimary, modifier = Modifier.size(11.dp))
            }
        }
        Column(
            modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            Text(titleLabel, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold), color = AnimaColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subMeta.isNotBlank()) {
                Text(subMeta, style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp, fontFeatureSettings = "tnum"), color = AnimaColors.TextSecondary, maxLines = 1)
            }
        }
    }
}

@Composable
internal fun CompactEpisodeTile(episode: MergedEpisode, modifier: Modifier = Modifier, onClick: () -> Unit) {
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
            .alpha(when { !episode.isReleased -> 0.45f; episode.isWatched && !episode.isInProgress -> 0.62f; else -> 1f })
            .clip(shape).background(bgColor)
            .then(if (borderColor != Color.Transparent) Modifier.border(1.dp, borderColor, shape) else Modifier)
            .animaPressScale(pressedScale = 0.94f, onClick = onClick),
    ) {
        Text(episode.number.toString(), style = MaterialTheme.typography.titleSmall, color = AnimaColors.TextPrimary, maxLines = 1, modifier = Modifier.align(Alignment.Center))
        if (!episode.isReleased || episode.isFiller) {
            Box(modifier = Modifier.align(Alignment.TopEnd).padding(5.dp).size(5.dp).clip(CircleShape).background(AnimaColors.SemanticFiller))
        }
        if (episode.progressFraction > 0f) {
            Box(modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth(episode.progressFraction).height(2.dp).background(AnimaColors.PrimaryAccent))
        }
    }
}
