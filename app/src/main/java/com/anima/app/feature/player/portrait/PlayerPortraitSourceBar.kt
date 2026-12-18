package com.anima.app.feature.player.portrait

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anima.app.core.designsystem.components.AnimaSegmentedSwitch
import com.anima.app.core.designsystem.components.SegmentedOption
import com.anima.app.core.model.PlayCategory
import com.anima.app.core.playback.StreamFormatting
import com.anima.app.feature.player.state.PlayerUiState
import kotlin.math.roundToInt

private val SourceMatteSurface = Color(0xFF161616)
private val SourceMatteElevated = Color(0xFF242424)
private val SourceLiveDotGreen = Color(0xFF34D399)

@Composable
internal fun ActiveSourceBar(
    uiState: PlayerUiState,
    onClick: () -> Unit,
    onNavigateToExtensions: () -> Unit,
) {
    if (uiState.noStreamAddonsConfigured) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 44.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(SourceMatteSurface)
                .clickable(role = Role.Button, onClick = onNavigateToExtensions)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "No stream add-ons configured",
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                color = Color.White.copy(alpha = 0.62f),
            )
            Text(
                text = "Extensions ›",
                style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                color = Color.White,
            )
        }
        return
    }

    val active = uiState.activeStream
    val activeQuality = uiState.qualities.firstOrNull { it.id == uiState.activeQualityId }
        ?.takeUnless { it.isAuto }?.label
        ?: active?.quality?.takeIf { it.isNotBlank() }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 44.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(SourceMatteSurface)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (uiState.isResolvingStreams && active == null && !uiState.isOfflinePlayback) {
            CircularProgressIndicator(color = Color.White, strokeWidth = 1.5.dp, modifier = Modifier.size(12.dp))
        } else {
            val dotColor = when {
                uiState.isOfflinePlayback || active != null -> SourceLiveDotGreen
                uiState.errorMessage != null -> Color(0xFFEF4444)
                else -> Color.White.copy(alpha = 0.35f)
            }
            Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(dotColor))
        }

        Spacer(Modifier.width(9.dp))

        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            when {
                uiState.isOfflinePlayback -> {
                    Text(
                        text = "Offline Download",
                        style = MaterialTheme.typography.labelMedium.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
                        color = Color.White,
                        maxLines = 1,
                    )
                    if (!activeQuality.isNullOrBlank()) {
                        Text(
                            text = activeQuality,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 12.sp),
                            color = Color.White.copy(alpha = 0.45f),
                            maxLines = 1,
                        )
                    }
                }
                active != null -> {
                    val addonName = StreamFormatting.addonDisplayName(uiState.activeAddonName, active.addonId)
                    val groupTag = active.serverGroup?.trim()?.takeIf { it.isNotEmpty() }
                    val serverName = StreamFormatting.formatServerName(active)

                    Text(
                        text = addonName,
                        style = MaterialTheme.typography.labelMedium.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
                        color = Color.White,
                        maxLines = 1,
                    )
                    if (groupTag != null) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(SourceMatteElevated)
                                .padding(horizontal = 5.dp, vertical = 1.dp),
                        ) {
                            Text(
                                text = groupTag,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, fontWeight = FontWeight.Medium),
                                color = Color.White.copy(alpha = 0.80f),
                                maxLines = 1,
                            )
                        }
                    }
                    Text(
                        text = serverName,
                        style = MaterialTheme.typography.labelMedium.copy(fontSize = 13.sp),
                        color = Color.White.copy(alpha = 0.72f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (!activeQuality.isNullOrBlank()) {
                        Text(
                            text = activeQuality,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 12.sp),
                            color = Color.White.copy(alpha = 0.45f),
                            maxLines = 1,
                        )
                    }
                }
                uiState.isResolvingStreams -> {
                    Text(
                        text = "Finding streams…",
                        style = MaterialTheme.typography.labelMedium.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium),
                        color = Color.White.copy(alpha = 0.72f),
                        maxLines = 1,
                    )
                }
                else -> {
                    Text(
                        text = "Select stream",
                        style = MaterialTheme.typography.labelMedium.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium),
                        color = Color.White.copy(alpha = 0.72f),
                        maxLines = 1,
                    )
                }
            }
        }

        Spacer(Modifier.width(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = "Switch",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 12.sp, fontWeight = FontWeight.Medium),
                color = Color.White.copy(alpha = 0.62f),
            )
            Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = Color.White.copy(alpha = 0.62f), modifier = Modifier.size(16.dp))
        }
    }
}

@Composable
internal fun PortraitActionStrip(
    uiState: PlayerUiState,
    onQuickToggleCategory: () -> Unit,
    onDownloadClick: () -> Unit,
    onToggleBookmark: () -> Unit,
    onShareClick: () -> Unit,
) {
    val download = uiState.currentDownload
    val downloadLabel = when (download?.status) {
        "completed" -> "Offline"
        "downloading" -> "${(download.progressFraction * 100f).roundToInt()}%"
        "queued" -> "Queued"
        "paused" -> "Paused"
        else -> "Download"
    }

    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        item(key = "act_subdub") {
            AnimaSegmentedSwitch(
                options = listOf(PlayCategory.SUB, PlayCategory.DUB).map { cat ->
                    SegmentedOption(value = cat, label = cat.name, enabled = cat in uiState.availableCategories)
                },
                selectedValue = uiState.category,
                onSelect = { target -> if (target != uiState.category) onQuickToggleCategory() },
                containerColor = SourceMatteSurface,
                activeSegmentColor = SourceMatteElevated,
                unselectedTextColor = Color.White.copy(alpha = 0.50f),
                height = 38.dp,
                containerPadding = 3.dp,
                segmentHorizontalPadding = 12.dp,
                fontSizeSp = 12f,
            )
        }
        item(key = "act_download") {
            ActionPill(
                icon = if (download?.status == "completed") Icons.Rounded.Check else Icons.Rounded.Download,
                label = downloadLabel,
                isLoading = download?.status == "downloading" || download?.status == "queued",
                onClick = onDownloadClick,
            )
        }
        item(key = "act_list") {
            ActionPill(
                icon = if (uiState.isBookmarked) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                label = if (uiState.isBookmarked) "Saved" else "My List",
                containerColor = if (uiState.isBookmarked) SourceMatteElevated else SourceMatteSurface,
                onClick = onToggleBookmark,
            )
        }
        item(key = "act_share") {
            ActionPill(icon = Icons.Rounded.Share, label = "Share", onClick = onShareClick)
        }
    }
}

@Composable
private fun ActionPill(
    icon: ImageVector,
    label: String,
    containerColor: Color = SourceMatteSurface,
    isLoading: Boolean = false,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .height(38.dp)
            .clip(CircleShape)
            .background(containerColor)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (isLoading) {
            CircularProgressIndicator(color = Color.White, strokeWidth = 1.5.dp, modifier = Modifier.size(14.dp))
        } else {
            Icon(imageVector = icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium),
            color = Color.White,
            maxLines = 1,
        )
    }
}
