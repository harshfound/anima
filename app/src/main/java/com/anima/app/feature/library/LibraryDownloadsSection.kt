package com.anima.app.feature.library

import android.os.StatFs
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.anima.app.core.common.Formatters
import com.anima.app.core.data.DownloadEntity
import com.anima.app.core.designsystem.theme.AnimaColors
import com.anima.app.core.model.AudioCategory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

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
    val freeStorageBytes by produceState(
        initialValue = 0L,
        key1 = context,
        key2 = state.totalCompletedEpisodes,
        key3 = state.downloadedGroups.size,
    ) {
        value = withContext(Dispatchers.IO) {
            runCatching { StatFs(context.filesDir.absolutePath).availableBytes }.getOrDefault(0L)
        }
    }

    var confirmClearAll by remember { mutableStateOf(false) }
    var pendingDeleteGroup by remember { mutableStateOf<DownloadedAnimeGroup?>(null) }

    val hasAnyDownloads = state.activeDownloads.isNotEmpty() || state.downloadedGroups.isNotEmpty()
    val expandedGroups = remember { mutableStateMapOf<String, Boolean>() }

    if (confirmClearAll) {
        DownloadsConfirmDialog(
            title = "Remove All Offline Downloads?",
            message = "This permanently deletes all downloaded episodes and active transfers (${Formatters.formatBytes(state.totalDownloadedBytes)}).",
            confirmLabel = "Remove All",
            onDismiss = { confirmClearAll = false },
            onConfirm = {
                confirmClearAll = false
                onClearAllDownloads()
            },
        )
    }

    pendingDeleteGroup?.let { target ->
        DownloadsConfirmDialog(
            title = "Delete Series Offline?",
            message = "Delete all ${target.episodes.size} downloaded episode(s) for ${target.animeTitle} (${Formatters.formatBytes(target.totalBytes)})?",
            confirmLabel = "Delete",
            onDismiss = { pendingDeleteGroup = null },
            onConfirm = {
                val id = target.animePrimaryId
                pendingDeleteGroup = null
                onDeleteAnimeDownloads(id)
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
            DownloadsStorageBanner(
                state = state,
                freeStorageBytes = freeStorageBytes,
                onPauseAllDownloads = onPauseAllDownloads,
                onResumeAllDownloads = onResumeAllDownloads,
                onRequestClearAll = { confirmClearAll = true },
            )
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
