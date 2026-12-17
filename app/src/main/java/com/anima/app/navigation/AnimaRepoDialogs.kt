package com.anima.app.navigation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.anima.app.core.designsystem.theme.AnimaColors

@Composable
internal fun AddRepoConfirmDialog(
    repoUrl: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AnimaColors.SurfaceLow,
        titleContentColor = AnimaColors.TextPrimary,
        textContentColor = AnimaColors.TextSecondary,
        title = { Text("Add External Repository?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Anima will fetch the repository manifest and list its add-ons for installation:",
                    style = MaterialTheme.typography.bodySmall,
                    color = AnimaColors.TextSecondary,
                )
                Surface(
                    color = AnimaColors.Surface,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = repoUrl,
                        style = MaterialTheme.typography.bodySmall,
                        color = AnimaColors.TextPrimary,
                        modifier = Modifier.padding(10.dp),
                    )
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = AnimaColors.TextSecondary)
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(
                    text = "Add & Fetch",
                    color = AnimaColors.PrimaryAccent,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        },
    )
}

@Composable
internal fun InvalidRepoLinkDialog(
    errorMessage: String,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AnimaColors.SurfaceLow,
        titleContentColor = AnimaColors.TextPrimary,
        textContentColor = AnimaColors.TextSecondary,
        title = { Text("Invalid Repository Link") },
        text = { Text(errorMessage) },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("OK", color = AnimaColors.PrimaryAccent)
            }
        },
    )
}
