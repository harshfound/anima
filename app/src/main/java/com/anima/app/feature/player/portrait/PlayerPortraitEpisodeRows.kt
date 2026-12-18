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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anima.app.core.designsystem.components.AnimaAsyncImage
import com.anima.app.core.model.MergedEpisode
import com.anima.app.feature.player.state.PlayerUiState
import com.anima.app.feature.player.state.WatchOrderItem

private val RowMatteSurface = Color(0xFF161616)
private val RowMatteElevated = Color(0xFF242424)
private val EpisodePlayingBg = Color(0xFF141414)

@Composable
internal fun EpisodesHeaderRow(
    uiState: PlayerUiState,
    onSwitchSeason: (String) -> Unit,
) {
    var seasonMenuOpen by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = "Episodes",
                style = MaterialTheme.typography.titleSmall.copy(fontSize = 17.sp, fontWeight = FontWeight.SemiBold),
                color = Color.White,
            )
            if (uiState.seasonNodes.size > 1) {
                Box {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(role = Role.Button) { seasonMenuOpen = true }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        val activeSeasonLabel = uiState.seasonNodes.firstOrNull { it.isCurrent }?.badge?.substringBefore(" · ") ?: "Seasons"
                        Text(
                            text = activeSeasonLabel,
                            style = MaterialTheme.typography.labelMedium.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium),
                            color = Color.White.copy(alpha = 0.62f),
                        )
                        Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Select season", tint = Color.White.copy(alpha = 0.62f), modifier = Modifier.size(15.dp))
                    }
                    DropdownMenu(
                        expanded = seasonMenuOpen,
                        onDismissRequest = { seasonMenuOpen = false },
                        containerColor = Color(0xFF0E0E0E),
                    ) {
                        uiState.seasonNodes.forEach { season ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = "${season.badge} · ${season.title}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (season.isCurrent) Color.White else Color.White.copy(alpha = 0.65f),
                                        fontWeight = if (season.isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                                onClick = {
                                    seasonMenuOpen = false
                                    if (!season.isCurrent) onSwitchSeason(season.animeId)
                                },
                            )
                        }
                    }
                }
            }
        }

        Text(
            text = "${uiState.episodes.size} eps",
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 12.sp, fontFeatureSettings = "tnum"),
            color = Color.White.copy(alpha = 0.38f),
        )
    }
}

@Composable
internal fun PortraitEpisodeRow(
    episode: MergedEpisode,
    fallbackThumb: String?,
    isPlaying: Boolean,
    onClick: () -> Unit,
) {
    val rowModifier = if (isPlaying) {
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(EpisodePlayingBg)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(8.dp)
    } else {
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp)
    }

    Row(
        modifier = rowModifier,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .width(136.dp)
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(8.dp))
                .background(RowMatteSurface),
        ) {
            AnimaAsyncImage(
                url = episode.thumbnail ?: fallbackThumb,
                contentDescription = episode.title ?: "Episode ${episode.number}",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            val durationMin = (episode.durationSeconds ?: 0) / 60
            if (durationMin > 0) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(5.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color.Black.copy(alpha = 0.78f))
                        .padding(horizontal = 5.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = "${durationMin}m",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontFeatureSettings = "tnum", fontWeight = FontWeight.Medium),
                        color = Color.White,
                    )
                }
            }
            val progressFrac = if (episode.watchDurationMs > 0L) {
                (episode.watchPositionMs.toFloat() / episode.watchDurationMs.toFloat()).coerceIn(0f, 1f)
            } else if (episode.isWatched) {
                1f
            } else {
                0f
            }
            if (progressFrac > 0.01f) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .height(2.dp)
                        .background(Color.White.copy(alpha = 0.22f)),
                ) {
                    Box(modifier = Modifier.fillMaxWidth(progressFrac).height(2.dp).background(Color.White))
                }
            }
        }

        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val titleText = buildString {
                append("E${episode.number}")
                if (!episode.title.isNullOrBlank()) append(" · ").append(episode.title)
            }
            Text(
                text = titleText,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = 14.sp,
                    lineHeight = 19.sp,
                    fontWeight = if (isPlaying) FontWeight.SemiBold else FontWeight.Medium,
                ),
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            val durationMin = (episode.durationSeconds ?: 0) / 60
            if (isPlaying) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    MiniEqualizerBars()
                    val nowText = if (durationMin > 0) "Now Playing · ${durationMin}m" else "Now Playing"
                    Text(nowText, style = MaterialTheme.typography.labelSmall.copy(fontSize = 12.sp), color = Color.White.copy(alpha = 0.82f), maxLines = 1)
                }
            } else {
                val leftMin = if (episode.watchDurationMs > 0L && episode.watchPositionMs > 0L && !episode.isWatched) {
                    ((episode.watchDurationMs - episode.watchPositionMs) / 60_000L).coerceAtLeast(1L).toInt()
                } else {
                    0
                }
                val meta = buildString {
                    when {
                        leftMin > 0 -> append("${leftMin}m left")
                        episode.isWatched -> append("Watched")
                        durationMin > 0 -> append("${durationMin}m")
                    }
                    if (episode.isFiller) {
                        if (isNotEmpty()) append(" · ")
                        append("Filler")
                    }
                }
                if (meta.isNotBlank()) {
                    Text(meta, style = MaterialTheme.typography.labelSmall.copy(fontSize = 12.sp), color = Color.White.copy(alpha = 0.40f), maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun MiniEqualizerBars() {
    val transition = rememberInfiniteTransition(label = "eq")
    val h1 by transition.animateFloat(0.35f, 1.0f, infiniteRepeatable(tween(420, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "eq1")
    val h2 by transition.animateFloat(1.0f, 0.30f, infiniteRepeatable(tween(520, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "eq2")
    val h3 by transition.animateFloat(0.50f, 0.95f, infiniteRepeatable(tween(360, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "eq3")
    Row(modifier = Modifier.height(10.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        for (frac in listOf(h1, h2, h3)) {
            Box(modifier = Modifier.width(2.dp).fillMaxHeight(frac).clip(RoundedCornerShape(1.dp)).background(Color.White))
        }
    }
}

@Composable
internal fun WatchOrderCardRow(item: WatchOrderItem, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (item.isCurrent) RowMatteElevated else RowMatteSurface)
            .clickable(enabled = !item.isCurrent, role = Role.Button, onClick = onClick)
            .padding(8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = Modifier.width(62.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(8.dp)).background(Color.Black)) {
            AnimaAsyncImage(url = item.posterUrl, contentDescription = item.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = item.badge,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                color = if (item.isCurrent) Color.White else Color.White.copy(alpha = 0.55f),
            )
            Text(
                text = item.title,
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (!item.metaLine.isNullOrBlank()) {
                Text(item.metaLine, style = MaterialTheme.typography.labelSmall.copy(fontSize = 12.sp), color = Color.White.copy(alpha = 0.42f))
            }
        }
    }
}
