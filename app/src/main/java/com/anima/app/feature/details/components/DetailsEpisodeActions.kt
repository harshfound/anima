package com.anima.app.feature.details.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.unit.dp
import com.anima.app.core.data.DownloadEntity
import com.anima.app.core.designsystem.components.AnimaIcons
import com.anima.app.core.designsystem.theme.AnimaColors
import com.anima.app.core.model.DownloadStatus
import com.anima.app.core.model.MergedEpisode

@Composable
internal fun EpisodeAiringBanner(
    titleText: String,
    etaText: String,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(AnimaColors.SemanticAiring.copy(alpha = 0.11f))
            .border(0.5.dp, AnimaColors.SemanticAiring.copy(alpha = 0.30f), RoundedCornerShape(12.dp))
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(AnimaColors.SemanticAiring),
            )
            Text(
                text = titleText,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = AnimaColors.TextPrimary,
            )
        }
        Text(
            text = "in $etaText",
            style = MaterialTheme.typography.labelLarge.copy(
                fontWeight = FontWeight.Bold,
                fontFeatureSettings = "tnum",
            ),
            color = AnimaColors.SemanticAiring,
        )
    }
}

@Composable
internal fun EpisodeRowBadges(
    episode: MergedEpisode,
    dlStatus: DownloadStatus?,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (!episode.isReleased) {
            Text(
                text = episode.releaseNote ?: "Not Released",
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.Medium,
                color = AnimaColors.SemanticFiller,
            )
        } else {
            val audioBadge = if (episode.isDubAvailable) "SUB | DUB" else "SUB"
            Text(
                text = if (episode.isFiller) "$audioBadge · Filler" else audioBadge,
                style = MaterialTheme.typography.labelSmall,
                color = if (episode.isFiller) AnimaColors.SemanticFiller else AnimaColors.TextSecondary,
            )
            Icon(
                painter = painterResource(AnimaIcons.ClosedCaption),
                contentDescription = "Subtitles",
                tint = AnimaColors.TextSecondary,
                modifier = Modifier.size(14.dp),
            )
            if (dlStatus == DownloadStatus.COMPLETED) {
                Text(
                    text = "OFFLINE",
                    style = MaterialTheme.typography.labelSmall,
                    color = AnimaColors.SemanticAiring,
                )
            } else if (episode.isWatched && !episode.isInProgress) {
                Icon(
                    painter = painterResource(AnimaIcons.Check),
                    contentDescription = "Watched",
                    tint = AnimaColors.SemanticAiring,
                    modifier = Modifier.size(13.dp),
                )
            }
        }
    }
}

@Composable
internal fun EpisodeDownloadActionButton(
    episodeNumber: Int,
    download: DownloadEntity?,
    dlStatus: DownloadStatus?,
    onClick: () -> Unit,
) {
    IconButton(
        onClick = onClick,
        modifier = Modifier.size(48.dp),
    ) {
        when (dlStatus) {
            DownloadStatus.DOWNLOADING -> {
                CircularProgressIndicator(
                    progress = { (download?.progressFraction ?: 0.05f).coerceIn(0.05f, 1f) },
                    color = AnimaColors.PrimaryAccent,
                    trackColor = AnimaColors.SurfaceHigh,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(18.dp),
                )
            }
            DownloadStatus.QUEUED -> {
                CircularProgressIndicator(
                    color = AnimaColors.TextSecondary,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(16.dp),
                )
            }
            DownloadStatus.COMPLETED -> {
                Icon(
                    painter = painterResource(AnimaIcons.Check),
                    contentDescription = "Downloaded offline",
                    tint = AnimaColors.SemanticAiring,
                    modifier = Modifier.size(18.dp),
                )
            }
            DownloadStatus.PAUSED -> {
                Icon(
                    painter = painterResource(AnimaIcons.Download),
                    contentDescription = "Resume episode $episodeNumber download",
                    tint = AnimaColors.TextMuted,
                    modifier = Modifier.size(18.dp),
                )
            }
            DownloadStatus.FAILED -> {
                Icon(
                    painter = painterResource(AnimaIcons.Refresh),
                    contentDescription = "Retry episode $episodeNumber download",
                    tint = AnimaColors.SemanticFiller,
                    modifier = Modifier.size(18.dp),
                )
            }
            null -> {
                Icon(
                    painter = painterResource(AnimaIcons.Download),
                    contentDescription = "Download episode $episodeNumber",
                    tint = AnimaColors.TextPrimary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
internal fun EpisodeOptionsMenu(
    expanded: Boolean,
    episode: MergedEpisode,
    hasDownload: Boolean,
    onDismiss: () -> Unit,
    onMarkWatchedToggle: () -> Unit,
    onMarkPreviousWatched: () -> Unit,
    onPlayWithSpecificServer: () -> Unit,
    onPlayFromStart: () -> Unit,
    onDeleteDownload: () -> Unit,
    onShareEpisode: () -> Unit,
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        containerColor = AnimaColors.SurfaceLow,
    ) {
        EpisodeMenuActionItem(
            text = if (episode.isWatched) "Mark as Unwatched" else "Mark as Watched",
            iconRes = AnimaIcons.Check,
            tint = AnimaColors.TextPrimary,
            onClick = { onDismiss(); onMarkWatchedToggle() },
        )
        if (episode.number > 1) {
            EpisodeMenuActionItem(
                text = "Mark All Previous Watched",
                iconRes = AnimaIcons.Check,
                tint = AnimaColors.TextSecondary,
                onClick = { onDismiss(); onMarkPreviousWatched() },
            )
        }
        EpisodeMenuActionItem(
            text = "Play with Specific Server",
            iconRes = AnimaIcons.Server,
            tint = AnimaColors.TextPrimary,
            onClick = { onDismiss(); onPlayWithSpecificServer() },
        )
        EpisodeMenuActionItem(
            text = "Play from Beginning",
            iconRes = AnimaIcons.Play,
            tint = AnimaColors.TextPrimary,
            onClick = { onDismiss(); onPlayFromStart() },
        )
        if (hasDownload) {
            EpisodeMenuActionItem(
                text = "Delete Download",
                iconRes = AnimaIcons.Delete,
                tint = AnimaColors.SemanticError,
                textColor = AnimaColors.SemanticError,
                onClick = { onDismiss(); onDeleteDownload() },
            )
        }
        EpisodeMenuActionItem(
            text = "Share Episode",
            iconRes = AnimaIcons.Share,
            tint = AnimaColors.TextPrimary,
            onClick = { onDismiss(); onShareEpisode() },
        )
    }
}

@Composable
private fun EpisodeMenuActionItem(
    text: String,
    iconRes: Int,
    tint: Color,
    textColor: Color = AnimaColors.TextPrimary,
    onClick: () -> Unit,
) {
    DropdownMenuItem(
        text = {
            Text(text = text, style = MaterialTheme.typography.bodyMedium, color = textColor)
        },
        leadingIcon = {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(16.dp),
            )
        },
        onClick = onClick,
    )
}
