package com.anima.app.feature.extensions

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.anima.app.core.designsystem.components.MonochromePill
import com.anima.app.core.designsystem.components.PillTone
import com.anima.app.core.designsystem.theme.AnimaColors
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ExtensionSettingsSheetContent(
    sheet: ActiveExtensionSettingsSheet,
    onValueChange: (String, String) -> Unit,
    onSave: () -> Unit,
    onDismiss: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 10.dp)
            .navigationBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text("${sheet.addonName} Options", style = MaterialTheme.typography.titleLarge, color = AnimaColors.TextPrimary)

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(320.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (sheet.fields.isEmpty()) {
                Text(
                    text = "No configurable options exposed by this extension.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = AnimaColors.TextSecondary,
                )
            }

            sheet.fields.forEach { field ->
                val currentValue = sheet.values[field.key].orEmpty()
                when (field.type.lowercase(Locale.US)) {
                    "toggle" -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                                Text(field.label, style = MaterialTheme.typography.bodyLarge, color = AnimaColors.TextPrimary)
                                field.description?.let { desc ->
                                    Text(desc, style = MaterialTheme.typography.bodySmall, color = AnimaColors.TextMuted)
                                }
                            }
                            Switch(
                                checked = currentValue.equals("true", ignoreCase = true),
                                onCheckedChange = { checked -> onValueChange(field.key, checked.toString()) },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = AnimaColors.OnPrimary,
                                    checkedTrackColor = AnimaColors.PrimaryAccent,
                                ),
                            )
                        }
                    }

                    "select" -> {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(field.label, style = MaterialTheme.typography.labelLarge, color = AnimaColors.TextPrimary)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                field.options.forEach { option ->
                                    MonochromePill(
                                        text = option.label,
                                        tone = if (currentValue == option.value) PillTone.Selected else PillTone.Neutral,
                                        onClick = { onValueChange(field.key, option.value) },
                                    )
                                }
                            }
                        }
                    }

                    else -> {
                        OutlinedTextField(
                            value = currentValue,
                            onValueChange = { onValueChange(field.key, it) },
                            label = { Text(field.label) },
                            supportingText = field.description?.let { desc -> { Text(desc) } },
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = AnimaColors.PrimaryAccent,
                                unfocusedBorderColor = AnimaColors.HairlineBorderStrong,
                                focusedTextColor = AnimaColors.TextPrimary,
                                unfocusedTextColor = AnimaColors.TextPrimary,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                HorizontalDivider(color = AnimaColors.HairlineBorderSubtle)
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(AnimaColors.SurfaceHigh)
                    .border(1.dp, AnimaColors.HairlineBorderStrong, RoundedCornerShape(999.dp))
                    .clickable(role = Role.Button, onClick = onDismiss),
                contentAlignment = Alignment.Center,
            ) {
                Text("Cancel", style = MaterialTheme.typography.labelLarge, color = AnimaColors.TextSecondary)
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(AnimaColors.PrimaryAccent)
                    .clickable(role = Role.Button, onClick = onSave),
                contentAlignment = Alignment.Center,
            ) {
                Text("Save", style = MaterialTheme.typography.labelLarge, color = AnimaColors.OnPrimary)
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
    }
}
