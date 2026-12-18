package com.anima.app.feature.explore

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.anima.app.core.designsystem.components.AnimaIcons
import com.anima.app.core.designsystem.components.MonochromePill
import com.anima.app.core.designsystem.components.PillTone
import com.anima.app.core.designsystem.theme.AnimaColors
import com.anima.app.core.designsystem.theme.animaPressScale
import com.anima.app.core.model.AnimeFormat
import com.anima.app.core.model.AnimeSeason
import com.anima.app.core.model.CatalogSort

@Composable
internal fun ExploreSearchBarRow(
    query: String,
    activeFilterCount: Int,
    onQueryChange: (String) -> Unit,
    onSubmitQuery: () -> Unit,
    onOpenFilters: () -> Unit,
) {
    val focusManager = LocalFocusManager.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(AnimaColors.SurfaceLow)
                .border(
                    1.dp,
                    if (query.isNotEmpty()) AnimaColors.HairlineBorderStrong else AnimaColors.HairlineBorder,
                    RoundedCornerShape(12.dp),
                )
                .padding(start = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                painter = painterResource(AnimaIcons.Search),
                contentDescription = null,
                tint = AnimaColors.TextMuted,
                modifier = Modifier.size(18.dp),
            )
            Box(modifier = Modifier.weight(1f)) {
                if (query.isEmpty()) {
                    Text(
                        text = "Search anime titles...",
                        style = MaterialTheme.typography.bodyLarge,
                        color = AnimaColors.TextMuted,
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(
                        onSearch = {
                            focusManager.clearFocus()
                            onSubmitQuery()
                        },
                    ),
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = AnimaColors.TextPrimary),
                    cursorBrush = SolidColor(AnimaColors.PrimaryAccent),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (query.isNotEmpty()) {
                IconButton(
                    onClick = { onQueryChange("") },
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        painter = painterResource(AnimaIcons.Close),
                        contentDescription = "Clear search",
                        tint = AnimaColors.TextSecondary,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }

        val active = activeFilterCount > 0
        Box(
            modifier = Modifier
                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(if (active) AnimaColors.PrimaryAccent else AnimaColors.SurfaceLow)
                .border(1.dp, AnimaColors.HairlineBorder, RoundedCornerShape(12.dp))
                .animaPressScale(onClick = onOpenFilters)
                .padding(horizontal = 14.dp),
            contentAlignment = Alignment.Center,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Icon(
                    painter = painterResource(AnimaIcons.Filter),
                    contentDescription = "Filters",
                    tint = if (active) AnimaColors.OnPrimary else AnimaColors.TextPrimary,
                    modifier = Modifier.size(16.dp),
                )
                if (active) {
                    Text(
                        text = activeFilterCount.toString(),
                        style = MaterialTheme.typography.labelMedium,
                        color = AnimaColors.OnPrimary,
                    )
                }
            }
        }
    }
}

@Composable
internal fun ExploreActiveFilterPills(
    filter: ExploreFilterState,
    onToggleGenre: (String) -> Unit,
    onToggleFormat: (AnimeFormat) -> Unit,
    onToggleSeason: (AnimeSeason) -> Unit,
    onToggleYear: (Int) -> Unit,
    onSelectSort: (CatalogSort) -> Unit,
    onClearFilters: () -> Unit,
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.padding(bottom = 10.dp),
    ) {
        filter.genre?.let { genre ->
            item(key = "active_genre", contentType = "filter_pill") {
                MonochromePill(text = "$genre ×", tone = PillTone.Selected, onClick = { onToggleGenre(genre) })
            }
        }
        filter.format?.let { format ->
            item(key = "active_format", contentType = "filter_pill") {
                MonochromePill(text = "${format.name} ×", tone = PillTone.Selected, onClick = { onToggleFormat(format) })
            }
        }
        filter.season?.let { season ->
            item(key = "active_season", contentType = "filter_pill") {
                MonochromePill(text = "${season.name} ×", tone = PillTone.Selected, onClick = { onToggleSeason(season) })
            }
        }
        filter.year?.let { year ->
            item(key = "active_year", contentType = "filter_pill") {
                MonochromePill(text = "$year ×", tone = PillTone.Selected, onClick = { onToggleYear(year) })
            }
        }
        if (filter.sort != CatalogSort.POPULARITY) {
            val sortLabel = ExploreFilterCatalog.sorts.firstOrNull { it.first == filter.sort }?.second ?: filter.sort.name
            item(key = "active_sort", contentType = "filter_pill") {
                MonochromePill(
                    text = "Sort: $sortLabel ×",
                    tone = PillTone.Selected,
                    onClick = { onSelectSort(CatalogSort.POPULARITY) },
                )
            }
        }
        item(key = "clear_all_filters", contentType = "filter_pill") {
            MonochromePill(text = "Clear all", tone = PillTone.Neutral, onClick = onClearFilters)
        }
    }
}

@Composable
internal fun ExploreRecentSearchesSection(
    recentSearches: List<String>,
    onApplyRecentSearch: (String) -> Unit,
    onClearRecentSearches: () -> Unit,
) {
    Column(modifier = Modifier.padding(bottom = 10.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Recent Searches",
                style = MaterialTheme.typography.labelMedium,
                color = AnimaColors.TextSecondary,
            )
            TextButton(
                onClick = onClearRecentSearches,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
            ) {
                Text("Clear", style = MaterialTheme.typography.labelSmall, color = AnimaColors.TextMuted)
            }
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items(
                items = recentSearches,
                key = { "recent_$it" },
                contentType = { "recent_pill" },
            ) { term ->
                MonochromePill(
                    text = term,
                    tone = PillTone.Neutral,
                    leadingIcon = painterResource(AnimaIcons.History),
                    onClick = { onApplyRecentSearch(term) },
                )
            }
        }
    }
}
