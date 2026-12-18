package com.anima.app.feature.details

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anima.app.R
import com.anima.app.core.data.DownloadEntity
import com.anima.app.core.data.MergedEpisode
import com.anima.app.core.designsystem.components.AnimaAsyncImage
import com.anima.app.core.designsystem.theme.AnimaColors
import com.anima.app.core.model.DownloadStatus

@Composable
internal fun CardlessEpisodeRow(
    episode: MergedEpisode,
    fallbackThumbnail: String?,
    download: DownloadEntity?,
    spoilerHidden: Boolean = false,
    onRevealSpoiler: () -> Unit = {},
    modifier: Modifier = Modifier,
    onPlayClick: () -> Unit,
    onDownloadClick: () -> Unit,
    onDeleteDownload: () -> Unit,
    onMarkWatchedToggle: () -> Unit,
    onMarkPreviousWatched: () -> Unit,
    onPlayWithSpecificServer: () -> Unit,
    onPlayFromStart: () -> Unit,
    onShareEpisode: () -> Unit,
) {
    val progress = episode.progressFraction
    // Dimming applies to artwork only; text always renders at full contrast.
    val artworkAlpha = when {
        !episode.isReleased -> 0.55f
        episode.isWatched && !episode.isInProgress -> 0.65f
        else -> 1f
    }
    var menuExpanded by remember(episode.id) { mutableStateOf(false) }
    val dlStatus = download?.let { DownloadStatus.fromWire(it.status) }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onPlayClick)
            .padding(start = 16.dp, end = 4.dp, top = 7.dp, bottom = 7.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        EpisodeThumbnail(
            episode = episode,
            fallbackThumbnail = fallbackThumbnail,
            progress = progress,
            artworkAlpha = artworkAlpha,
            spoilerHidden = spoilerHidden,
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 86.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = if (spoilerHidden) {
                    "${episode.number}. Episode ${episode.number} · Tap title to reveal"
                } else {
                    "${episode.number}. ${episode.displayTitle}"
                },
                style = MaterialTheme.typography.titleSmall.copy(
                    fontSize = 14.sp,
                    lineHeight = 19.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
                color = AnimaColors.TextPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .padding(end = 12.dp)
                    .then(
                        if (spoilerHidden) {
                            Modifier.clickable(onClick = onRevealSpoiler)
                        } else {
                            Modifier
                        },
                    ),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                EpisodeRowBadges(
                    episode = episode,
                    dlStatus = dlStatus,
                    modifier = Modifier.weight(1f, fill = false),
                )

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (episode.isReleased) {
                        EpisodeDownloadActionButton(
                            episodeNumber = episode.number,
                            download = download,
                            dlStatus = dlStatus,
                            onClick = onDownloadClick,
                        )
                    }
                    Box {
                        IconButton(
                            onClick = { menuExpanded = true },
                            modifier = Modifier.size(48.dp),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_more_vert),
                                contentDescription = "More options for episode ${episode.number}",
                                tint = AnimaColors.TextPrimary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        EpisodeOptionsMenu(
                            expanded = menuExpanded,
                            episode = episode,
                            hasDownload = download != null,
                            onDismiss = { menuExpanded = false },
                            onMarkWatchedToggle = onMarkWatchedToggle,
                            onMarkPreviousWatched = onMarkPreviousWatched,
                            onPlayWithSpecificServer = onPlayWithSpecificServer,
                            onPlayFromStart = onPlayFromStart,
                            onDeleteDownload = onDeleteDownload,
                            onShareEpisode = onShareEpisode,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EpisodeThumbnail(
    episode: MergedEpisode,
    fallbackThumbnail: String?,
    progress: Float,
    artworkAlpha: Float,
    spoilerHidden: Boolean,
) {
    val thumbShape = RoundedCornerShape(8.dp)
    Box(
        modifier = Modifier
            .width(152.dp)
            .aspectRatio(16f / 9f)
            .clip(thumbShape)
            .background(AnimaColors.SurfaceLow)
            .border(0.5.dp, AnimaColors.HairlineBorder, thumbShape),
    ) {
        AnimaAsyncImage(
            url = episode.thumbnail ?: fallbackThumbnail,
            contentDescription = if (spoilerHidden) {
                "Episode ${episode.number} thumbnail hidden to avoid spoilers"
            } else {
                episode.displayTitle
            },
            exactSize = true,
            modifier = Modifier
                .fillMaxSize()
                .alpha(artworkAlpha)
                .then(if (spoilerHidden) Modifier.blur(18.dp) else Modifier),
        )
        if (spoilerHidden) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    // Modifier.blur is a no-op below API 31, so pre-31 devices
                    // need a near-opaque scrim to actually hide the thumbnail.
                    .background(
                        Color.Black.copy(
                            alpha = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) 0.45f else 0.92f,
                        ),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "Spoiler hidden",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = AnimaColors.TextPrimary,
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
                .align(Alignment.BottomCenter)
                .background(
                    Brush.verticalGradient(
                        0.0f to Color.Transparent,
                        1.0f to Color.Black.copy(alpha = 0.72f),
                    ),
                ),
        )

        if (!episode.isReleased) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(4.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color(0xD91A1610))
                    .border(0.75.dp, AnimaColors.SemanticFiller.copy(alpha = 0.5f), RoundedCornerShape(4.dp))
                    .padding(horizontal = 5.dp, vertical = 2.dp),
            ) {
                Text(
                    text = "UPCOMING",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = AnimaColors.SemanticFiller,
                )
            }
        }

        episode.durationSeconds?.takeIf { it > 0 && episode.isReleased }?.let { secs ->
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Color(0xCC000000))
                    .padding(horizontal = 5.dp, vertical = 1.dp),
            ) {
                Text(
                    text = "${secs / 60}m",
                    style = MaterialTheme.typography.labelSmall,
                    color = AnimaColors.TextPrimary,
                )
            }
        }

        if (progress > 0f) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .height(2.dp)
                    .background(Color.White.copy(alpha = 0.24f)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progress)
                        .fillMaxHeight()
                        .background(AnimaColors.PrimaryAccent),
                )
            }
        }
    }
}
