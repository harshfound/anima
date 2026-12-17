package com.anima.app.feature.extensions

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.anima.app.core.designsystem.theme.AnimaColors

@Composable
internal fun AddRepositorySheetContent(
    urlInput: String,
    errorMessage: String?,
    isSubmitting: Boolean,
    onUrlChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 12.dp)
            .navigationBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Add Repository", style = MaterialTheme.typography.titleLarge, color = AnimaColors.TextPrimary)
        Text(
            text = "Enter an HTTPS repository manifest URL (`manifest.json`) to install external stream add-ons.",
            style = MaterialTheme.typography.bodySmall,
            color = AnimaColors.TextSecondary,
        )

        OutlinedTextField(
            value = urlInput,
            onValueChange = onUrlChange,
            enabled = !isSubmitting,
            singleLine = true,
            label = { Text("Manifest URL (https://...)") },
            placeholder = { Text("https://example.com/manifest.json") },
            isError = errorMessage != null,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Uri,
                imeAction = ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(onDone = { onSubmit() }),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = AnimaColors.PrimaryAccent,
                unfocusedBorderColor = AnimaColors.HairlineBorderStrong,
                focusedTextColor = AnimaColors.TextPrimary,
                unfocusedTextColor = AnimaColors.TextPrimary,
                focusedLabelColor = AnimaColors.TextPrimary,
                unfocusedLabelColor = AnimaColors.TextMuted,
            ),
            modifier = Modifier.fillMaxWidth(),
        )

        errorMessage?.let { err ->
            Text(err, style = MaterialTheme.typography.bodySmall, color = AnimaColors.SemanticError)
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(
                enabled = !isSubmitting,
                onClick = {
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    val clip = clipboard?.primaryClip?.takeIf { it.itemCount > 0 }
                        ?.getItemAt(0)?.coerceToText(context)?.toString()?.trim()
                    if (!clip.isNullOrEmpty()) onUrlChange(clip)
                },
            ) {
                Text("Paste", color = AnimaColors.TextSecondary)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    enabled = !isSubmitting,
                    onClick = onDismiss,
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) {
                    Text("Cancel", color = AnimaColors.TextSecondary)
                }
                Button(
                    enabled = !isSubmitting && urlInput.isNotBlank(),
                    onClick = onSubmit,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AnimaColors.PrimaryAccent,
                        contentColor = AnimaColors.OnPrimary,
                    ),
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) {
                    if (isSubmitting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = AnimaColors.OnPrimary,
                        )
                    } else {
                        Text("Add & Fetch", color = AnimaColors.OnPrimary)
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
    }
}

@Composable
internal fun UninstallAddonDialog(
    addon: InstalledExtensionUi,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AnimaColors.SurfaceLow,
        titleContentColor = AnimaColors.TextPrimary,
        textContentColor = AnimaColors.TextSecondary,
        title = { Text("Uninstall ${addon.name}?") },
        text = {
            Text("This removes ${addon.name} (v${addon.version}) from Anima. You can reinstall it later from its repository.")
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = AnimaColors.TextSecondary) }
        },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text("Uninstall", color = AnimaColors.SemanticError) }
        },
    )
}
