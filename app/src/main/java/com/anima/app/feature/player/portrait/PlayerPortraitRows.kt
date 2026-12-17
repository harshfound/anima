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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anima.app.core.data.MergedEpisode
import com.anima.app.core.designsystem.components.AnimaAsyncImage
import com.anima.app.core.model.PlayCategory
import com.anima.app.core.playback.StreamLabelSanitizer
import com.anima.app.feature.player.state.PlayerUiState
import com.anima.app.feature.player.state.WatchOrderItem
import kotlin.math.roundToInt

private val MatteSurface = Color(0xFF161616)
private val MatteSurfaceElevated = Color(0xFF242424)
private val MatteActivePill = Color(0xFF242424)
private val SegmentedActiveBg = Color(0xFF242424)
private val EpisodePlayingBg = Color(0xFF141414)
private val LiveDotGreen = Color(0xFF34D399)

@Composable
internal fun ActiveSourceBar(
    uiState: PlayerUiState,
    onClick: () -> Unit,
    onNavigateToExtensions: () -> Unit,
) {
    if (uiState.noStreamAddonsConfigured) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(42.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(MatteSurface)
                .clickable(role = Role.Button, onClick = onNavigateToExtensions)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "No stream add-ons configured",
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                color = Color.White.copy(alpha = 0.62f),
            )
            Text(
                text = "Extensions ›",
                style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                color = Color.White,
            )
        }
        return
    }

    val active = uiState.activeStream
    val activeQuality = uiState.qualities.firstOrNull { it.id == uiState.activeQualityId }
        ?.takeUnless { it.isAuto }?.label
        ?: active?.quality?.takeIf { it.isNotBlank() }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(42.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(MatteSurface)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (uiState.isResolvingStreams && active == null && !uiState.isOfflinePlayback) {
            CircularProgressIndicator(
                color = Color.White,
                strokeWidth = 1.5.dp,
                modifier = Modifier.size(12.dp),
            )
        } else {
            val dotColor = when {
                uiState.isOfflinePlayback || active != null -> LiveDotGreen
                uiState.errorMessage != null -> Color(0xFFEF4444)
                else -> Color.White.copy(alpha = 0.35f)
            }
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(dotColor),
            )
        }

        Spacer(Modifier.width(9.dp))

        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            when {
                uiState.isOfflinePlayback -> {
                    Text(
                        text = "Offline Download",
                        style = MaterialTheme.typography.labelMedium.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
                        color = Color.White,
                        maxLines = 1,
                    )
                    if (!activeQuality.isNullOrBlank()) {
                        Text(
                            text = activeQuality,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 12.sp),
                            color = Color.White.copy(alpha = 0.45f),
                            maxLines = 1,
                        )
                    }
                }
                active != null -> {
                    val addonName = StreamLabelSanitizer.addonDisplayName(uiState.activeAddonName, active.addonId)
                    val groupTag = active.serverGroup?.trim()?.takeIf { it.isNotEmpty() }
                    val serverName = StreamLabelSanitizer.formatServerName(active)

                    Text(
                        text = addonName,
                        style = MaterialTheme.typography.labelMedium.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
                        color = Color.White,
                        maxLines = 1,
                    )
                    if (groupTag != null) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(MatteSurfaceElevated)
                                .padding(horizontal = 5.dp, vertical = 1.dp),
                        ) {
                            Text(
                                text = groupTag,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, fontWeight = FontWeight.Medium),
                                color = Color.White.copy(alpha = 0.80f),
                                maxLines = 1,
                            )
                        }
                    }
                    Text(
                        text = serverName,
                        style = MaterialTheme.typography.labelMedium.copy(fontSize = 13.sp, fontWeight = FontWeight.Normal),
                        color = Color.White.copy(alpha = 0.72f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (!activeQuality.isNullOrBlank()) {
                        Text(
                            text = activeQuality,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 12.sp, fontWeight = FontWeight.Normal),
                            color = Color.White.copy(alpha = 0.45f),
                            maxLines = 1,
                        )
                    }
                }
                uiState.isResolvingStreams -> {
                    Text(
                        text = "Finding streams…",
                        style = MaterialTheme.typography.labelMedium.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium),
                        color = Color.White.copy(alpha = 0.72f),
                        maxLines = 1,
                    )
                }
                else -> {
                    Text(
                        text = "Select stream",
                        style = MaterialTheme.typography.labelMedium.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium),
                        color = Color.White.copy(alpha = 0.72f),
                        maxLines = 1,
                    )
                }
            }
        }

        Spacer(Modifier.width(8.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = "Switch",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 12.sp, fontWeight = FontWeight.Medium),
                color = Color.White.copy(alpha = 0.62f),
            )
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.62f),
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@Composable
internal fun PortraitActionStrip(
    uiState: PlayerUiState,
    onQuickToggleCategory: () -> Unit,
    onOpenAudioSubs: () -> Unit,
    onDownloadClick: () -> Unit,
    onToggleBookmark: () -> Unit,
    onToggleAutoNext: () -> Unit,
    onShareClick: () -> Unit,
) {
    val download = uiState.currentDownload
    val downloadLabel = when (download?.status) {
        "completed" -> "Offline"
        "downloading" -> "${(download.progressFraction * 100f).roundToInt()}%"
        "queued" -> "Queued"
        "paused" -> "Paused"
        else -> "Download"
    }

    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        item(key = "act_subdub") {
            SubDubSegmentedSwitch(
                activeCategory = uiState.category,
                availableCategories = uiState.availableCategories,
                onSelect = { target ->
                    if (target != uiState.category) onQuickToggleCategory()
                },
            )
        }
        item(key = "act_download") {
            ActionPill(
                icon = if (download?.status == "completed") Icons.Rounded.Check else Icons.Rounded.Download,
                label = downloadLabel,
                isLoading = download?.status == "downloading" || download?.status == "queued",
                onClick = onDownloadClick,
            )
        }
        item(key = "act_list") {
            ActionPill(
                icon = if (uiState.isBookmarked) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                label = if (uiState.isBookmarked) "Saved" else "My List",
                containerColor = if (uiState.isBookmarked) MatteActivePill else MatteSurface,
                onClick = onToggleBookmark,
            )
        }
        item(key = "act_share") {
            ActionPill(
                icon = Icons.Rounded.Share,
                label = "Share",
                onClick = onShareClick,
            )
        }
    }
}

