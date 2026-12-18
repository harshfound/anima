package com.anima.app.feature.extensions

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.anima.app.core.designsystem.components.AnimaGlassIconButton
import com.anima.app.core.designsystem.components.AnimaIcons
import com.anima.app.core.designsystem.components.MonochromePill
import com.anima.app.core.designsystem.components.PillTone
import com.anima.app.core.designsystem.theme.AnimaColors

@Composable
internal fun ExtensionsTopBar(
    isRefreshingAll: Boolean,
    onBack: () -> Unit,
    onRefreshAll: () -> Unit,
    onOpenAddRepo: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        AnimaGlassIconButton(
            iconRes = AnimaIcons.ChevronLeft,
            contentDescription = "Back",
            size = 48.dp,
            onClick = onBack,
        )

        Text(
            text = "Extensions",
            style = MaterialTheme.typography.headlineSmall,
            color = AnimaColors.TextPrimary,
            modifier = Modifier.weight(1f),
        )

        if (isRefreshingAll) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = AnimaColors.PrimaryAccent,
            )
        } else {
            IconButton(onClick = onRefreshAll, modifier = Modifier.size(48.dp)) {
                Icon(
                    painter = painterResource(AnimaIcons.Refresh),
                    contentDescription = "Sync repositories",
                    tint = AnimaColors.TextSecondary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }

        MonochromePill(text = "+ Add Repo", tone = PillTone.Selected, onClick = onOpenAddRepo)
    }
}

@Composable
internal fun RepositoryHeaderCard(
    repo: ExternalRepoUi,
    onRefresh: () -> Unit,
    onRemove: () -> Unit,
) {
    Surface(
        color = AnimaColors.SurfaceLow,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, AnimaColors.HairlineBorderStrong),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = repo.title,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = AnimaColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = repo.url,
                        style = MaterialTheme.typography.bodySmall,
                        color = AnimaColors.TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (repo.isRefreshing) {
                        CircularProgressIndicator(
                            modifier = Modifier.padding(horizontal = 12.dp).size(18.dp),
                            strokeWidth = 2.dp,
                            color = AnimaColors.PrimaryAccent,
                        )
                    } else {
                        IconButton(onClick = onRefresh, modifier = Modifier.size(48.dp)) {
                            Icon(
                                painter = painterResource(AnimaIcons.Refresh),
                                contentDescription = "Refresh repository",
                                tint = AnimaColors.TextSecondary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    TextButton(onClick = onRemove) {
                        Text("Remove", color = AnimaColors.SemanticError)
                    }
                }
            }

            Text(
                text = "${repo.addonCount} available add-on${if (repo.addonCount == 1) "" else "s"}",
                style = MaterialTheme.typography.labelMedium,
                color = AnimaColors.TextSecondary,
            )
            repo.errorMessage?.let { err ->
                Text(err, style = MaterialTheme.typography.bodySmall, color = AnimaColors.SemanticError)
            }
        }
    }
}

@Composable
internal fun AvailableRepoAddonRow(
    item: AvailableRepoAddonUi,
    onInstall: () -> Unit,
) {
    Surface(
        color = AnimaColors.Surface,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, AnimaColors.HairlineBorder),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AddonAvatar(logoModel = item.logoModel)

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = item.addon.name,
                        style = MaterialTheme.typography.titleSmall,
                        color = AnimaColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text("v${item.addon.version}", style = MaterialTheme.typography.labelSmall, color = AnimaColors.TextMuted)
                }
                if (item.addon.description.isNotBlank()) {
                    Text(
                        text = item.addon.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = AnimaColors.TextSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            when {
                item.isInstalling -> CircularProgressIndicator(
                    modifier = Modifier.size(22.dp),
                    strokeWidth = 2.dp,
                    color = AnimaColors.PrimaryAccent,
                )
                item.hasUpdate -> MonochromePill(text = "Update", tone = PillTone.Selected, onClick = onInstall)
                item.isInstalled -> MonochromePill(text = "Installed", tone = PillTone.Neutral)
                else -> MonochromePill(text = "Install", tone = PillTone.Selected, onClick = onInstall)
            }
        }
    }
}

@Composable
internal fun ExtensionsEmptyStateCard(
    title: String,
    subtitle: String,
    actionLabel: String,
    onAction: () -> Unit,
) {
    Surface(
        color = AnimaColors.SurfaceLow,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, AnimaColors.HairlineBorder),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = AnimaColors.TextPrimary)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = AnimaColors.TextSecondary)
            Spacer(modifier = Modifier.height(4.dp))
            MonochromePill(text = actionLabel, tone = PillTone.Selected, onClick = onAction)
        }
    }
}
