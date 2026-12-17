package com.anima.app.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.anima.app.core.designsystem.theme.AnimaColors
import com.anima.app.core.download.OfflineDownloadHelper

@Composable
internal fun ClearDownloadsConfirmDialog(
    downloadedBytes: Long,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AnimaColors.SurfaceLow,
        titleContentColor = AnimaColors.TextPrimary,
        textContentColor = AnimaColors.TextSecondary,
        title = { Text("Clear All Downloads?") },
        text = {
            Text("This will delete all downloaded episodes and offline subtitles (${OfflineDownloadHelper.formatBytes(downloadedBytes)}).")
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = AnimaColors.TextSecondary)
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text("Delete All", color = AnimaColors.SemanticFiller)
            }
        },
    )
}

@Composable
internal fun TmdbApiKeyDialog(
    currentKey: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var draftKey by remember(currentKey) { mutableStateOf(currentKey) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AnimaColors.SurfaceLow,
        titleContentColor = AnimaColors.TextPrimary,
        textContentColor = AnimaColors.TextSecondary,
        title = { Text("TMDB API Key (Optional)") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Paste a TMDB v3 API key or v4 Read Access Token to unlock 16:9 textless backdrops, ClearLogos, and HD posters. Leave blank to use AniZip + Metahub fallback.",
                    style = MaterialTheme.typography.bodySmall,
                    color = AnimaColors.TextSecondary,
                )
                OutlinedTextField(
                    value = draftKey,
                    onValueChange = { draftKey = it },
                    singleLine = true,
                    placeholder = { Text("API Key or Bearer Token", color = AnimaColors.TextMuted) },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = AnimaColors.PrimaryAccent,
                        unfocusedBorderColor = AnimaColors.HairlineBorderStrong,
                        focusedTextColor = AnimaColors.TextPrimary,
                        unfocusedTextColor = AnimaColors.TextPrimary,
                        cursorColor = AnimaColors.PrimaryAccent,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        dismissButton = {
            Row {
                if (currentKey.isNotBlank()) {
                    TextButton(onClick = { onSave("") }) {
                        Text("Clear", color = AnimaColors.SemanticFiller)
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text("Cancel", color = AnimaColors.TextSecondary)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(draftKey) }) {
                Text("Save", color = AnimaColors.PrimaryAccent)
            }
        },
    )
}
