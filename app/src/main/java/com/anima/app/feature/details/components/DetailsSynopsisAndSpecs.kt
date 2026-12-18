package com.anima.app.feature.details.components

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anima.app.core.designsystem.components.AnimaIcons
import com.anima.app.core.designsystem.theme.AnimaColors
import com.anima.app.core.model.AnimeMeta
import com.anima.app.core.model.AnimeStatus
import java.util.Locale

@Composable
internal fun ExpandableSynopsisBlock(
    text: String,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    var hasOverflow by remember(text) { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow,
                ),
            )
            .clickable(enabled = hasOverflow || expanded, onClick = onToggle),
        horizontalAlignment = Alignment.Start,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 21.sp),
            color = AnimaColors.TextPrimary.copy(alpha = 0.88f),
            maxLines = if (expanded) Int.MAX_VALUE else 3,
            overflow = TextOverflow.Ellipsis,
            onTextLayout = { result ->
                if (!expanded) {
                    hasOverflow = result.hasVisualOverflow
                }
            },
        )
        if (hasOverflow || expanded) {
            Row(
                modifier = Modifier
                    .padding(top = 4.dp)
                    .heightIn(min = 44.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = if (expanded) "Show less" else "Show more",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = AnimaColors.TextSecondary,
                )
                Icon(
                    painter = painterResource(
                        if (expanded) AnimaIcons.ChevronLeft else AnimaIcons.ChevronDown,
                    ),
                    contentDescription = null,
                    tint = AnimaColors.TextSecondary,
                    modifier = Modifier
                        .size(14.dp)
                        .then(if (expanded) Modifier.graphicsLayer { rotationZ = 90f } else Modifier),
                )
            }
        }
    }
}

@Composable
internal fun EditorialQuickSpecsLedger(
    detail: AnimeMeta,
    fallbackDetail: AnimeMeta,
    onMoreInfoClick: () -> Unit,
) {
    val primaryStudios = remember(detail.studios, fallbackDetail.studios) {
        val list = detail.studios.ifEmpty { fallbackDetail.studios }
        list.sortedByDescending { it.isAnimationStudio }
            .map { it.name.trim() }
            .filter { it.isNotBlank() }
            .distinctBy { it.lowercase(Locale.US) }
            .take(2)
            .joinToString(", ")
    }
    val broadcastText = remember(detail, fallbackDetail) {
        val src = detail.takeIf { it.season != null || it.year != null } ?: fallbackDetail
        val seasonName = src.season?.name?.lowercase(Locale.US)?.replaceFirstChar(Char::uppercase)
        val yr = src.year?.toString()
        val timePart = listOfNotNull(seasonName, yr).joinToString(" ").takeIf { it.isNotBlank() }
        val statusName = src.status.takeIf { it != AnimeStatus.UNKNOWN }?.name
            ?.lowercase(Locale.US)
            ?.replace('_', ' ')
            ?.replaceFirstChar(Char::uppercase)
        listOfNotNull(timePart, statusName).joinToString(" · ").takeIf { it.isNotBlank() }
    }
    val formatSpecs = remember(detail, fallbackDetail) {
        val ep = detail.episodeCount ?: fallbackDetail.episodeCount
        val dur = detail.durationMinutes ?: fallbackDetail.durationMinutes
        val srcMat = (detail.sourceMaterial ?: fallbackDetail.sourceMaterial)
            ?.lowercase(Locale.US)
            ?.replace('_', ' ')
            ?.replaceFirstChar(Char::uppercase)
        buildList {
            ep?.takeIf { it > 0 }?.let { add(if (it == 1) "1 Ep" else "$it Eps") }
            dur?.takeIf { it > 0 }?.let { add("${it}m") }
            srcMat?.takeIf { it.isNotBlank() }?.let { add(it) }
        }.joinToString(" · ").takeIf { it.isNotBlank() }
    }

    val rows = remember(primaryStudios, broadcastText, formatSpecs) {
        buildList {
            if (primaryStudios.isNotBlank()) add("Studio" to primaryStudios)
            if (!broadcastText.isNullOrBlank()) add("Release" to broadcastText)
            if (!formatSpecs.isNullOrBlank()) add("Details" to formatSpecs)
        }
    }
    if (rows.isEmpty()) return

    InfoLedgerList(
        rows = rows,
        verticalAlignment = Alignment.CenterVertically,
        valueMaxLines = 1,
        onClick = onMoreInfoClick,
    )
}

@Composable
internal fun InfoLedgerList(
    rows: List<Pair<String, String>>,
    verticalAlignment: Alignment.Vertical = Alignment.Top,
    valueMaxLines: Int = Int.MAX_VALUE,
    onClick: (() -> Unit)? = null,
) {
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Color.White.copy(alpha = 0.06f))
            .border(0.5.dp, Color.White.copy(alpha = 0.12f), shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        rows.forEachIndexed { idx, (label, value) ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 11.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = verticalAlignment,
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                    color = AnimaColors.TextMuted,
                    modifier = Modifier.padding(end = 16.dp),
                )
                Text(
                    text = value,
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                    color = AnimaColors.TextPrimary,
                    textAlign = TextAlign.End,
                    maxLines = valueMaxLines,
                    overflow = if (valueMaxLines == Int.MAX_VALUE) TextOverflow.Clip else TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
            if (idx < rows.lastIndex) {
                HorizontalDivider(thickness = 0.5.dp, color = Color.White.copy(alpha = 0.08f))
            }
        }
    }
}
