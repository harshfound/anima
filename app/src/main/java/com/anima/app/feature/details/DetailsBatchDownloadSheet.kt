package com.anima.app.feature.details

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.draw.alpha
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
import com.anima.app.core.data.DownloadEntity
import com.anima.app.core.data.MergedEpisode
import com.anima.app.core.datastore.DetailsBackgroundMode
import com.anima.app.core.designsystem.components.AnimaAsyncImage
import com.anima.app.core.designsystem.theme.AnimaColors
import com.anima.app.core.designsystem.theme.animaPressScale
import com.anima.app.core.model.AudioCategory
import com.anima.app.core.model.DownloadStatus

@Composable
internal fun BatchDownloadSheet(
    animeTitle: String,
    seasonLabel: String?,
    posterUrl: String?,
    backdropUrl: String?,
    backgroundMode: DetailsBackgroundMode,
    cinematicBackdrop: ImageBitmap?,
    dominantTint: Color,
    hasHeroArtwork: Boolean,
    episodes: List<MergedEpisode>,
    downloadsByEpisode: Map<Int, DownloadEntity>,
    defaultCategory: AudioCategory,
    defaultQuality: String,
    onStartBatch: (AudioCategory, String, List<MergedEpisode>) -> Unit,
    onDismiss: () -> Unit,
) {
    var category by remember { mutableStateOf(defaultCategory) }
    var quality by remember { mutableStateOf(defaultQuality) }
    var activePreset by remember { mutableStateOf<BatchDownloadScope?>(BatchDownloadScope.REMAINING) }

    val releasedEpisodes = remember(episodes) { episodes.filter { it.isReleased } }
    val undownloaded = remember(releasedEpisodes, downloadsByEpisode) {
        releasedEpisodes.filter { ep ->
            val existing = downloadsByEpisode[ep.number]
            existing == null || DownloadStatus.fromWire(existing.status) == DownloadStatus.FAILED
        }
    }
    val downloadedCount = remember(releasedEpisodes, downloadsByEpisode) {
        releasedEpisodes.count { ep ->
            val status = downloadsByEpisode[ep.number]?.let { DownloadStatus.fromWire(it.status) }
            status == DownloadStatus.COMPLETED
        }
    }

    var selectedNumbers by remember(releasedEpisodes, downloadsByEpisode) {
        mutableStateOf(undownloaded.map { it.number }.toSet())
    }
    val selectedEpisodes = remember(releasedEpisodes, selectedNumbers) {
        releasedEpisodes.filter { it.number in selectedNumbers }
    }

    fun applyPreset(preset: BatchDownloadScope) {
        activePreset = preset
        selectedNumbers = when (preset) {
            BatchDownloadScope.REMAINING -> undownloaded.map { it.number }.toSet()
            BatchDownloadScope.NEXT_5 -> undownloaded.take(5).map { it.number }.toSet()
            BatchDownloadScope.NEXT_10 -> undownloaded.take(10).map { it.number }.toSet()
            BatchDownloadScope.ALL -> releasedEpisodes.map { it.number }.toSet()
        }
    }

    val offlineFraction = if (releasedEpisodes.isNotEmpty()) {
        (downloadedCount.toFloat() / releasedEpisodes.size).coerceIn(0f, 1f)
    } else {
        0f
    }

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
            Column(modifier = Modifier.fillMaxSize()) {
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
                            text = "Batch Download",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = AnimaColors.TextPrimary,
                            maxLines = 1,
                        )
                        val subtitleText = listOfNotNull(
                            animeTitle.takeIf { it.isNotBlank() },
                            seasonLabel?.takeIf { it.isNotBlank() },
                        ).joinToString(" · ")
                        if (subtitleText.isNotBlank()) {
                            Text(
                                text = subtitleText,
                                style = MaterialTheme.typography.bodySmall,
                                color = AnimaColors.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    Text(
                        text = "${selectedEpisodes.size} selected",
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontFeatureSettings = "tnum",
                        ),
                        color = AnimaColors.TextSecondary,
                        modifier = Modifier.padding(end = 10.dp),
                    )
                }
                HorizontalDivider(thickness = 0.5.dp, color = Color.White.copy(alpha = 0.08f))

                // Offline Progress Summary
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "$downloadedCount of ${releasedEpisodes.size} downloaded",
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontFeatureSettings = "tnum",
                            ),
                            color = AnimaColors.TextPrimary,
                        )
                        Text(
                            text = "${undownloaded.size} remaining",
                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                            color = AnimaColors.TextSecondary,
                        )
                    }
                    LinearProgressIndicator(
                        progress = { offlineFraction },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(CircleShape),
                        color = AnimaColors.SemanticAiring,
                        trackColor = Color.White.copy(alpha = 0.12f),
                    )
                }

                // Clean Non-Clipping Audio + Quality Controls (Separated cleanly with zero clip)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Audio",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                            color = AnimaColors.TextMuted,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AudioCategory.entries.forEach { cat ->
                                BatchOptionPill(
                                    label = cat.name,
                                    selected = cat == category,
                                    onClick = { category = cat },
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Quality",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                            color = AnimaColors.TextMuted,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("1080p", "720p", "480p").forEach { q ->
                                BatchOptionPill(
                                    label = q,
                                    selected = q == quality,
                                    onClick = { quality = q },
                                )
                            }
                        }
                    }
                }

                // Quick Select Presets
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(BatchDownloadScope.entries, key = { it.name }) { preset ->
                        BatchOptionPill(
                            label = preset.label,
                            selected = activePreset == preset,
                            onClick = { applyPreset(preset) },
                        )
                    }
                    if (selectedNumbers.isNotEmpty()) {
                        item(key = "clear_selection") {
                            BatchOptionPill(
                                label = "Clear",
                                selected = false,
                                onClick = {
                                    activePreset = null
                                    selectedNumbers = emptySet()
                                },
                            )
                        }
                    }
                }

                HorizontalDivider(thickness = 0.5.dp, color = Color.White.copy(alpha = 0.08f))

                // Clean Edge-to-Edge Episode Checklist Ledger (Zero stacked cards)
                if (releasedEpisodes.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "No released episodes available to download yet",
                            style = MaterialTheme.typography.bodyMedium,
                            color = AnimaColors.TextMuted,
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentPadding = PaddingValues(bottom = 16.dp),
                    ) {
                        itemsIndexed(
                            items = releasedEpisodes,
                            key = { _, ep -> "batch_ep_${ep.number}_${ep.id}" },
                        ) { idx, ep ->
                            val downloadStatus = downloadsByEpisode[ep.number]?.let { DownloadStatus.fromWire(it.status) }
                            val checked = ep.number in selectedNumbers
                            BatchEpisodeLedgerRow(
                                episode = ep,
                                fallbackThumb = backdropUrl ?: posterUrl,
                                downloadStatus = downloadStatus,
                                checked = checked,
                                onToggle = {
                                    activePreset = null
                                    selectedNumbers = if (checked) {
                                        selectedNumbers - ep.number
                                    } else {
                                        selectedNumbers + ep.number
                                    }
                                },
                            )
                            if (idx < releasedEpisodes.lastIndex) {
                                HorizontalDivider(
                                    thickness = 0.5.dp,
                                    color = Color.White.copy(alpha = 0.07f),
                                    modifier = Modifier.padding(horizontal = 20.dp),
                                )
                            }
                        }
                    }
                }

                // Docked CTA Bar
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                0.0f to Color.Transparent,
                                0.25f to Color.Black.copy(alpha = 0.88f),
                                1.0f to Color.Black.copy(alpha = 0.96f),
                            ),
                        )
                        .navigationBarsPadding()
                        .padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 16.dp),
                ) {
                    Button(
                        onClick = {
                            if (selectedEpisodes.isNotEmpty()) {
                                onStartBatch(category, quality, selectedEpisodes)
                            }
                        },
                        enabled = selectedEpisodes.isNotEmpty(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AnimaColors.PrimaryAccent,
                            contentColor = AnimaColors.OnPrimary,
                            disabledContainerColor = Color.White.copy(alpha = 0.12f),
                            disabledContentColor = AnimaColors.TextMuted,
                        ),
                        shape = RoundedCornerShape(999.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_download),
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = when (selectedEpisodes.size) {
                                0 -> "Select Episodes to Download"
                                1 -> "Download 1 Episode ($quality · ${category.name})"
                                else -> "Download ${selectedEpisodes.size} Episodes ($quality · ${category.name})"
                            },
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BatchOptionPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .defaultMinSize(minHeight = 36.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(if (selected) AnimaColors.PrimaryAccent else Color.White.copy(alpha = 0.08f))
            .animaPressScale(pressedScale = 0.95f, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            ),
            color = if (selected) AnimaColors.OnPrimary else AnimaColors.TextPrimary,
        )
    }
}

