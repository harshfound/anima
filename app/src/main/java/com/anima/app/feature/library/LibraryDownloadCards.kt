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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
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
import com.anima.app.core.common.Formatters
import com.anima.app.core.data.DownloadEntity
import com.anima.app.core.designsystem.components.AnimaAsyncImage
import com.anima.app.core.designsystem.components.AnimaIcons
import com.anima.app.core.designsystem.theme.AnimaColors
import java.util.Locale

@Composable
internal fun DownloadedAnimeGroupCard(
    group: DownloadedAnimeGroup,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onOpenAnime: () -> Unit,
    onDeleteAnime: () -> Unit,
    onPlayEpisode: (DownloadEntity) -> Unit,
    onDeleteEpisode: (DownloadEntity) -> Unit,
) {
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Color.White.copy(alpha = 0.055f))
            .border(0.65.dp, Color.White.copy(alpha = 0.11f), shape),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggleExpand)
                .padding(start = 10.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .width(56.dp)
                    .aspectRatio(2f / 3f)
                    .clip(RoundedCornerShape(9.dp))
                    .background(AnimaColors.Surface)
                    .clickable(onClick = onOpenAnime),
            ) {
                AnimaAsyncImage(
                    url = group.posterUrl,
                    contentDescription = group.animeTitle,
                    alignment = Alignment.TopCenter,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = group.animeTitle,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = AnimaColors.TextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(5.dp))
                            .background(AnimaColors.SemanticAiring.copy(alpha = 0.14f))
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = "OFFLINE READY",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp, fontWeight = FontWeight.Bold),
                            color = AnimaColors.SemanticAiring,
                        )
                    }
                    Text(
                        text = "${group.episodes.size} ep${if (group.episodes.size == 1) "" else "s"} · ${Formatters.formatBytes(group.totalBytes)}",
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = AnimaColors.TextSecondary,
                    )
                }
            }

            Icon(
                painter = painterResource(if (expanded) AnimaIcons.ChevronDown else AnimaIcons.ChevronRight),
                contentDescription = if (expanded) "Collapse" else "Expand",
                tint = AnimaColors.TextSecondary,
                modifier = Modifier.size(18.dp),
            )

            IconButton(onClick = onDeleteAnime, modifier = Modifier.size(48.dp)) {
                Icon(
                    painter = painterResource(AnimaIcons.Delete),
                    contentDescription = "Delete all episodes for ${group.animeTitle}",
                    tint = AnimaColors.TextMuted,
                    modifier = Modifier.size(17.dp),
                )
            }
        }

        if (expanded) {
            HorizontalDivider(thickness = 0.5.dp, color = Color.White.copy(alpha = 0.08f))
            group.episodes.forEachIndexed { idx, ep ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 52.dp)
                        .clickable { onPlayEpisode(ep) }
                        .padding(start = 12.dp, top = 6.dp, bottom = 6.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier.size(30.dp).clip(CircleShape).background(AnimaColors.PrimaryAccent),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(AnimaIcons.Play),
                            contentDescription = "Play offline",
                            tint = AnimaColors.OnPrimary,
                            modifier = Modifier.size(12.dp),
                        )
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Episode ${ep.episodeNumber}${ep.episodeTitle?.let { " · $it" }.orEmpty()}",
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                            color = AnimaColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "${ep.category.uppercase(Locale.US)} · ${ep.streamFormat.uppercase(Locale.US)} · ${Formatters.formatBytes(ep.bytesDownloaded)}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            color = AnimaColors.TextMuted,
                        )
                    }
                    IconButton(onClick = { onDeleteEpisode(ep) }, modifier = Modifier.size(48.dp)) {
                        Icon(
                            painter = painterResource(AnimaIcons.Delete),
                            contentDescription = "Delete episode ${ep.episodeNumber}",
                            tint = AnimaColors.TextMuted,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
                if (idx < group.episodes.lastIndex) {
                    HorizontalDivider(
                        thickness = 0.5.dp,
                        color = Color.White.copy(alpha = 0.05f),
                        modifier = Modifier.padding(horizontal = 12.dp),
                    )
                }
            }
        }
    }
}