@Composable
private fun SubDubSegmentedSwitch(
    activeCategory: PlayCategory,
    availableCategories: List<PlayCategory>,
    onSelect: (PlayCategory) -> Unit,
) {
    Row(
        modifier = Modifier
            .height(36.dp)
            .clip(CircleShape)
            .background(MatteSurface)
            .padding(3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        listOf(PlayCategory.SUB, PlayCategory.DUB).forEach { cat ->
            val isSelected = activeCategory == cat
            val isAvailable = cat in availableCategories
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(if (isSelected) SegmentedActiveBg else Color.Transparent)
                    .clickable(enabled = isAvailable, role = Role.Tab) { onSelect(cat) }
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = cat.name,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontSize = 12.sp,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                    ),
                    color = when {
                        isSelected -> Color.White
                        isAvailable -> Color.White.copy(alpha = 0.50f)
                        else -> Color.White.copy(alpha = 0.25f)
                    },
                )
            }
        }
    }
}

@Composable
private fun ActionPill(
    icon: ImageVector,
    label: String,
    containerColor: Color = MatteSurface,
    contentColor: Color = Color.White,
    isLoading: Boolean = false,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .height(36.dp)
            .clip(CircleShape)
            .background(containerColor)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (isLoading) {
            CircularProgressIndicator(
                color = contentColor,
                strokeWidth = 1.5.dp,
                modifier = Modifier.size(14.dp),
            )
        } else {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(16.dp),
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
            ),
            color = contentColor,
            maxLines = 1,
        )
    }
}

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
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Episodes",
                style = MaterialTheme.typography.titleSmall.copy(
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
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
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = "Select season",
                            tint = Color.White.copy(alpha = 0.62f),
                            modifier = Modifier.size(15.dp),
                        )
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

    Box(modifier = rowModifier) {

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .width(136.dp)
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MatteSurface),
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
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.sp,
                                fontFeatureSettings = "tnum",
                                fontWeight = FontWeight.Medium,
                            ),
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
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(progressFrac)
                                .height(2.dp)
                                .background(Color.White),
                        )
                    }
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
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
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        MiniEqualizerBars()
                        val nowText = buildString {
                            append("Now Playing")
                            if (durationMin > 0) append(" · ${durationMin}m")
                        }
                        Text(
                            text = nowText,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 12.sp),
                            color = Color.White.copy(alpha = 0.82f),
                            maxLines = 1,
                        )
                    }
                } else {
                    val leftMin = if (episode.watchDurationMs > 0L && episode.watchPositionMs > 0L && !episode.isWatched) {
                        ((episode.watchDurationMs - episode.watchPositionMs) / 60_000L).coerceAtLeast(1L).toInt()
                    } else 0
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
                        Text(
                            text = meta,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 12.sp),
                            color = Color.White.copy(alpha = 0.40f),
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniEqualizerBars() {
    val transition = rememberInfiniteTransition(label = "eq")
    val h1 by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(tween(420, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "eq1",
    )
    val h2 by transition.animateFloat(
        initialValue = 1.0f,
        targetValue = 0.30f,
        animationSpec = infiniteRepeatable(tween(520, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "eq2",
    )
    val h3 by transition.animateFloat(
        initialValue = 0.50f,
        targetValue = 0.95f,
        animationSpec = infiniteRepeatable(tween(360, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "eq3",
    )
    Row(
        modifier = Modifier.height(10.dp),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        listOf(h1, h2, h3).forEach { frac ->
            Box(
                modifier = Modifier
                    .width(2.dp)
                    .fillMaxHeight(frac)
                    .clip(RoundedCornerShape(1.dp))
                    .background(Color.White),
            )
        }
    }
}

@Composable
internal fun WatchOrderCardRow(item: WatchOrderItem, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (item.isCurrent) MatteSurfaceElevated else MatteSurface)
            .clickable(enabled = !item.isCurrent, role = Role.Button, onClick = onClick)
            .padding(8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .width(62.dp)
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(8.dp))
                .background(Color.Black),
        ) {
            AnimaAsyncImage(
                url = item.posterUrl,
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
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
                Text(
                    text = item.metaLine,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 12.sp),
                    color = Color.White.copy(alpha = 0.42f),
                )
            }
        }
    }
}
