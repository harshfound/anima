package com.anima.app.feature.library

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material3.LinearProgressIndicator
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
import com.anima.app.core.common.Formatters
import com.anima.app.core.data.DownloadEntity
import com.anima.app.core.designsystem.components.AnimaAsyncImage
import com.anima.app.core.designsystem.components.AnimaIcons
import com.anima.app.core.designsystem.theme.AnimaColors
import com.anima.app.core.model.DownloadStatus
import java.util.Locale

@Composable
internal fun ActiveDownloadRowCard(
    entry: DownloadEntity,
    onTogglePauseRetry: () -> Unit,
    onCancelClick: () -> Unit,
) {
    val shape = RoundedCornerShape(14.dp)
    val dlStatus = DownloadStatus.fromWire(entry.status)
    val statusText = formatActiveDownloadStatus(entry, dlStatus)
    val borderColor = when (dlStatus) {
        DownloadStatus.DOWNLOADING -> AnimaColors.SemanticAiring.copy(alpha = 0.35f)
        DownloadStatus.FAILED -> AnimaColors.SemanticError.copy(alpha = 0.35f)
        else -> Color.White.copy(alpha = 0.10f)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Color.White.copy(alpha = 0.055f))
            .border(0.65.dp, borderColor, shape)
            .padding(start = 10.dp, top = 10.dp, bottom = 10.dp, end = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .width(76.dp)
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(AnimaColors.Surface),
            ) {
                AnimaAsyncImage(
                    url = entry.thumbnailUrl ?: entry.posterUrl,
                    contentDescription = entry.animeTitle,
                    alignment = Alignment.TopCenter,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = entry.animeTitle,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = AnimaColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "Ep ${entry.episodeNumber} · ${entry.category.uppercase(Locale.US)}${entry.episodeTitle?.let { " · $it" }.orEmpty()}",
                    style = MaterialTheme.typography.bodySmall,
                    color = AnimaColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = when (dlStatus) {
                        DownloadStatus.FAILED -> AnimaColors.SemanticError
                        DownloadStatus.DOWNLOADING -> AnimaColors.SemanticAiring
                        else -> AnimaColors.TextMuted
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.10f))
                    .border(0.5.dp, Color.White.copy(alpha = 0.22f), CircleShape)
                    .clickable(onClick = onTogglePauseRetry),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(
                        when (dlStatus) {
                            DownloadStatus.DOWNLOADING, DownloadStatus.QUEUED -> AnimaIcons.Pause
                            DownloadStatus.FAILED -> AnimaIcons.Refresh
                            else -> AnimaIcons.Play
                        },
                    ),
                    contentDescription = "Pause or resume ${entry.animeTitle}",
                    tint = AnimaColors.TextPrimary,
                    modifier = Modifier.size(16.dp),
                )
            }

            IconButton(onClick = onCancelClick, modifier = Modifier.size(48.dp)) {
                Icon(
                    painter = painterResource(AnimaIcons.Delete),
                    contentDescription = "Cancel download",
                    tint = AnimaColors.TextMuted,
                    modifier = Modifier.size(16.dp),
                )
            }
        }

        if (dlStatus == DownloadStatus.DOWNLOADING || dlStatus == DownloadStatus.PAUSED || dlStatus == DownloadStatus.QUEUED) {
            LinearProgressIndicator(
                progress = { entry.progressFraction.coerceIn(0f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(end = 4.dp)
                    .height(3.5.dp)
                    .clip(RoundedCornerShape(999.dp)),
                color = if (dlStatus == DownloadStatus.DOWNLOADING) AnimaColors.SemanticAiring else AnimaColors.TextMuted,
                trackColor = Color.White.copy(alpha = 0.12f),
            )
        }
    }
}

private fun formatActiveDownloadStatus(entry: DownloadEntity, dlStatus: DownloadStatus): String =
    when (dlStatus) {
        DownloadStatus.DOWNLOADING -> {
            val pct = (entry.progressFraction * 100f).toInt().coerceIn(0, 100)
            val sizeText = Formatters.formatBytes(entry.bytesDownloaded)
            val speedSuffix = entry.errorMessage?.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty()
            if (entry.contentLengthBytes > 0L) {
                "$pct% · $sizeText / ${Formatters.formatBytes(entry.contentLengthBytes)}$speedSuffix"
            } else {
                "$pct% · $sizeText$speedSuffix"
            }
        }
        DownloadStatus.QUEUED -> "Queued for transfer"
        DownloadStatus.PAUSED -> "Paused · ${(entry.progressFraction * 100f).toInt()}%"
        DownloadStatus.FAILED -> entry.errorMessage ?: "Transfer failed — tap to retry"
        DownloadStatus.COMPLETED -> Formatters.formatBytes(entry.bytesDownloaded)
    }
