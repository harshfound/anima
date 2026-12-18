package com.anima.app.feature.details.sheets

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anima.app.core.designsystem.components.AnimaAsyncImage
import com.anima.app.core.designsystem.components.AnimaIcons
import com.anima.app.core.designsystem.theme.AnimaColors
import com.anima.app.core.designsystem.theme.animaPressScale
import com.anima.app.core.model.MergedEpisode
import com.anima.app.core.model.StreamFormat
import com.anima.app.core.model.StreamPresentation
import com.anima.app.core.playback.StreamFormatting
import com.anima.app.feature.details.state.DownloadStreamCandidate
import com.anima.app.feature.details.state.EpisodeDownloadPickerState
import java.util.Locale

@Composable
internal fun CategoryTabItem(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .defaultMinSize(minHeight = 44.dp)
            .animaPressScale(pressedScale = 0.97f, onClick = onClick)
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            ),
            color = if (selected) AnimaColors.TextPrimary else AnimaColors.TextMuted,
            maxLines = 1,
        )
        Box(
            modifier = Modifier
                .width(32.dp)
                .height(2.5.dp)
                .clip(CircleShape)
                .background(if (selected) AnimaColors.PrimaryAccent else Color.Transparent),
        )
    }
}

@Composable
internal fun EpisodeDownloadStillHeader(
    episode: MergedEpisode,
    thumbUrl: String?,
    subtitleCount: Int,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(16f / 7.2f)
            .background(AnimaColors.SurfaceLow),
    ) {
        if (!thumbUrl.isNullOrBlank()) {
            AnimaAsyncImage(
                url = thumbUrl,
                contentDescription = episode.displayTitle,
                enableCrossfade = true,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to Color.Transparent,
                        0.35f to Color.Black.copy(alpha = 0.28f),
                        1.0f to Color.Black.copy(alpha = 0.88f),
                    ),
                ),
        )
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = buildList {
                    add("EPISODE ${episode.number}")
                    episode.durationSeconds?.takeIf { it >= 60 }?.let { add("${it / 60} MIN") }
                    if (subtitleCount > 0) add("$subtitleCount SUBS")
                }.joinToString(" · "),
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.6.sp,
                ),
                color = AnimaColors.TextSecondary,
            )
            Text(
                text = episode.displayTitle,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = AnimaColors.TextPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            episode.synopsis?.takeIf { it.isNotBlank() }?.let { syn ->
                Text(
                    text = syn,
                    style = MaterialTheme.typography.bodySmall.copy(lineHeight = 17.sp),
                    color = AnimaColors.TextSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
    }
}

@Composable
internal fun DownloadPickerEmptyState(
    picker: EpisodeDownloadPickerState,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
    ) {
        Text(
            text = when {
                picker.noStreamAddonsConfigured -> "No streaming extensions enabled"
                picker.candidates.isNotEmpty() -> "No sources match this filter"
                else -> picker.errorMessage ?: "No downloadable streams available"
            },
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = AnimaColors.TextPrimary,
        )
        Text(
            text = when {
                picker.noStreamAddonsConfigured -> "Enable a video extension in Settings -> Extensions to download episodes."
                picker.candidates.isNotEmpty() -> "Switch Sub/Dub tabs or select All Qualities."
                else -> "Try again later or switch audio category."
            },
            style = MaterialTheme.typography.bodySmall,
            color = AnimaColors.TextSecondary,
        )
    }
}

@Composable
internal fun DownloadStreamCandidateRow(
    candidate: DownloadStreamCandidate,
    isBestPick: Boolean,
    subtitleCount: Int,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(12.dp)
    val src = candidate.source
    val provider = StreamFormatting.addonDisplayName(candidate.addonName, src.addonId)
    val serverName = StreamFormatting.formatStreamTitle(src)
    val quality = src.quality.ifBlank { "Auto" }
    val formatTag = when (src.format) {
        StreamFormat.MP4 -> "MP4"
        StreamFormat.HLS -> "HLS"
        StreamFormat.DASH -> "DASH"
    }
    val subText = candidate.subtitleSummary ?: when {
        src.presentation == StreamPresentation.HARDSUB -> "Hardsub"
        src.presentation == StreamPresentation.DUB -> "Dub Audio"
        subtitleCount > 0 -> "$subtitleCount subs"
        else -> null
    }
    val metaLine = listOfNotNull(
        quality,
        src.category.name,
        formatTag,
        subText?.takeIf { it.isNotBlank() },
        candidate.sizeLabel?.takeIf { it.isNotBlank() },
    ).joinToString("  ·  ")

    val containerModifier = if (isBestPick) {
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Color.White.copy(alpha = 0.11f))
            .border(1.dp, AnimaColors.PrimaryAccent.copy(alpha = 0.50f), shape)
    } else {
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Color.White.copy(alpha = 0.055f))
    }

    Row(
        modifier = containerModifier
            .animaPressScale(pressedScale = 0.98f, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (isBestPick) {
                    Text(
                        text = "RECOMMENDED",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.6.sp,
                        ),
                        color = AnimaColors.SemanticAiring,
                    )
                    Text("·", style = MaterialTheme.typography.labelSmall, color = AnimaColors.TextMuted)
                }
                Text(
                    text = provider.uppercase(Locale.US),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.5.sp,
                    ),
                    color = AnimaColors.TextMuted,
                    maxLines = 1,
                )
            }
            Text(
                text = serverName,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = AnimaColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = metaLine,
                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                color = AnimaColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(if (isBestPick) AnimaColors.PrimaryAccent else Color.White.copy(alpha = 0.10f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(AnimaIcons.Download),
                contentDescription = "Download from $serverName",
                tint = if (isBestPick) AnimaColors.OnPrimary else AnimaColors.TextPrimary,
                modifier = Modifier.size(17.dp),
            )
        }
    }
}
