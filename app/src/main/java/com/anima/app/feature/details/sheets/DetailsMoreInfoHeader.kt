package com.anima.app.feature.details.sheets

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.anima.app.core.designsystem.components.AnimaAsyncImage
import com.anima.app.core.designsystem.components.AnimaTitleLogo
import com.anima.app.core.designsystem.theme.AnimaColors
import com.anima.app.core.model.AnimeMeta

private val InfoStarGold = Color(0xFFF5C518)

@Composable
internal fun MoreDetailsIdentityHeader(
    detail: AnimeMeta,
    canonicalTitle: String,
    quickSpecLine: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 20.dp, top = 18.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .width(88.dp)
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(10.dp))
                .background(Color.White.copy(alpha = 0.06f)),
        ) {
            AnimaAsyncImage(
                url = detail.poster ?: detail.banner,
                contentDescription = canonicalTitle,
                alignment = Alignment.TopCenter,
                enableCrossfade = true,
                modifier = Modifier.fillMaxSize(),
            )
        }

        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (!detail.logoUrl.isNullOrBlank()) {
                AnimaTitleLogo(
                    logoUrl = detail.logoUrl,
                    fallbackTitle = canonicalTitle,
                    maxHeight = 40.dp,
                    maxWidthFraction = 0.92f,
                    alignment = Alignment.CenterStart,
                    textStyle = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    maxLines = 2,
                )
            } else {
                Text(
                    text = canonicalTitle,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = AnimaColors.TextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (detail.displayTitle != canonicalTitle) {
                Text(
                    text = detail.displayTitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = AnimaColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (quickSpecLine.isNotBlank()) {
                Text(
                    text = quickSpecLine,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                    color = AnimaColors.TextMuted,
                )
            }
        }
    }
}

@Composable
internal fun MoreDetailsMetricsCard(
    scoreText: String?,
    popularityText: String?,
    durationText: String?,
) {
    if (scoreText == null && popularityText == null && durationText == null) return
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White.copy(alpha = 0.06f))
            .border(0.5.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(14.dp))
            .padding(vertical = 14.dp, horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (scoreText != null) {
            MetricStatColumn("★ $scoreText", "Score", InfoStarGold, Modifier.weight(1f))
        }
        if (popularityText != null) {
            MetricStatColumn(popularityText, "Members", AnimaColors.TextPrimary, Modifier.weight(1f))
        }
        if (durationText != null) {
            MetricStatColumn(durationText, "Runtime", AnimaColors.TextPrimary, Modifier.weight(1f))
        }
    }
}

@Composable
internal fun MetricStatColumn(
    value: String,
    label: String,
    valueColor: Color,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium.copy(
                fontWeight = FontWeight.Bold,
                fontFeatureSettings = "tnum",
            ),
            color = valueColor,
            maxLines = 1,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = AnimaColors.TextMuted,
            maxLines = 1,
        )
    }
}
