package com.anima.app.feature.home

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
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
import com.anima.app.core.data.ContinueWatchingItem
import com.anima.app.core.designsystem.components.AnimaAsyncImage
import com.anima.app.core.designsystem.theme.AnimaColors
import com.anima.app.core.model.AnimeCard
import com.anima.app.core.model.AnimeFormat
import com.anima.app.core.model.AnimeStatus
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ContinueWatchingActionSheet(
    item: ContinueWatchingItem,
    onDismiss: () -> Unit,
    onPlay: () -> Unit,
    onOpenDetails: () -> Unit,
    onMarkCompleted: () -> Unit,
    onRemove: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = AnimaColors.SurfaceLow,
        contentColor = AnimaColors.TextPrimary,
        dragHandle = null,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(bottom = 8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .width(96.dp)
                        .aspectRatio(16f / 9f)
                        .clip(RoundedCornerShape(10.dp))
                        .border(0.75.dp, AnimaColors.HairlineBorderStrong, RoundedCornerShape(10.dp)),
                ) {
                    AnimaAsyncImage(
                        url = item.artworkUrl,
                        contentDescription = item.title,
                        alignment = if (item.isLandscapeArtwork) Alignment.Center else Alignment.TopCenter,
                        modifier = Modifier.matchParentSize(),
                    )
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = AnimaColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val epSubtitle = item.entry.episodeTitle?.takeIf { it.isNotBlank() }
                        ?.let { "Episode ${item.targetEpisodeNumber} · $it" }
                        ?: "Episode ${item.targetEpisodeNumber} · ${item.category.uppercase()}"
                    Text(
                        text = epSubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = AnimaColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            HorizontalDivider(color = AnimaColors.HairlineBorder)
            Spacer(modifier = Modifier.height(2.dp))

            QuickActionRow(
                iconRes = R.drawable.ic_play,
                label = if (item.isUpNext) "Play Episode ${item.targetEpisodeNumber}" else "Resume Episode ${item.targetEpisodeNumber}",
                onClick = { onDismiss(); onPlay() },
            )
            QuickActionRow(
                iconRes = R.drawable.ic_info,
                label = "View Details & Episodes",
                onClick = { onDismiss(); onOpenDetails() },
            )
            QuickActionRow(
                iconRes = R.drawable.ic_check,
                label = "Mark Episode ${item.targetEpisodeNumber} Watched",
                onClick = { onDismiss(); onMarkCompleted() },
            )
            QuickActionRow(
                iconRes = R.drawable.ic_delete,
                label = "Remove from Continue Watching",
                tint = AnimaColors.SemanticError,
                onClick = { onDismiss(); onRemove() },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PosterQuickActionSheet(
    anime: AnimeCard,
    isSaved: Boolean,
    onDismiss: () -> Unit,
    onOpenDetails: () -> Unit,
    onWatchNow: () -> Unit,
    onToggleLibrary: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = AnimaColors.SurfaceLow,
        contentColor = AnimaColors.TextPrimary,
        dragHandle = null,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(bottom = 8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .width(56.dp)
                        .aspectRatio(2f / 3f)
                        .clip(RoundedCornerShape(10.dp))
                        .border(0.75.dp, AnimaColors.HairlineBorderStrong, RoundedCornerShape(10.dp)),
                ) {
                    AnimaAsyncImage(
                        url = anime.poster ?: anime.banner,
                        contentDescription = anime.displayTitle,
                        modifier = Modifier.matchParentSize(),
                    )
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = anime.displayTitle,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = AnimaColors.TextPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val scoreStr = anime.score?.let { s ->
                        val norm = if (s > 10.0) s / 10.0 else s
                        if (norm > 0.0) "★ ${String.format(Locale.US, "%.1f", norm)}" else null
                    }
                    val meta = listOfNotNull(
                        anime.year?.toString(),
                        anime.genres.firstOrNull(),
                        scoreStr,
                    ).joinToString(" · ")
                    if (meta.isNotEmpty()) {
                        Text(
                            text = meta,
                            style = MaterialTheme.typography.bodySmall,
                            color = AnimaColors.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            HorizontalDivider(color = AnimaColors.HairlineBorder)
            Spacer(modifier = Modifier.height(2.dp))

            if (anime.status != AnimeStatus.NOT_YET_RELEASED) {
                QuickActionRow(
                    iconRes = R.drawable.ic_play,
                    label = if (anime.format == AnimeFormat.MOVIE) {
                        "Watch Movie"
                    } else {
                        "Watch Episode 1"
                    },
                    onClick = { onDismiss(); onWatchNow() },
                )
            }
            QuickActionRow(
                iconRes = R.drawable.ic_info,
                label = "View Details & Episodes",
                onClick = { onDismiss(); onOpenDetails() },
            )
            QuickActionRow(
                iconRes = if (isSaved) R.drawable.ic_check else R.drawable.ic_plus,
                label = if (isSaved) "Remove from Library" else "Add to Library",
                onClick = { onDismiss(); onToggleLibrary() },
            )
        }
    }
}

@Composable
private fun QuickActionRow(
    @DrawableRes iconRes: Int,
    label: String,
    tint: Color = AnimaColors.TextPrimary,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge.copy(
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
            ),
            color = tint,
        )
    }
}
