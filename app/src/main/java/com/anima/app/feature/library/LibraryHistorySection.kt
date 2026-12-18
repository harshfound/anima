package com.anima.app.feature.library

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.anima.app.core.common.DateFormatters
import com.anima.app.core.data.WatchHistoryEntity
import com.anima.app.core.designsystem.components.AnimaAsyncImage
import com.anima.app.core.designsystem.components.AnimaIcons
import com.anima.app.core.designsystem.theme.AnimaColors
import com.anima.app.core.designsystem.theme.animaPressScale
import com.anima.app.core.model.AudioCategory
import java.util.Locale

@Composable
internal fun LibraryHistoryTabContent(
    state: LibraryUiState,
    listState: LazyListState,
    listBottomPadding: Dp,
    onAnimeClick: (String) -> Unit,
    onResumePlay: (String, Int, String?, AudioCategory, Long?) -> Unit,
    onRemoveHistory: (String) -> Unit,
) {
    if (state.historyEntries.isEmpty()) {
        LibraryEmptyState(
            title = if (state.searchQuery.isNotBlank()) "No matching history" else "No watch history yet",
            subtitle = if (state.searchQuery.isNotBlank()) {
                "Try another search query."
            } else {
                "Episodes you watch appear here with resume progress."
            },
        )
        return
    }
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = listBottomPadding),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(
            items = state.historyEntries,
            key = { it.primaryId },
            contentType = { "history_row" },
        ) { entry ->
            HistoryRowCard(
                entry = entry,
                onPlayClick = {
                    onResumePlay(
                        entry.primaryId,
                        entry.episodeNumber,
                        null,
                        AudioCategory.fromWire(entry.category),
                        entry.positionMs.takeIf { it > 0L },
                    )
                },
                onDetailsClick = { onAnimeClick(entry.primaryId) },
                onDeleteClick = { onRemoveHistory(entry.primaryId) },
            )
        }
    }
}

@Composable
private fun HistoryRowCard(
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
                    painter = painterResource(AnimaIcons.Play),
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
            modifier = Modifier.weight(1f).clickable(onClick = onDetailsClick),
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
                text = "Episode ${entry.episodeNumber} · ${entry.category.uppercase(Locale.US)}",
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

        IconButton(onClick = onDeleteClick, modifier = Modifier.size(48.dp)) {
            Icon(
                painter = painterResource(AnimaIcons.Delete),
                contentDescription = "Remove ${entry.title}",
                tint = AnimaColors.TextMuted,
                modifier = Modifier.size(17.dp),
            )
        }
    }
}
