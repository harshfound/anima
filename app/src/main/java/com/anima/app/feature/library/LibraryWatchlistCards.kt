package com.anima.app.feature.library

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anima.app.R
import com.anima.app.core.common.DateFormatters
import com.anima.app.core.data.WatchHistoryEntity
import com.anima.app.core.data.WatchlistEntity
import com.anima.app.core.data.WatchlistStatus
import com.anima.app.core.designsystem.components.AnimaAsyncImage
import com.anima.app.core.designsystem.theme.AnimaColors
import com.anima.app.core.designsystem.theme.animaCombinedPressScale
import com.anima.app.core.designsystem.theme.animaPressScale
import java.util.Locale

internal fun statusColorFor(status: WatchlistStatus): Color = when (status) {
    WatchlistStatus.WATCHING -> AnimaColors.SemanticAiring
    WatchlistStatus.PLANNING -> Color(0xFF93C5FD)
    WatchlistStatus.COMPLETED -> AnimaColors.PrimaryAccent
    WatchlistStatus.PAUSED -> Color(0xFFFBBF24)
    WatchlistStatus.DROPPED -> AnimaColors.SemanticError
}

@Composable
internal fun WatchlistRowCard(
    entry: WatchlistEntity,
    onClick: () -> Unit,
    onQuickActionsClick: () -> Unit,
    onBumpEpisode: () -> Unit,
) {
    val shape = RoundedCornerShape(14.dp)
    val status = WatchlistStatus.fromWire(entry.status)
    val statusColor = statusColorFor(status)
    val scoreText = entry.ratingScore?.let { score ->
        val normalized = if (score > 10.0) score / 10.0 else score
        if (normalized > 0.0) String.format(Locale.US, "★ %.1f", normalized) else null
    }
    val progressLabel = when {
        entry.totalEpisodes != null && entry.totalEpisodes > 0 -> "${entry.episodesWatched} / ${entry.totalEpisodes} eps"
        entry.episodesWatched > 0 -> "${entry.episodesWatched} eps watched"
        else -> null
    }
    val progressFraction = entry.totalEpisodes?.takeIf { it > 0 }?.let { total ->
        (entry.episodesWatched.toFloat() / total.toFloat()).coerceIn(0f, 1f)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Color.White.copy(alpha = 0.05f))
            .border(0.6.dp, Color.White.copy(alpha = 0.10f), shape)
            .animaCombinedPressScale(
                pressedScale = 0.985f,
                onClick = onClick,
                onLongClick = onQuickActionsClick,
            )
            .padding(start = 10.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .width(60.dp)
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(9.dp))
                .background(AnimaColors.Surface),
        ) {
            AnimaAsyncImage(
                url = entry.posterUrl,
                contentDescription = entry.title,
                alignment = Alignment.TopCenter,
                modifier = Modifier.fillMaxSize(),
            )
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Text(
                text = entry.title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = AnimaColors.TextPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(5.dp))
                        .background(statusColor.copy(alpha = 0.16f))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = status.label,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                        color = statusColor,
                    )
                }

                val meta = listOfNotNull(
                    entry.format?.replace('_', ' '),
                    progressLabel,
                    scoreText,
                ).joinToString(" · ")
                if (meta.isNotBlank()) {
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = AnimaColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            if (progressFraction != null && entry.episodesWatched > 0) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color.White.copy(alpha = 0.12f)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progressFraction)
                            .fillMaxHeight()
                            .background(statusColor),
                    )
                }
            }
        }

        if (status != WatchlistStatus.COMPLETED && status != WatchlistStatus.DROPPED) {
            Box(
                modifier = Modifier
                    .defaultMinSize(minWidth = 40.dp, minHeight = 32.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.09f))
                    .border(0.5.dp, Color.White.copy(alpha = 0.18f), CircleShape)
                    .clickable(onClick = onBumpEpisode)
                    .padding(horizontal = 9.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "+1",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontFeatureSettings = "tnum",
                    ),
                    color = AnimaColors.TextPrimary,
                )
            }
        }

        IconButton(onClick = onQuickActionsClick, modifier = Modifier.size(44.dp)) {
            Icon(
                painter = painterResource(R.drawable.ic_more_vert),
                contentDescription = "Manage ${entry.title}",
                tint = AnimaColors.TextSecondary,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
internal fun HistoryRowCard(
    entry: WatchHistoryEntity,
    onPlayClick: () -> Unit,
    onDetailsClick: () -> Unit,
    onDeleteClick: () -> Unit,
) {
    val shape = RoundedCornerShape(14.dp)
    val progress = if (entry.durationMs > 0L) {
        (entry.positionMs.toFloat() / entry.durationMs.toFloat()).coerceIn(0f, 1f)
    } else if (entry.completed) {
        1f
    } else {
        0.05f
    }
    val remainingText = when {
        entry.completed -> "Completed"
        entry.durationMs > entry.positionMs && entry.durationMs > 0L -> {
            val minsLeft = ((entry.durationMs - entry.positionMs) / 60_000L).coerceAtLeast(1L)
            "${minsLeft}m left"
        }
        else -> DateFormatters.formatLocalDateTimeShort(entry.updatedAtEpochMs)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Color.White.copy(alpha = 0.05f))
            .border(0.6.dp, Color.White.copy(alpha = 0.10f), shape)
            .animaPressScale(pressedScale = 0.985f, onClick = onPlayClick)
            .padding(start = 10.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .width(126.dp)
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(9.dp))
                .background(AnimaColors.Surface),
        ) {
            AnimaAsyncImage(
                url = entry.posterUrl,
                contentDescription = entry.title,
                alignment = Alignment.TopCenter,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.56f))
                    .border(0.5.dp, Color.White.copy(alpha = 0.35f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_play),
                    contentDescription = "Resume Episode ${entry.episodeNumber}",
                    tint = Color.White,
                    modifier = Modifier.size(12.dp),
                )
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .height(3.dp)
                    .background(Color.White.copy(alpha = 0.18f)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progress)
                        .fillMaxHeight()
                        .background(if (entry.completed) AnimaColors.SemanticAiring else AnimaColors.PrimaryAccent),
                )
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .clickable(onClick = onDetailsClick),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = entry.title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = AnimaColors.TextPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "Episode ${entry.episodeNumber} · ${entry.category.uppercase()}",
                style = MaterialTheme.typography.labelMedium,
                color = AnimaColors.TextSecondary,
                maxLines = 1,
            )
            Text(
                text = remainingText,
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                color = if (entry.completed) AnimaColors.SemanticAiring else AnimaColors.TextMuted,
                maxLines = 1,
            )
        }

        IconButton(onClick = onDeleteClick, modifier = Modifier.size(46.dp)) {
            Icon(
                painter = painterResource(R.drawable.ic_delete),
                contentDescription = "Remove ${entry.title}",
                tint = AnimaColors.TextMuted,
                modifier = Modifier.size(17.dp),
            )
        }
    }
}

@Composable
internal fun LibraryEmptyState(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = AnimaColors.TextPrimary,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = AnimaColors.TextMuted,
            )
        }
    }
}
