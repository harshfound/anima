package com.anima.app.feature.details

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.anima.app.R
import com.anima.app.core.datastore.DetailsBackgroundMode
import com.anima.app.core.designsystem.components.AnimaAsyncImage
import com.anima.app.core.designsystem.theme.AnimaColors
import com.anima.app.core.designsystem.theme.animaPressScale
import com.anima.app.core.model.AudioCategory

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

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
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
                // Edge-to-Edge Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .height(56.dp)
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .animaPressScale(pressedScale = 0.92f, onClick = onDismiss),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_chevron_left),
                            contentDescription = "Back",
                            tint = Color.White,
                            modifier = Modifier.size(22.dp),
                        )
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Download Episode ${picker.episode.number}",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = AnimaColors.TextPrimary,
                            maxLines = 1,
                        )
                        val subLine = listOfNotNull(
                            animeTitle.takeIf { it.isNotBlank() },
                            seasonLabel?.takeIf { it.isNotBlank() },
                        ).joinToString(" · ")
                        if (subLine.isNotBlank()) {
                            Text(
                                text = subLine,
                                style = MaterialTheme.typography.bodySmall,
                                color = AnimaColors.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .padding(end = 4.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (picker.isResolving) {
                            CircularProgressIndicator(
                                color = AnimaColors.PrimaryAccent,
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                            )
                        } else if (picker.candidates.isNotEmpty()) {
                            Text(
                                text = "${filtered.size}",
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontFeatureSettings = "tnum",
                                ),
                                color = AnimaColors.TextSecondary,
                            )
                        }
                    }
                }
                HorizontalDivider(thickness = 0.5.dp, color = Color.White.copy(alpha = 0.08f))

                if (picker.isResolving && picker.candidates.isNotEmpty()) {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.dp),
                        color = AnimaColors.PrimaryAccent,
                        trackColor = Color.White.copy(alpha = 0.08f),
                    )
                }

                // Edge-to-Edge Unboxed Episode Still Header
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 7.2f)
                        .background(AnimaColors.SurfaceLow),
                ) {
                    if (!thumbUrl.isNullOrBlank()) {
                        AnimaAsyncImage(
                            url = thumbUrl,
                            contentDescription = picker.episode.displayTitle,
                            enableCrossfade = true,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    0.0f to Color.Transparent,
                                    0.35f to Color.Black.copy(alpha = 0.28f),
                                    1.0f to Color.Black.copy(alpha = 0.88f),
                                ),
                            ),
                    )
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Text(
                            text = buildList {
                                add("EPISODE ${picker.episode.number}")
                                picker.episode.durationSeconds?.takeIf { it >= 60 }?.let { add("${it / 60} MIN") }
                                if (picker.subtitles.isNotEmpty()) add("${picker.subtitles.size} SUBS")
                            }.joinToString(" · "),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.6.sp,
                            ),
                            color = AnimaColors.TextSecondary,
                        )
                        Text(
                            text = picker.episode.displayTitle,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = AnimaColors.TextPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        picker.episode.synopsis?.takeIf { it.isNotBlank() }?.let { syn ->
                            Text(
                                text = syn,
                                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 17.sp),
                                color = AnimaColors.TextSecondary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(top = 2.dp),
                            )
                        }
                    }
                }

                // Underline Audio Tabs (Clean, zero outer box)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    CategoryTabItem(
                        label = "All (${picker.candidates.size})",
                        selected = picker.selectedCategory == null,
                        onClick = { onSelectCategory(null) },
                    )
                    CategoryTabItem(
                        label = "Sub ($subCount)",
                        selected = picker.selectedCategory == AudioCategory.SUB,
                        onClick = { onSelectCategory(AudioCategory.SUB) },
                    )
                    CategoryTabItem(
                        label = "Dub ($dubCount)",
                        selected = picker.selectedCategory == AudioCategory.DUB,
                        onClick = { onSelectCategory(AudioCategory.DUB) },
                    )
                }
                HorizontalDivider(thickness = 0.5.dp, color = Color.White.copy(alpha = 0.08f))

                if (availableQualities.size > 1) {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        item {
                            QualityFilterChip(
                                label = "All Qualities",
                                selected = qualityFilter == null,
                                onClick = { qualityFilter = null },
                            )
                        }
                        items(availableQualities, key = { it }) { q ->
                            QualityFilterChip(
                                label = q,
                                selected = qualityFilter.equals(q, ignoreCase = true),
                                onClick = { qualityFilter = if (qualityFilter == q) null else q },
                            )
                        }
                    }
                } else {
                    Spacer(modifier = Modifier.height(10.dp))
                }

                when {
                    picker.isResolving && picker.candidates.isEmpty() -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
                        ) {
                            CircularProgressIndicator(
                                color = AnimaColors.PrimaryAccent,
                                modifier = Modifier.size(28.dp),
                                strokeWidth = 2.5.dp,
                            )
                            Text(
                                text = "Finding download streams...",
                                style = MaterialTheme.typography.bodySmall,
                                color = AnimaColors.TextSecondary,
                            )
                        }
                    }

                    filtered.isEmpty() -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .padding(horizontal = 24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
                        ) {
                            Text(
                                text = when {
                                    picker.noStreamAddonsConfigured -> "No streaming extensions enabled"
                                    picker.candidates.isNotEmpty() -> "No sources match this filter"
                                    else -> picker.errorMessage ?: "No downloadable streams available"
                                },
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = AnimaColors.TextPrimary,
                            )
                            Text(
                                text = when {
                                    picker.noStreamAddonsConfigured -> "Enable a video extension in Settings -> Extensions to download episodes."
                                    picker.candidates.isNotEmpty() -> "Switch Sub/Dub tabs or select All Qualities."
                                    else -> "Try again later or switch audio category."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = AnimaColors.TextSecondary,
                            )
                        }
                    }

                    else -> {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 24.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            itemsIndexed(
                                items = filtered,
                                key = { idx, c -> "${c.source.addonId}_${c.source.url}_${c.source.category}_$idx" },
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
