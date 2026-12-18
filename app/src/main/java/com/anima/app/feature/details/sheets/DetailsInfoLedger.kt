package com.anima.app.feature.details.sheets

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.anima.app.core.designsystem.components.AnimaAsyncImage
import com.anima.app.core.designsystem.components.AnimaIcons
import com.anima.app.core.designsystem.components.PosterCard
import com.anima.app.core.designsystem.theme.AnimaColors
import com.anima.app.core.designsystem.theme.animaPressScale
import com.anima.app.core.model.AnimeCard
import com.anima.app.core.model.AnimeFormat
import com.anima.app.core.model.AnimeMeta
import com.anima.app.core.model.AnimeStatus
import com.anima.app.core.model.AnimeTag
import com.anima.app.feature.details.state.SeasonRelationChip
import java.util.Locale

@Composable
internal fun InfoSectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
        color = AnimaColors.TextPrimary,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun InfoTagsFlowSection(tags: List<AnimeTag>) {
    Column(
        modifier = Modifier.padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        InfoSectionHeader("Themes & Keywords")
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            tags.forEach { tag ->
                val label = if (tag.rank != null && tag.rank > 0) "${tag.name} · ${tag.rank}%" else tag.name
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color.White.copy(alpha = 0.08f))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        color = AnimaColors.TextSecondary,
                    )
                }
            }
        }
    }
}

@Composable
internal fun InfoFranchiseSection(
    entries: List<SeasonRelationChip>,
    onSelect: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(modifier = Modifier.padding(horizontal = 20.dp)) { InfoSectionHeader("Related in Franchise") }
        LazyRow(
            contentPadding = PaddingValues(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(entries, key = { "info_rel_${it.animeId}" }, contentType = { "franchise_card" }) { rel ->
                Column(
                    modifier = Modifier
                        .width(106.dp)
                        .animaPressScale(pressedScale = 0.96f, onClick = { onSelect(rel.animeId) }),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(2f / 3f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(AnimaColors.SurfaceLow),
                    ) {
                        AnimaAsyncImage(
                            url = rel.poster,
                            contentDescription = rel.label,
                            enableCrossfade = true,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    Text(
                        text = rel.label,
                        style = MaterialTheme.typography.labelMedium,
                        color = AnimaColors.TextPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
internal fun InfoSimilarTitlesSection(
    recommendations: List<AnimeCard>,
    onSelect: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(modifier = Modifier.padding(horizontal = 20.dp)) { InfoSectionHeader("Similar Titles") }
        LazyRow(
            contentPadding = PaddingValues(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(recommendations, key = { "info_rec_${it.id}" }, contentType = { "similar_card" }) { rec ->
                PosterCard(
                    anime = rec,
                    width = 108.dp,
                    onClick = { onSelect(rec.id) },
                )
            }
        }
    }
}

@Composable
internal fun InfoExternalLinksSection(
    links: List<Pair<String, String>>,
    onOpenExternalLink: (String) -> Unit,
) {
    Column(
        modifier = Modifier.padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        InfoSectionHeader("External Links")
        links.forEachIndexed { idx, (name, url) ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .clickable { onOpenExternalLink(url) }
                    .padding(vertical = 13.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = name,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    color = AnimaColors.TextPrimary,
                )
                Icon(
                    painter = painterResource(AnimaIcons.ChevronRight),
                    contentDescription = "Open $name",
                    tint = AnimaColors.TextSecondary,
                    modifier = Modifier.size(16.dp),
                )
            }
            if (idx < links.lastIndex) {
                HorizontalDivider(thickness = 0.5.dp, color = Color.White.copy(alpha = 0.08f))
            }
        }
    }
}

internal fun buildBroadcastRows(detail: AnimeMeta): List<Pair<String, String>> = buildList {
    detail.format.takeIf { it != AnimeFormat.UNKNOWN }?.let { add("Format" to it.name.replace('_', ' ')) }
    detail.status.takeIf { it != AnimeStatus.UNKNOWN }?.let { st ->
        add("Status" to st.name.lowercase(Locale.US).replace('_', ' ').replaceFirstChar { it.uppercase(Locale.US) })
    }
    detail.episodeCount?.takeIf { it > 0 }?.let { eps ->
        val dur = detail.durationMinutes?.takeIf { it > 0 }?.let { " · ${it}m/ep" }.orEmpty()
        add("Episodes" to "$eps$dur")
    }
    val seasonStr = detail.season?.name?.lowercase(Locale.US)?.replaceFirstChar { it.uppercase(Locale.US) }
    if (seasonStr != null && detail.year != null) add("Premiered" to "$seasonStr ${detail.year}")
    val aired = listOfNotNull(
        detail.startDate?.takeIf { it.isNotBlank() },
        detail.endDate?.takeIf { it.isNotBlank() },
    ).joinToString(" → ")
    if (aired.isNotBlank()) add("Broadcast" to aired)
    detail.sourceMaterial?.takeIf { it.isNotBlank() }?.let { raw ->
        add("Source" to raw.lowercase(Locale.US).replace('_', ' ').replaceFirstChar { it.uppercase(Locale.US) })
    }
    detail.countryOfOrigin?.takeIf { it.isNotBlank() }?.let { add("Origin" to it.uppercase(Locale.US)) }
}
