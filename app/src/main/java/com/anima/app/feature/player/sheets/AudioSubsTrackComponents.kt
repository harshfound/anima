package com.anima.app.feature.player.sheets

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anima.app.core.playback.SubtitleOption
import com.anima.app.core.playback.SubtitleTrackKind
import java.util.Locale

private val TrackSurfaceCard = Color(0xFF151515)
private val TrackSurfaceCardActive = Color(0xFF202020)
private val TrackPillBg = Color(0xFF222222)

internal fun subtitleFormatBadge(sub: SubtitleOption): String? = when {
    sub.kind == SubtitleTrackKind.SDH -> "SDH"
    sub.isAss -> "ASS"
    sub.externalTrack?.url?.contains(".vtt", ignoreCase = true) == true -> "VTT"
    sub.externalTrack?.url?.contains(".srt", ignoreCase = true) == true -> "SRT"
    else -> null
}

@Composable
internal fun SelectableTrackRow(
    label: String,
    subtitle: String? = null,
    badge: String? = null,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val subText = subtitle?.takeIf { it.isNotBlank() }
    val shape = RoundedCornerShape(10.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clip(shape)
            .background(if (selected) TrackSurfaceCardActive else TrackSurfaceCard)
            .then(if (selected) Modifier.border(1.dp, Color.White.copy(alpha = 0.28f), shape) else Modifier)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(
            modifier = Modifier.weight(1f).padding(end = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.5.sp),
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subText != null) {
                Text(
                    text = subText,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp),
                    color = Color.White.copy(alpha = 0.48f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!badge.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(TrackPillBg)
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = badge,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp, fontWeight = FontWeight.Medium),
                        color = Color.White.copy(alpha = 0.68f),
                    )
                }
            }
            if (selected) {
                Icon(Icons.Rounded.Check, contentDescription = "Selected", tint = Color.White, modifier = Modifier.size(16.dp))
            }
        }
    }
}

@Composable
internal fun SubtitleSyncStepper(delayMs: Long, onDelayChange: (Long) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(TrackSurfaceCard)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Subtitle Sync", style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.58f))
            Text(
                text = "%+.1fs".format(Locale.US, delayMs / 1000f),
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum", fontWeight = FontWeight.SemiBold),
                color = Color.White,
            )
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SyncStepButton("-0.5s", Modifier.weight(1f)) { onDelayChange((delayMs - 500L).coerceIn(-5_000L, 5_000L)) }
            SyncStepButton("-0.1s", Modifier.weight(1f)) { onDelayChange((delayMs - 100L).coerceIn(-5_000L, 5_000L)) }
            SyncStepButton("Reset", Modifier.weight(1f)) { onDelayChange(0L) }
            SyncStepButton("+0.1s", Modifier.weight(1f)) { onDelayChange((delayMs + 100L).coerceIn(-5_000L, 5_000L)) }
            SyncStepButton("+0.5s", Modifier.weight(1f)) { onDelayChange((delayMs + 500L).coerceIn(-5_000L, 5_000L)) }
        }
    }
}

@Composable
private fun SyncStepButton(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier = modifier
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(TrackPillBg)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"), color = Color.White)
    }
}
