package com.anima.app.feature.library

import android.os.StatFs
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.anima.app.core.data.DownloadEntity
import com.anima.app.core.designsystem.theme.AnimaColors
import com.anima.app.core.download.OfflineDownloadHelper
import com.anima.app.core.model.AudioCategory

@Composable
internal fun LibraryDownloadsSection(
    state: LibraryUiState,
    listState: LazyListState,
    bottomPadding: Dp,
    onPauseAllDownloads: () -> Unit,
    onResumeAllDownloads: () -> Unit,
    onClearAllDownloads: () -> Unit,
    onToggleDownloadAction: (DownloadEntity) -> Unit,
    onDeleteDownload: (String) -> Unit,
    onDeleteAnimeDownloads: (String) -> Unit,
    onAnimeClick: (String) -> Unit,
    onResumePlay: (
        animeId: String,
        episodeNumber: Int,
        episodeId: String?,
        category: AudioCategory,
        resumePositionMs: Long?,
    ) -> Unit,
) {
    val context = LocalContext.current
    val freeStorageBytes = remember(state.totalDownloadedBytes) {
        runCatching {
            val stat = StatFs(context.filesDir.absolutePath)
            stat.availableBytes
        }.getOrDefault(0L)
    }

    var confirmClearAll by remember { mutableStateOf(false) }
    var pendingDeleteGroup by remember { mutableStateOf<DownloadedAnimeGroup?>(null) }

    val hasAnyDownloads = state.activeDownloads.isNotEmpty() || state.downloadedGroups.isNotEmpty()
    val expandedGroups = remember { mutableStateMapOf<String, Boolean>() }

    if (confirmClearAll) {
        AlertDialog(
            onDismissRequest = { confirmClearAll = false },
            containerColor = Color(0xFF141418),
            titleContentColor = AnimaColors.TextPrimary,
            textContentColor = AnimaColors.TextSecondary,
            title = { Text("Remove All Offline Downloads?", fontWeight = FontWeight.Bold) },
            text = {
                Text("This permanently deletes all downloaded episodes and active transfers (${OfflineDownloadHelper.formatBytes(state.totalDownloadedBytes)}).")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmClearAll = false
                        onClearAllDownloads()
                    },
                ) {
                    Text("Remove All", color = AnimaColors.SemanticError, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearAll = false }) {
                    Text("Cancel", color = AnimaColors.TextSecondary)
                }
            },
        )
    }

    pendingDeleteGroup?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDeleteGroup = null },
            containerColor = Color(0xFF141418),
            titleContentColor = AnimaColors.TextPrimary,
            textContentColor = AnimaColors.TextSecondary,
            title = { Text("Delete Series Offline?", fontWeight = FontWeight.Bold) },
            text = {
                Text("Delete all ${target.episodes.size} downloaded episode(s) for ${target.animeTitle} (${OfflineDownloadHelper.formatBytes(target.totalBytes)})?")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val id = target.animePrimaryId
                        pendingDeleteGroup = null
                        onDeleteAnimeDownloads(id)
                    },
                ) {
                    Text("Delete", color = AnimaColors.SemanticError, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteGroup = null }) {
                    Text("Cancel", color = AnimaColors.TextSecondary)
                }
            },
        )
    }

    if (!hasAnyDownloads) {
        LibraryEmptyState(
            title = if (state.searchQuery.isNotBlank()) {
                "No downloads matching \"${state.searchQuery}\""
            } else {
                "No offline downloads yet"
            },
            subtitle = if (state.searchQuery.isNotBlank()) {
                "Try a different title filter."
            } else {
                "Download individual episodes or full seasons from any anime detail page."
            },
        )
        return
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = bottomPadding),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "dl_storage_banner", contentType = "storage_header") {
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
                            text = "${OfflineDownloadHelper.formatBytes(usedBytes)} Offline",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontFeatureSettings = "tnum",
                                fontWeight = FontWeight.Bold,
                            ),
                            color = AnimaColors.TextPrimary,
                        )
                        val freeLabel = if (freeStorageBytes > 0L) {
                            "${OfflineDownloadHelper.formatBytes(freeStorageBytes)} free on device"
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
                            onClick = { confirmClearAll = true },
                        )
                    }
                }

                // Storage utilization bar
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

        if (state.activeDownloads.isNotEmpty()) {
            item(key = "dl_queue_header", contentType = "section_label") {
                Text(
                    text = "Active Queue (${state.activeDownloads.size})",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = AnimaColors.TextSecondary,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            items(
                items = state.activeDownloads,
                key = { "active_dl_${it.downloadId}" },
                contentType = { "active_download" },
            ) { entry ->
                ActiveDownloadRowCard(
                    entry = entry,
                    onTogglePauseRetry = { onToggleDownloadAction(entry) },
                    onCancelClick = { onDeleteDownload(entry.downloadId) },
                )
            }
        }

        if (state.downloadedGroups.isNotEmpty()) {
            item(key = "dl_completed_header", contentType = "section_label") {
                Text(
                    text = "Downloaded Series (${state.downloadedGroups.size})",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = AnimaColors.TextSecondary,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            items(
                items = state.downloadedGroups,
                key = { "grp_dl_${it.animePrimaryId}" },
                contentType = { "downloaded_group" },
            ) { group ->
                val isExpanded = expandedGroups[group.animePrimaryId] ?: (state.downloadedGroups.size == 1)
                DownloadedAnimeGroupCard(
                    group = group,
                    expanded = isExpanded,
                    onToggleExpand = { expandedGroups[group.animePrimaryId] = !isExpanded },
                    onOpenAnime = { onAnimeClick(group.animePrimaryId) },
                    onDeleteAnime = { pendingDeleteGroup = group },
                    onPlayEpisode = { ep ->
                        onResumePlay(
                            ep.animePrimaryId,
                            ep.episodeNumber,
                            ep.episodeId,
                            if (ep.category.equals("DUB", ignoreCase = true)) AudioCategory.DUB else AudioCategory.SUB,
                            null,
                        )
                    },
                    onDeleteEpisode = { ep -> onDeleteDownload(ep.downloadId) },
                )
            }
        }
    }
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
            .defaultMinSize(minHeight = 34.dp)
            .clip(CircleShape)
            .background(bg)
            .border(0.6.dp, border, CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = color,
        )
    }
}
