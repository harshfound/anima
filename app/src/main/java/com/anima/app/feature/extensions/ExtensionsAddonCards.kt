package com.anima.app.feature.extensions

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.anima.app.core.designsystem.components.AnimaAsyncImage
import com.anima.app.core.designsystem.components.AnimaIcons
import com.anima.app.core.designsystem.components.MonochromePill
import com.anima.app.core.designsystem.components.PillTone
import com.anima.app.core.designsystem.theme.AnimaColors
import com.anima.app.core.engine.HealthStatus

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun InstalledExtensionCard(
    item: InstalledExtensionUi,
    onToggleEnabled: (Boolean) -> Unit,
    onUpdateClick: () -> Unit,
    onOpenSettings: () -> Unit,
    onUninstallClick: () -> Unit,
) {
    Surface(
        color = AnimaColors.SurfaceLow,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, AnimaColors.HairlineBorder),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                AddonAvatar(logoModel = item.logoModel)
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = item.name,
                            style = MaterialTheme.typography.titleMedium,
                            color = AnimaColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        Text("v${item.version}", style = MaterialTheme.typography.labelSmall, color = AnimaColors.TextMuted)
                    }
                    if (item.description.isNotBlank()) {
                        Text(
                            text = item.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = AnimaColors.TextSecondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                ExtensionSwitch(checked = item.enabled, onCheckedChange = onToggleEnabled)
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                item.resourceLabels.forEach { label ->
                    MonochromePill(text = label, tone = PillTone.Neutral)
                }
                item.health?.let { h ->
                    val (label, tone) = when (h.lastStatus) {
                        HealthStatus.HEALTHY -> "Healthy ${h.lastLatencyMs?.let { "${it}ms" } ?: ""}".trim() to PillTone.Airing
                        HealthStatus.DEGRADED -> "Degraded" to PillTone.Filler
                        HealthStatus.FAILING -> "Failing" to PillTone.Error
                        HealthStatus.UNKNOWN -> "Ready" to PillTone.Neutral
                    }
                    MonochromePill(text = label, tone = tone)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                item.availableUpdateVersion?.let { nextVer ->
                    MonochromePill(text = "Update to v$nextVer", tone = PillTone.Selected, onClick = onUpdateClick)
                }
                Spacer(modifier = Modifier.weight(1f))
                if (item.hasSettings) {
                    TextButton(onClick = onOpenSettings) {
                        Text("Settings", color = AnimaColors.TextSecondary)
                    }
                }
                TextButton(onClick = onUninstallClick) {
                    Text("Uninstall", color = AnimaColors.SemanticError)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CoreExtensionCard(
    item: CoreExtensionUi,
    onToggleEnabled: (Boolean) -> Unit,
    onOpenSettings: () -> Unit,
) {
    Surface(
        color = AnimaColors.SurfaceLow,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, AnimaColors.HairlineBorder),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                AddonAvatar(logoModel = item.logoModel)
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = item.name,
                            style = MaterialTheme.typography.titleMedium,
                            color = AnimaColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(AnimaColors.SurfaceHigh)
                                .border(1.dp, AnimaColors.HairlineBorderStrong, RoundedCornerShape(999.dp))
                                .padding(horizontal = 8.dp, vertical = 2.dp),
                        ) {
                            Text("Built-in", style = MaterialTheme.typography.labelSmall, color = AnimaColors.TextSecondary)
                        }
                    }
                    if (item.description.isNotBlank()) {
                        Text(
                            text = item.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = AnimaColors.TextSecondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                ExtensionSwitch(checked = item.enabled, onCheckedChange = onToggleEnabled)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                FlowRow(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    item.resourceLabels.forEach { label ->
                        MonochromePill(text = label, tone = PillTone.Neutral)
                    }
                }
                if (item.hasSettings) {
                    TextButton(onClick = onOpenSettings) {
                        Text(
                            text = if (item.id == "dubinfo") "Refresh Cache" else "Settings",
                            color = AnimaColors.TextPrimary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ExtensionSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        colors = SwitchDefaults.colors(
            checkedThumbColor = AnimaColors.OnPrimary,
            checkedTrackColor = AnimaColors.PrimaryAccent,
            uncheckedThumbColor = AnimaColors.TextSecondary,
            uncheckedTrackColor = AnimaColors.SurfaceHigh,
            uncheckedBorderColor = AnimaColors.HairlineBorderStrong,
        ),
    )
}

@Composable
internal fun AddonAvatar(logoModel: String?) {
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(shape)
            .background(AnimaColors.SurfaceHigh)
            .border(0.75.dp, Color.White.copy(alpha = 0.12f), shape),
        contentAlignment = Alignment.Center,
    ) {
        if (!logoModel.isNullOrBlank()) {
            AnimaAsyncImage(url = logoModel, contentDescription = null, modifier = Modifier.fillMaxSize())
        } else {
            Icon(
                painter = painterResource(AnimaIcons.Server),
                contentDescription = null,
                tint = AnimaColors.TextMuted,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}
