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
import com.anima.app.core.data.WatchlistEntity
import com.anima.app.core.designsystem.components.AnimaAsyncImage
import com.anima.app.core.designsystem.components.AnimaIcons
import com.anima.app.core.designsystem.theme.AnimaColors
import com.anima.app.core.designsystem.theme.animaCombinedPressScale
import com.anima.app.core.model.WatchlistStatus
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

        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(
                text = entry.title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = AnimaColors.TextPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(5.dp))
                        .background(statusColor.copy(alpha = 0.16f))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = status.label,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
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
                    Box(modifier = Modifier.fillMaxWidth(progressFraction).fillMaxHeight().background(statusColor))
                }
            }
        }

        if (status != WatchlistStatus.COMPLETED && status != WatchlistStatus.DROPPED) {
            Box(
                modifier = Modifier
                    .defaultMinSize(minWidth = 44.dp, minHeight = 40.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.09f))
                    .border(0.5.dp, Color.White.copy(alpha = 0.18f), CircleShape)
                    .clickable(onClick = onBumpEpisode)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "+1",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
                    color = AnimaColors.TextPrimary,
                )
            }
        }

        IconButton(onClick = onQuickActionsClick, modifier = Modifier.size(48.dp)) {
            Icon(
                painter = painterResource(AnimaIcons.MoreVert),
                contentDescription = "Manage ${entry.title}",
                tint = AnimaColors.TextSecondary,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}
