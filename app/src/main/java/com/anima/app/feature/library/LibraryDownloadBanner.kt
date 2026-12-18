package com.anima.app.feature.library

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.anima.app.core.common.Formatters
import com.anima.app.core.designsystem.theme.AnimaColors

@Composable
internal fun DownloadsStorageBanner(
    state: LibraryUiState,
    freeStorageBytes: Long,
    onPauseAllDownloads: () -> Unit,
    onResumeAllDownloads: () -> Unit,
    onRequestClearAll: () -> Unit,
) {
    val usedBytes = state.totalDownloadedBytes
    val totalPool = (usedBytes + freeStorageBytes).coerceAtLeast(1L)
    val usedFraction = (usedBytes.toFloat() / totalPool.toFloat()).coerceIn(0.01f, 1f)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White.copy(alpha = 0.06f))
            .border(0.65.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(16.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "${Formatters.formatBytes(usedBytes)} Offline",
                    style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum", fontWeight = FontWeight.Bold),
                    color = AnimaColors.TextPrimary,
                )
                val freeLabel = if (freeStorageBytes > 0L) {
                    "${Formatters.formatBytes(freeStorageBytes)} free on device"
                } else {
                    "${state.totalCompletedEpisodes} offline · ${state.activeDownloads.size} queued"
                }
                Text(
                    text = freeLabel,
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = AnimaColors.TextSecondary,
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (state.activeDownloadingCount > 0) {
                    DownloadHeaderPill(
                        text = "Pause All",
                        color = AnimaColors.TextPrimary,
                        bg = Color.White.copy(alpha = 0.10f),
                        border = Color.White.copy(alpha = 0.22f),
                        onClick = onPauseAllDownloads,
                    )
                } else if (state.pausedOrFailedCount > 0) {
                    DownloadHeaderPill(
                        text = "Resume All",
                        color = AnimaColors.SemanticAiring,
                        bg = AnimaColors.SemanticAiring.copy(alpha = 0.14f),
                        border = AnimaColors.SemanticAiring.copy(alpha = 0.35f),
                        onClick = onResumeAllDownloads,
                    )
                }
                DownloadHeaderPill(
                    text = "Clear All",
                    color = AnimaColors.SemanticError,
                    bg = AnimaColors.SemanticError.copy(alpha = 0.12f),
                    border = AnimaColors.SemanticError.copy(alpha = 0.32f),
                    onClick = onRequestClearAll,
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(5.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.10f)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(usedFraction)
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(AnimaColors.SemanticAiring),
            )
        }
    }
}

@Composable
internal fun DownloadsConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF141418),
        titleContentColor = AnimaColors.TextPrimary,
        textContentColor = AnimaColors.TextSecondary,
        title = { Text(title, fontWeight = FontWeight.Bold) },
        text = { Text(message) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(confirmLabel, color = AnimaColors.SemanticError, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = AnimaColors.TextSecondary)
            }
        },
    )
}

@Composable
private fun DownloadHeaderPill(
    text: String,
    color: Color,
    bg: Color,
    border: Color,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .defaultMinSize(minHeight = 40.dp)
            .clip(CircleShape)
            .background(bg)
            .border(0.6.dp, border, CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = color,
        )
    }
}
