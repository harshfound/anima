package com.anima.app.feature.details.sheets

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.anima.app.core.datastore.DetailsBackgroundMode
import com.anima.app.core.designsystem.components.AnimaFilterChip
import com.anima.app.core.designsystem.components.AnimaGlassIconButton
import com.anima.app.core.designsystem.components.AnimaIcons
import com.anima.app.core.designsystem.theme.AnimaColors
import com.anima.app.core.model.AudioCategory
import com.anima.app.feature.details.components.DetailsAmbientSurface
import com.anima.app.feature.details.state.DownloadStreamCandidate
import com.anima.app.feature.details.state.EpisodeDownloadPickerState

@Composable
internal fun EpisodeDownloadPickerSheet(
    picker: EpisodeDownloadPickerState,
    animeTitle: String,
    seasonLabel: String?,
    fallbackThumbnail: String?,
    backgroundMode: DetailsBackgroundMode,
    cinematicBackdrop: ImageBitmap?,
    dominantTint: Color,
    hasHeroArtwork: Boolean,
    onSelectCategory: (AudioCategory?) -> Unit,
    onPickCandidate: (DownloadStreamCandidate) -> Unit,
    onDismiss: () -> Unit,
) {
    var qualityFilter by remember { mutableStateOf<String?>(null) }

    val availableQualities = remember(picker.candidates) {
        picker.candidates
            .mapNotNull { it.source.quality.trim().takeIf { q -> q.isNotBlank() && !q.equals("auto", ignoreCase = true) } }
            .distinct()
    }
    val filtered = remember(picker.candidates, picker.selectedCategory, qualityFilter) {
        picker.candidates.filter { candidate ->
            val catOk = picker.selectedCategory == null || candidate.source.category == picker.selectedCategory
            val qOk = qualityFilter == null || candidate.source.quality.equals(qualityFilter, ignoreCase = true)
            catOk && qOk
        }
    }
    val subCount = remember(picker.candidates) { picker.candidates.count { it.source.category == AudioCategory.SUB } }
    val dubCount = remember(picker.candidates) { picker.candidates.count { it.source.category == AudioCategory.DUB } }
    val thumbUrl = picker.episode.thumbnail?.takeIf { it.isNotBlank() } ?: fallbackThumbnail
    val subtitleLine = remember(animeTitle, seasonLabel) {
        listOfNotNull(animeTitle.takeIf { it.isNotBlank() }, seasonLabel?.takeIf { it.isNotBlank() }).joinToString(" · ")
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        DetailsAmbientSurface(
            backgroundMode = backgroundMode,
            cinematicBackdrop = cinematicBackdrop,
            dominantTint = dominantTint,
            hasArtwork = hasHeroArtwork,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .navigationBarsPadding(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .height(56.dp)
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    AnimaGlassIconButton(
                        iconRes = AnimaIcons.ChevronLeft,
                        contentDescription = "Back",
                        size = 48.dp,
                        iconSize = 20.dp,
                        onClick = onDismiss,
                    )

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Download Episode ${picker.episode.number}",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = AnimaColors.TextPrimary,
                            maxLines = 1,
                        )
                        if (subtitleLine.isNotBlank()) {
                            Text(
                                text = subtitleLine,
                                style = MaterialTheme.typography.bodySmall,
                                color = AnimaColors.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    Box(
                        modifier = Modifier.size(48.dp).padding(end = 4.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (picker.isResolving) {
                            CircularProgressIndicator(color = AnimaColors.PrimaryAccent, modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        } else if (picker.candidates.isNotEmpty()) {
                            Text(
                                text = "${filtered.size}",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
                                color = AnimaColors.TextSecondary,
                            )
                        }
                    }
                }
                HorizontalDivider(thickness = 0.5.dp, color = Color.White.copy(alpha = 0.08f))

                if (picker.isResolving && picker.candidates.isNotEmpty()) {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth().height(2.dp),
                        color = AnimaColors.PrimaryAccent,
                        trackColor = Color.White.copy(alpha = 0.08f),
                    )
                }

                EpisodeDownloadStillHeader(
                    episode = picker.episode,
                    thumbUrl = thumbUrl,
                    subtitleCount = picker.subtitles.size,
                )

                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    CategoryTabItem("All (${picker.candidates.size})", picker.selectedCategory == null) { onSelectCategory(null) }
                    CategoryTabItem("Sub ($subCount)", picker.selectedCategory == AudioCategory.SUB) { onSelectCategory(AudioCategory.SUB) }
                    CategoryTabItem("Dub ($dubCount)", picker.selectedCategory == AudioCategory.DUB) { onSelectCategory(AudioCategory.DUB) }
                }
                HorizontalDivider(thickness = 0.5.dp, color = Color.White.copy(alpha = 0.08f))

                if (availableQualities.size > 1) {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        item(key = "all_qualities", contentType = "quality_chip") {
                            AnimaFilterChip(
                                label = "All Qualities",
                                selected = qualityFilter == null,
                                onClick = { qualityFilter = null },
                                unselectedContentColor = AnimaColors.TextPrimary,
                                selectedBorderColor = null,
                                unselectedBorderColor = null,
                                minHeight = 36.dp,
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 7.dp),
                            )
                        }
                        items(availableQualities, key = { it }, contentType = { "quality_chip" }) { q ->
                            AnimaFilterChip(
                                label = q,
                                selected = qualityFilter.equals(q, ignoreCase = true),
                                onClick = { qualityFilter = if (qualityFilter == q) null else q },
                                unselectedContentColor = AnimaColors.TextPrimary,
                                selectedBorderColor = null,
                                unselectedBorderColor = null,
                                minHeight = 36.dp,
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 7.dp),
                            )
                        }
                    }
                } else {
                    Spacer(modifier = Modifier.height(10.dp))
                }

                when {
                    picker.isResolving && picker.candidates.isEmpty() -> {
                        Column(
                            modifier = Modifier.fillMaxWidth().weight(1f),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
                        ) {
                            CircularProgressIndicator(color = AnimaColors.PrimaryAccent, modifier = Modifier.size(28.dp), strokeWidth = 2.5.dp)
                            Text("Finding download streams...", style = MaterialTheme.typography.bodySmall, color = AnimaColors.TextSecondary)
                        }
                    }

                    filtered.isEmpty() -> {
                        DownloadPickerEmptyState(picker = picker, modifier = Modifier.weight(1f))
                    }

                    else -> {
                        LazyColumn(
                            modifier = Modifier.fillMaxWidth().weight(1f),
                            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 24.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            itemsIndexed(
                                items = filtered,
                                key = { idx, c -> "${c.source.addonId}_${c.source.url}_${c.source.category}_$idx" },
                                contentType = { _, _ -> "download_candidate" },
                            ) { idx, candidate ->
                                DownloadStreamCandidateRow(
                                    candidate = candidate,
                                    isBestPick = idx == 0,
                                    subtitleCount = picker.subtitles.size,
                                    onClick = { onPickCandidate(candidate) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
