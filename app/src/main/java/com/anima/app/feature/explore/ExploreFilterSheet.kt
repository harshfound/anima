package com.anima.app.feature.explore

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.anima.app.core.designsystem.components.MonochromePill
import com.anima.app.core.designsystem.components.PillTone
import com.anima.app.core.designsystem.theme.AnimaColors
import com.anima.app.core.model.AnimeFormat
import com.anima.app.core.model.AnimeSeason
import com.anima.app.core.model.CatalogSort

internal object ExploreFilterCatalog {
    val genres = listOf(
        "Action",
        "Adventure",
        "Comedy",
        "Drama",
        "Fantasy",
        "Horror",
        "Mecha",
        "Music",
        "Mystery",
        "Psychological",
        "Romance",
        "Sci-Fi",
        "Slice of Life",
        "Sports",
        "Supernatural",
        "Thriller",
    )

    val seasons = listOf(
        AnimeSeason.WINTER to "Winter",
        AnimeSeason.SPRING to "Spring",
        AnimeSeason.SUMMER to "Summer",
        AnimeSeason.FALL to "Fall",
    )

    val formats = listOf(
        AnimeFormat.TV to "TV",
        AnimeFormat.MOVIE to "Movie",
        AnimeFormat.OVA to "OVA",
        AnimeFormat.ONA to "ONA",
        AnimeFormat.SPECIAL to "Special",
    )

    val years: List<Int> = (2026 downTo 1995).toList()

    val sorts = listOf(
        CatalogSort.POPULARITY to "Popular",
        CatalogSort.TRENDING to "Trending",
        CatalogSort.SCORE to "Top Rated",
        CatalogSort.START_DATE to "Newest",
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun ExploreFilterSheet(
    filter: ExploreFilterState,
    onSelectSort: (CatalogSort) -> Unit,
    onToggleFormat: (AnimeFormat) -> Unit,
    onToggleSeason: (AnimeSeason) -> Unit,
    onToggleGenre: (String) -> Unit,
    onToggleYear: (Int) -> Unit,
    onClearFilters: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = AnimaColors.SurfaceLow,
        contentColor = AnimaColors.TextPrimary,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Filter Catalog",
                    style = MaterialTheme.typography.titleLarge,
                    color = AnimaColors.TextPrimary,
                )
                TextButton(onClick = onClearFilters) {
                    Text(
                        text = "Reset",
                        style = MaterialTheme.typography.labelLarge,
                        color = AnimaColors.TextSecondary,
                    )
                }
            }

            FilterSection(title = "Sort") {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ExploreFilterCatalog.sorts.forEach { (sort, label) ->
                        MonochromePill(
                            text = label,
                            tone = if (filter.sort == sort) PillTone.Selected else PillTone.Neutral,
                            onClick = { onSelectSort(sort) },
                        )
                    }
                }
            }

            FilterSection(title = "Format") {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ExploreFilterCatalog.formats.forEach { (wire, label) ->
                        MonochromePill(
                            text = label,
                            tone = if (filter.format == wire) PillTone.Selected else PillTone.Neutral,
                            onClick = { onToggleFormat(wire) },
                        )
                    }
                }
            }

            FilterSection(title = "Season") {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ExploreFilterCatalog.seasons.forEach { (wire, label) ->
                        MonochromePill(
                            text = label,
                            tone = if (filter.season == wire) PillTone.Selected else PillTone.Neutral,
                            onClick = { onToggleSeason(wire) },
                        )
                    }
                }
            }

            FilterSection(title = "Genre") {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ExploreFilterCatalog.genres.forEach { genre ->
                        MonochromePill(
                            text = genre,
                            tone = if (filter.genre == genre) PillTone.Selected else PillTone.Neutral,
                            onClick = { onToggleGenre(genre) },
                        )
                    }
                }
            }

            FilterSection(title = "Year") {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(
                        items = ExploreFilterCatalog.years,
                        key = { "yr_$it" },
                        contentType = { "year_pill" },
                    ) { year ->
                        MonochromePill(
                            text = year.toString(),
                            tone = if (filter.year == year) PillTone.Selected else PillTone.Neutral,
                            onClick = { onToggleYear(year) },
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(999.dp),
                    border = BorderStroke(1.dp, AnimaColors.HairlineBorderStrong),
                ) {
                    Text("Close", color = AnimaColors.TextPrimary)
                }
                Button(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AnimaColors.PrimaryAccent,
                        contentColor = AnimaColors.OnPrimary,
                    ),
                ) {
                    Text(
                        text = "Show Results",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = AnimaColors.OnPrimary,
                    )
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun FilterSection(
    title: String,
    content: @Composable () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            color = AnimaColors.TextSecondary,
        )
        content()
    }
}
