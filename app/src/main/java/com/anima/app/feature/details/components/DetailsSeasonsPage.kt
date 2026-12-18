package com.anima.app.feature.details.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.HorizontalDivider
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
import com.anima.app.core.datastore.DetailsBackgroundMode
import com.anima.app.core.designsystem.components.AnimaGlassIconButton
import com.anima.app.core.designsystem.components.AnimaIcons
import com.anima.app.core.designsystem.theme.AnimaColors
import com.anima.app.core.model.MergedEpisode
import com.anima.app.feature.details.state.EPISODE_PAGE_SIZE
import com.anima.app.feature.details.state.SeasonRelationChip

@Composable
internal fun SeasonsFullPage(
    currentTitle: String,
    backgroundMode: DetailsBackgroundMode,
    cinematicBackdrop: ImageBitmap?,
    dominantTint: Color,
    hasHeroArtwork: Boolean,
    seasonChips: List<SeasonRelationChip>,
    totalEpisodes: Int,
    rangeChunks: List<List<MergedEpisode>>,
    rangeLabels: List<String>,
    selectedRangeIndex: Int,
    onSelectRange: (Int) -> Unit,
    onJumpToEpisode: (Int) -> Unit,
    onSelectMainSeason: (String) -> Unit,
    onSelectRelatedAnime: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    BackHandler(onBack = onDismiss)

    val mainSeasons = remember(seasonChips) { seasonChips.filter { it.isMainSeason } }
    val relatedMovies = remember(seasonChips) {
        seasonChips.filter { chip ->
            !chip.isMainSeason && (
                chip.relationBadge?.contains("MOVIE", ignoreCase = true) == true ||
                    chip.label.contains("Movie", ignoreCase = true) ||
                    chip.metaLine?.contains("MOVIE", ignoreCase = true) == true
                )
        }
    }
    val relatedOvasAndSpecials = remember(seasonChips, relatedMovies) {
        val movieIds = relatedMovies.map { it.animeId }.toSet()
        seasonChips.filter { !it.isMainSeason && it.animeId !in movieIds }
    }
    var epInput by remember { mutableStateOf("") }

    DetailsAmbientSurface(
        backgroundMode = backgroundMode,
        cinematicBackdrop = cinematicBackdrop,
        dominantTint = dominantTint,
        hasArtwork = hasHeroArtwork,
    ) {
        Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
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
                        text = "Seasons & Collection",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = AnimaColors.TextPrimary,
                        maxLines = 1,
                    )
                    Text(
                        text = currentTitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = AnimaColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            HorizontalDivider(thickness = 0.5.dp, color = Color.White.copy(alpha = 0.08f))

            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .navigationBarsPadding(),
                contentPadding = PaddingValues(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (mainSeasons.isNotEmpty()) {
                    item(key = "hdr_seasons", contentType = "section_header") {
                        SectionLedgerHeader("Seasons (${mainSeasons.size})")
                    }
                    items(
                        items = mainSeasons,
                        key = { "season_row_${it.animeId}" },
                        contentType = { "season_row" },
                    ) { season ->
                        SeasonPosterLedgerRow(
                            season = season,
                            onClick = { if (season.isCurrent) onDismiss() else onSelectMainSeason(season.animeId) },
                        )
                    }
                }

                if (rangeChunks.size > 1) {
                    item(key = "hdr_ranges", contentType = "section_header") {
                        SectionLedgerHeader("Episode Ranges · $totalEpisodes Total")
                    }
                    if (totalEpisodes > 50) {
                        item(key = "ep_jump_bar", contentType = "jump_bar") {
                            EpisodeJumpBar(
                                epInput = epInput,
                                totalEpisodes = totalEpisodes,
                                onInputChange = { raw -> epInput = raw.filter { it.isDigit() }.take(5) },
                                onJump = { epInput.toIntOrNull()?.let(onJumpToEpisode) },
                            )
                        }
                    }
                    itemsIndexed(
                        items = rangeChunks,
                        key = { idx, _ -> "range_row_$idx" },
                        contentType = { _, _ -> "range_row" },
                    ) { idx, chunk ->
                        val firstEp = chunk.firstOrNull()?.number ?: (idx * EPISODE_PAGE_SIZE + 1)
                        val lastEp = chunk.lastOrNull()?.number ?: ((idx + 1) * EPISODE_PAGE_SIZE)
                        val rawLabel = rangeLabels.getOrNull(idx) ?: "$firstEp–$lastEp"
                        val displayLabel = if (rawLabel.contains('(')) rawLabel else "Episodes $rawLabel"
                        EpisodeRangeLedgerRow(
                            displayLabel = displayLabel,
                            episodeCount = chunk.size,
                            selected = idx == selectedRangeIndex,
                            onClick = { onSelectRange(idx) },
                        )
                    }
                }

                if (relatedMovies.isNotEmpty()) {
                    item(key = "hdr_movies", contentType = "section_header") {
                        SectionLedgerHeader("Movies (${relatedMovies.size})")
                    }
                    items(
                        items = relatedMovies,
                        key = { "movie_row_${it.animeId}" },
                        contentType = { "related_row" },
                    ) { rel ->
                        RelatedMediaLedgerRow(rel = rel, onClick = { onSelectRelatedAnime(rel.animeId) })
                    }
                }

                if (relatedOvasAndSpecials.isNotEmpty()) {
                    item(key = "hdr_ovas", contentType = "section_header") {
                        SectionLedgerHeader("OVAs & Specials (${relatedOvasAndSpecials.size})")
                    }
                    items(
                        items = relatedOvasAndSpecials,
                        key = { "ova_row_${it.animeId}" },
                        contentType = { "related_row" },
                    ) { rel ->
                        RelatedMediaLedgerRow(rel = rel, onClick = { onSelectRelatedAnime(rel.animeId) })
                    }
                }
            }
        }
    }
}
