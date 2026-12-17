package com.anima.app.feature.details

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anima.app.R
import com.anima.app.core.designsystem.theme.AnimaColors
import com.anima.app.core.designsystem.theme.animaPressScale
import com.anima.app.core.model.StreamFormat
import com.anima.app.core.model.StreamPresentation
import com.anima.app.core.playback.StreamLabelSanitizer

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
internal fun QualityFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .defaultMinSize(minWidth = 44.dp, minHeight = 36.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(if (selected) AnimaColors.PrimaryAccent else Color.White.copy(alpha = 0.08f))
            .animaPressScale(pressedScale = 0.95f, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            ),
            color = if (selected) AnimaColors.OnPrimary else AnimaColors.TextPrimary,
            maxLines = 1,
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
    val provider = StreamLabelSanitizer.addonDisplayName(candidate.addonName, src.addonId)
    val serverName = StreamLabelSanitizer.formatStreamTitle(src)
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
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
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
                    Text(
                        text = "·",
                        style = MaterialTheme.typography.labelSmall,
                        color = AnimaColors.TextMuted,
                    )
                }
                Text(
                    text = provider.uppercase(),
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
                painter = painterResource(R.drawable.ic_download),
                contentDescription = "Download from $serverName",
                tint = if (isBestPick) AnimaColors.OnPrimary else AnimaColors.TextPrimary,
                modifier = Modifier.size(17.dp),
            )
        }
    }
}
