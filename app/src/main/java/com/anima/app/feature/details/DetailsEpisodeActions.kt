package com.anima.app.feature.details

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.anima.app.R
import com.anima.app.core.data.DownloadEntity
import com.anima.app.core.data.MergedEpisode
import com.anima.app.core.designsystem.theme.AnimaColors
import com.anima.app.core.model.DownloadStatus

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
            // One signal per fact: audio text only (no duplicate CC icon),
            // filler coloured separately so audio stays legible.
            Text(
                text = if (episode.isDubAvailable) "SUB | DUB" else "SUB",
                style = MaterialTheme.typography.labelSmall,
                color = AnimaColors.TextSecondary,
            )
            if (episode.isFiller) {
                Text(
                    text = "Filler",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = AnimaColors.SemanticFiller,
                )
            }
            if (dlStatus == DownloadStatus.COMPLETED) {
                Text(
                    text = "OFFLINE",
                    style = MaterialTheme.typography.labelSmall,
                    color = AnimaColors.SemanticAiring,
                )
            } else if (episode.isWatched && !episode.isInProgress) {
                Icon(
                    painter = painterResource(R.drawable.ic_check),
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
                    painter = painterResource(R.drawable.ic_check),
                    contentDescription = "Downloaded offline",
                    tint = AnimaColors.SemanticAiring,
                    modifier = Modifier.size(18.dp),
                )
            }
            DownloadStatus.PAUSED -> {
                Icon(
                    painter = painterResource(R.drawable.ic_download),
                    contentDescription = "Resume episode $episodeNumber download",
                    tint = AnimaColors.TextMuted,
                    modifier = Modifier.size(18.dp),
                )
            }
            DownloadStatus.FAILED -> {
                Icon(
                    painter = painterResource(R.drawable.ic_refresh),
                    contentDescription = "Retry episode $episodeNumber download",
                    tint = AnimaColors.SemanticFiller,
                    modifier = Modifier.size(18.dp),
                )
            }
            null -> {
                Icon(
                    painter = painterResource(R.drawable.ic_download),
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
            iconRes = R.drawable.ic_check,
            tint = AnimaColors.TextPrimary,
            onClick = { onDismiss(); onMarkWatchedToggle() },
        )
        if (episode.number > 1) {
            EpisodeMenuActionItem(
                text = "Mark All Previous Watched",
                iconRes = R.drawable.ic_check,
                tint = AnimaColors.TextSecondary,
                onClick = { onDismiss(); onMarkPreviousWatched() },
            )
        }
        if (episode.isReleased) EpisodeMenuActionItem(
            text = "Play with Specific Server",
            iconRes = R.drawable.ic_player_server,
            tint = AnimaColors.TextPrimary,
            onClick = { onDismiss(); onPlayWithSpecificServer() },
        )
        if (episode.isReleased) EpisodeMenuActionItem(
            text = "Play from Beginning",
            iconRes = R.drawable.ic_play,
            tint = AnimaColors.TextPrimary,
            onClick = { onDismiss(); onPlayFromStart() },
        )
        if (hasDownload) {
            EpisodeMenuActionItem(
                text = "Delete Download",
                iconRes = R.drawable.ic_delete,
                tint = AnimaColors.SemanticError,
                textColor = AnimaColors.SemanticError,
                onClick = { onDismiss(); onDeleteDownload() },
            )
        }
        EpisodeMenuActionItem(
            text = "Share Episode",
            iconRes = R.drawable.ic_share,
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
