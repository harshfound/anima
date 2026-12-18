package com.anima.app.feature.details.components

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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anima.app.core.designsystem.components.AnimaAsyncImage
import com.anima.app.core.designsystem.components.AnimaIcons
import com.anima.app.core.designsystem.theme.AnimaColors
import com.anima.app.feature.details.state.SeasonRelationChip
import java.util.Locale

@Composable
internal fun SectionLedgerHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
        color = AnimaColors.TextPrimary,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 6.dp),
    )
}

@Composable
internal fun SeasonPosterLedgerRow(season: SeasonRelationChip, onClick: () -> Unit) {
    val active = season.isCurrent
    val badge = season.shortSeasonLabel
    val subLine = remember(season.year, season.episodeCount) {
        val epCountText = season.episodeCount?.takeIf { it > 0 }?.let { if (it == 1) "1 Episode" else "$it Episodes" }
        listOfNotNull(season.year?.toString(), epCountText).joinToString(" · ")
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White.copy(alpha = if (active) 0.12f else 0.06f))
            .border(
                width = if (active) 0.9.dp else 0.5.dp,
                color = if (active) AnimaColors.PrimaryAccent.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.11f),
                shape = RoundedCornerShape(14.dp),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = Modifier.width(54.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(8.dp)).background(AnimaColors.SurfaceLow)) {
            if (!season.poster.isNullOrBlank()) {
                AnimaAsyncImage(url = season.poster, contentDescription = season.label, alignment = Alignment.TopCenter, enableCrossfade = true, modifier = Modifier.fillMaxSize())
            }
        }

        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            if (!badge.isNullOrBlank()) {
                Text(
                    text = badge.uppercase(Locale.US),
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp),
                    color = if (active) AnimaColors.PrimaryAccent else AnimaColors.TextMuted,
                )
            }
            Text(
                text = season.label,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold),
                color = AnimaColors.TextPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (subLine.isNotBlank()) {
                Text(subLine, style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"), color = AnimaColors.TextSecondary, maxLines = 1)
            }
        }

        Icon(
            painter = painterResource(if (active) AnimaIcons.Check else AnimaIcons.ChevronRight),
            contentDescription = if (active) "Active season" else "Switch to ${season.label}",
            tint = if (active) AnimaColors.PrimaryAccent else AnimaColors.TextSecondary,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
internal fun EpisodeRangeLedgerRow(displayLabel: String, episodeCount: Int, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .padding(horizontal = 20.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White.copy(alpha = if (selected) 0.12f else 0.06f))
            .border(
                width = if (selected) 0.9.dp else 0.5.dp,
                color = if (selected) AnimaColors.PrimaryAccent.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.10f),
                shape = RoundedCornerShape(12.dp),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = displayLabel,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium),
            color = if (selected) AnimaColors.PrimaryAccent else AnimaColors.TextPrimary,
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(if (episodeCount == 1) "1 ep" else "$episodeCount eps", style = MaterialTheme.typography.bodySmall, color = AnimaColors.TextSecondary)
            if (selected) Icon(painterResource(AnimaIcons.Check), "Selected", tint = AnimaColors.PrimaryAccent, modifier = Modifier.size(16.dp))
        }
    }
}

@Composable
internal fun RelatedMediaLedgerRow(rel: SeasonRelationChip, onClick: () -> Unit) {
    val cleanMeta = remember(rel.metaLine, rel.episodeCount, rel.year, rel.relationBadge) {
        val kind = rel.relationBadge?.replace('_', ' ')
        val countLabel = rel.episodeCount?.takeIf { it > 0 }?.let { if (it == 1) "Film" else "$it Eps" }
        listOfNotNull(rel.year?.toString(), kind, countLabel)
            .distinctBy { it.lowercase(Locale.US) }
            .joinToString(" · ")
            .ifBlank { rel.metaLine.orEmpty().replace("1 Eps", "1 Ep") }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White.copy(alpha = 0.06f))
            .border(0.5.dp, Color.White.copy(alpha = 0.11f), RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = Modifier.width(54.dp).aspectRatio(2f / 3f).clip(RoundedCornerShape(8.dp)).background(AnimaColors.SurfaceLow)) {
            AnimaAsyncImage(url = rel.poster, contentDescription = rel.label, enableCrossfade = true, modifier = Modifier.fillMaxSize())
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(rel.label, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = AnimaColors.TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (cleanMeta.isNotBlank()) Text(cleanMeta, style = MaterialTheme.typography.bodySmall, color = AnimaColors.TextSecondary, maxLines = 1)
        }
        Icon(painterResource(AnimaIcons.ChevronRight), "Open ${rel.label}", tint = AnimaColors.TextSecondary, modifier = Modifier.size(18.dp))
    }
}

@Composable
internal fun EpisodeJumpBar(epInput: String, totalEpisodes: Int, onInputChange: (String) -> Unit, onJump: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .defaultMinSize(minHeight = 48.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Color.White.copy(alpha = 0.07f))
                .border(0.5.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(12.dp))
                .padding(horizontal = 14.dp, vertical = 11.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (epInput.isEmpty()) Text("Jump to episode (1–$totalEpisodes)", style = MaterialTheme.typography.bodySmall, color = AnimaColors.TextMuted)
            BasicTextField(
                value = epInput, onValueChange = onInputChange, singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = AnimaColors.TextPrimary),
                cursorBrush = SolidColor(AnimaColors.PrimaryAccent),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { onJump() }),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Button(
            onClick = onJump, enabled = epInput.isNotBlank(), modifier = Modifier.height(48.dp), shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = AnimaColors.PrimaryAccent, contentColor = AnimaColors.OnPrimary,
                disabledContainerColor = Color.White.copy(alpha = 0.08f), disabledContentColor = AnimaColors.TextMuted,
            ),
        ) {
            Text("Jump", style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold))
        }
    }
}