@Composable
private fun BatchEpisodeLedgerRow(
    episode: MergedEpisode,
    fallbackThumb: String?,
    downloadStatus: DownloadStatus?,
    checked: Boolean,
    onToggle: () -> Unit,
) {
    val isAlreadyCompleted = downloadStatus == DownloadStatus.COMPLETED
    val statusBadge = when (downloadStatus) {
        DownloadStatus.COMPLETED -> "Downloaded" to AnimaColors.SemanticAiring
        DownloadStatus.DOWNLOADING -> "Downloading" to AnimaColors.PrimaryAccent
        DownloadStatus.QUEUED -> "Queued" to AnimaColors.TextSecondary
        DownloadStatus.PAUSED -> "Paused" to AnimaColors.TextSecondary
        DownloadStatus.FAILED -> "Retry" to AnimaColors.SemanticError
        null -> null
    }
    val thumb = episode.thumbnail?.takeIf { it.isNotBlank() } ?: fallbackThumb

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (isAlreadyCompleted && !checked) 0.62f else 1f)
            .background(if (checked) Color.White.copy(alpha = 0.055f) else Color.Transparent)
            .clickable(onClick = onToggle)
            .padding(horizontal = 20.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(20.dp)
                .clip(CircleShape)
                .background(if (checked) AnimaColors.PrimaryAccent else Color.Transparent)
                .border(
                    width = 1.5.dp,
                    color = if (checked) AnimaColors.PrimaryAccent else Color.White.copy(alpha = 0.35f),
                    shape = CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) {
                Icon(
                    painter = painterResource(R.drawable.ic_check),
                    contentDescription = "Selected",
                    tint = AnimaColors.OnPrimary,
                    modifier = Modifier.size(12.dp),
                )
            }
        }

        Box(
            modifier = Modifier
                .width(74.dp)
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(7.dp))
                .background(AnimaColors.SurfaceLow),
        ) {
            if (!thumb.isNullOrBlank()) {
                AnimaAsyncImage(
                    url = thumb,
                    contentDescription = episode.displayTitle,
                    enableCrossfade = true,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            val meta = buildList<String> {
                add("E%02d".format(episode.number))
                episode.durationSeconds?.takeIf { it >= 60 }?.let { add("${it / 60}m") }
                if (episode.isFiller) add("Filler")
                if (episode.isWatched) add("Watched")
            }.joinToString(" · ")
            Text(
                text = meta,
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                color = if (checked) AnimaColors.TextSecondary else AnimaColors.TextMuted,
                maxLines = 1,
            )
            Text(
                text = episode.displayTitle,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = AnimaColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        if (statusBadge != null) {
            Text(
                text = statusBadge.first,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
                color = statusBadge.second,
            )
        }
    }
}
