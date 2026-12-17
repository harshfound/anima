package com.anima.app.feature.details

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.anima.app.R
import com.anima.app.core.datastore.DetailsBackgroundMode
import com.anima.app.core.designsystem.components.AnimaAsyncImage
import com.anima.app.core.designsystem.components.AnimaTitleLogo
import com.anima.app.core.designsystem.components.PosterCard
import com.anima.app.core.designsystem.theme.AnimaColors
import com.anima.app.core.designsystem.theme.animaPressScale
import com.anima.app.core.model.AnimeFormat
import com.anima.app.core.model.AnimeMeta
import com.anima.app.core.model.AnimeStatus
import java.util.Locale

private val InfoStarGold = Color(0xFFF5C518)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MoreDetailsSheet(
    detail: AnimeMeta,
    franchiseTitle: String?,
    seasonChips: List<SeasonRelationChip>,
    backgroundMode: DetailsBackgroundMode,
    cinematicBackdrop: ImageBitmap?,
    dominantTint: Color,
    hasHeroArtwork: Boolean,
    onWatchTrailer: (() -> Unit)?,
    onOpenExternalLink: (String) -> Unit,
    onSelectRelatedAnime: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val heroArtUrl = detail.banner ?: detail.poster
    val canonicalTitle = franchiseTitle?.takeIf { it.isNotBlank() } ?: detail.displayTitle
    val cleanSynopsis = remember(detail.synopsis) { cleanSynopsisCopy(detail.synopsis) }

    val animationStudios = remember(detail.studios) {
        detail.studios.filter { it.isAnimationStudio }
            .map { it.name.trim() }
            .filter { it.isNotBlank() }
            .distinctBy { it.lowercase() }
    }
    val producers = remember(detail.studios, animationStudios) {
        val animKeys = animationStudios.map { it.lowercase() }.toSet()
        detail.studios.filter { !it.isAnimationStudio }
            .map { it.name.trim() }
            .filter { it.isNotBlank() && it.lowercase() !in animKeys }
            .distinctBy { it.lowercase() }
    }
    val safeTags = remember(detail.tags) {
        detail.tags.filter { !it.isSpoiler }.distinctBy { it.name.lowercase() }.take(14)
    }
    val titleRows = remember(detail.titles) {
        buildList {
            detail.titles.english?.takeIf { it.isNotBlank() }?.let { add("English" to it) }
            detail.titles.romaji?.takeIf { it.isNotBlank() }?.let { add("Romaji" to it) }
            detail.titles.native?.takeIf { it.isNotBlank() }?.let { add("Native" to it) }
            val syns = detail.titles.synonyms.map { it.trim() }.filter { it.isNotBlank() }.distinct().take(3)
            if (syns.isNotEmpty()) add("Also known as" to syns.joinToString(", "))
        }
    }
    val specRows = remember(detail, animationStudios, producers) {
        buildList {
            if (animationStudios.isNotEmpty()) add("Studio" to animationStudios.joinToString(", "))
            if (producers.isNotEmpty()) add("Producers" to producers.take(4).joinToString(", "))
            addAll(buildBroadcastRows(detail))
        }
    }
    val externalLinks = remember(detail) {
        buildList {
            detail.siteUrl?.takeIf { it.isNotBlank() }?.let { add("AniList" to it) }
            detail.ids.mal?.let { malId -> add("MyAnimeList" to "https://myanimelist.net/anime/$malId") }
            detail.ids.tmdb?.let { tmdbId -> add("TMDB" to "https://www.themoviedb.org/tv/$tmdbId") }
        }
    }

    val scoreText = detail.score?.let { s ->
        val normalized = if (s > 10.0) s / 10.0 else s
        String.format(Locale.US, "%.1f", normalized)
    }
    val popularityText = detail.popularity?.takeIf { it > 0 }?.let(::formatCompactCount)
    val durationText = buildList {
        detail.episodeCount?.takeIf { it > 0 }?.let { add(if (it == 1) "1 Ep" else "$it Eps") }
        detail.durationMinutes?.takeIf { it > 0 }?.let { add("${it}m") }
    }.joinToString(" · ").takeIf { it.isNotBlank() }
    val quickSpecLine = remember(detail) {
        buildList {
            detail.format.takeIf { it != AnimeFormat.UNKNOWN }?.let { add(it.name.replace('_', ' ')) }
            detail.year?.let { add(it.toString()) }
            add(if (detail.hasDub) "SUB · DUB" else "SUB")
            detail.countryOfOrigin?.takeIf { it.isNotBlank() }?.let { add(it.uppercase()) }
        }.joinToString("  ·  ")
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
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .height(56.dp)
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.10f))
                            .border(0.5.dp, Color.White.copy(alpha = 0.22f), CircleShape)
                            .animaPressScale(pressedScale = 0.92f, onClick = onDismiss),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_chevron_left),
                            contentDescription = "Back",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp),
                        )
                    }

                    Text(
                        text = "About",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = AnimaColors.TextPrimary,
                    )

                    Spacer(modifier = Modifier.size(44.dp))
                }
                HorizontalDivider(thickness = 0.5.dp, color = Color.White.copy(alpha = 0.08f))

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .navigationBarsPadding()
                        .padding(bottom = 36.dp),
                    verticalArrangement = Arrangement.spacedBy(24.dp),
                ) {
                    // Header Poster & Typography Identity
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 20.dp, end = 20.dp, top = 18.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .width(88.dp)
                                .aspectRatio(2f / 3f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color.White.copy(alpha = 0.06f)),
                        ) {
                            AnimaAsyncImage(
                                url = detail.poster ?: detail.banner,
                                contentDescription = canonicalTitle,
                                alignment = Alignment.TopCenter,
                                enableCrossfade = true,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (!detail.logoUrl.isNullOrBlank()) {
                                AnimaTitleLogo(
                                    logoUrl = detail.logoUrl,
                                    fallbackTitle = canonicalTitle,
                                    maxHeight = 40.dp,
                                    maxWidthFraction = 0.92f,
                                    alignment = Alignment.CenterStart,
                                    textStyle = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                    maxLines = 2,
                                )
                            } else {
                                Text(
                                    text = canonicalTitle,
                                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                    color = AnimaColors.TextPrimary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }

                            if (detail.displayTitle != canonicalTitle) {
                                Text(
                                    text = detail.displayTitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = AnimaColors.TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }

                            if (quickSpecLine.isNotBlank()) {
                                Text(
                                    text = quickSpecLine,
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                                    color = AnimaColors.TextMuted,
                                )
                            }
                        }
                    }

                    // Metrics Card (Purposeful grouped stats container)
                    if (scoreText != null || popularityText != null || durationText != null) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color.White.copy(alpha = 0.06f))
                                .border(0.5.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(14.dp))
                                .padding(vertical = 14.dp, horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (scoreText != null) {
                                MetricStatColumn(
                                    value = "★ $scoreText",
                                    label = "Score",
                                    valueColor = InfoStarGold,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            if (popularityText != null) {
                                MetricStatColumn(
                                    value = popularityText,
                                    label = "Members",
                                    valueColor = AnimaColors.TextPrimary,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            if (durationText != null) {
                                MetricStatColumn(
                                    value = durationText,
                                    label = "Runtime",
                                    valueColor = AnimaColors.TextPrimary,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }

                    // Airing Schedule Banner Card
                    detail.nextAiring?.takeIf { it.timeUntilAiringSeconds > 0L }?.let { next ->
                        val days = next.timeUntilAiringSeconds / 86_400L
                        val hours = (next.timeUntilAiringSeconds % 86_400L) / 3_600L
                        val eta = if (days > 0) "${days}d ${hours}h" else "${hours.coerceAtLeast(1)}h"
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(AnimaColors.SemanticAiring.copy(alpha = 0.11f))
                                .border(0.5.dp, AnimaColors.SemanticAiring.copy(alpha = 0.30f), RoundedCornerShape(12.dp))
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(AnimaColors.SemanticAiring),
                                )
                                Text(
                                    text = "Next episode (${next.episode})",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = AnimaColors.TextPrimary,
                                )
                            }
                            Text(
                                text = "in $eta",
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontFeatureSettings = "tnum",
                                ),
                                color = AnimaColors.SemanticAiring,
                            )
                        }
                    }

                    // Storyline & Genres
                    if (!cleanSynopsis.isNullOrBlank() || detail.genres.isNotEmpty()) {
                        Column(
                            modifier = Modifier.padding(horizontal = 20.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            InfoSectionHeader("Storyline")
                            if (!cleanSynopsis.isNullOrBlank()) {
                                Text(
                                    text = cleanSynopsis,
                                    style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp),
                                    color = AnimaColors.TextPrimary.copy(alpha = 0.88f),
                                )
                            }
                            if (detail.genres.isNotEmpty()) {
                                Text(
                                    text = detail.genres.joinToString("  •  "),
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                    color = AnimaColors.TextSecondary,
                                )
                            }
                        }
                    }

                    // Trailer
                    val trailer = detail.trailer?.takeIf { it.url.isNotBlank() }
                    if (trailer != null && onWatchTrailer != null) {
                        DetailsTrailerCard(
                            title = canonicalTitle,
                            trailer = trailer,
                            fallbackThumbnail = heroArtUrl,
                            onClick = onWatchTrailer,
                        )
                    }

                    // Production & Release Ledger
                    if (specRows.isNotEmpty()) {
                        Column(
                            modifier = Modifier.padding(horizontal = 20.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            InfoSectionHeader("Information")
                            InfoLedgerList(rows = specRows)
                        }
                    }

                    // Alternative Titles Ledger
                    if (titleRows.isNotEmpty()) {
                        Column(
                            modifier = Modifier.padding(horizontal = 20.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            InfoSectionHeader("Titles")
                            InfoLedgerList(rows = titleRows)
                        }
                    }

                    // Themes & Keywords
                    if (safeTags.isNotEmpty()) {
                        Column(
                            modifier = Modifier.padding(horizontal = 20.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            InfoSectionHeader("Themes & Keywords")
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                safeTags.forEach { tag ->
                                    val label = if (tag.rank != null && tag.rank > 0) {
                                        "${tag.name} · ${tag.rank}%"
                                    } else {
                                        tag.name
                                    }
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

                    // Characters & Voice Cast
                    if (detail.characters.isNotEmpty()) {
                        DetailsCastRail(characters = detail.characters)
                    }

                    // Franchise Entries
                    val relatedEntries = remember(seasonChips, detail.id) {
                        seasonChips.filter { it.animeId != detail.id && !it.poster.isNullOrBlank() }.take(12)
                    }
                    if (relatedEntries.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Box(modifier = Modifier.padding(horizontal = 20.dp)) {
                                InfoSectionHeader("Related in Franchise")
                            }
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 20.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                items(relatedEntries, key = { "info_rel_${it.animeId}" }) { rel ->
                                    Column(
                                        modifier = Modifier
                                            .width(106.dp)
                                            .animaPressScale(pressedScale = 0.96f, onClick = { onSelectRelatedAnime(rel.animeId) }),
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

                    // Similar Titles
                    if (detail.recommendations.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Box(modifier = Modifier.padding(horizontal = 20.dp)) {
                                InfoSectionHeader("Similar Titles")
                            }
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 20.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                items(detail.recommendations.take(12), key = { "info_rec_${it.id}" }) { rec ->
                                    PosterCard(
                                        anime = rec,
                                        width = 108.dp,
                                        onClick = { onSelectRelatedAnime(rec.id) },
                                    )
                                }
                            }
                        }
                    }

                    // External Databases Ledger
                    if (externalLinks.isNotEmpty()) {
                        Column(
                            modifier = Modifier.padding(horizontal = 20.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            InfoSectionHeader("External Links")
                            externalLinks.forEachIndexed { idx, (name, url) ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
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
                                        painter = painterResource(R.drawable.ic_chevron_right),
                                        contentDescription = "Open $name",
                                        tint = AnimaColors.TextSecondary,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                                if (idx < externalLinks.lastIndex) {
                                    HorizontalDivider(thickness = 0.5.dp, color = Color.White.copy(alpha = 0.08f))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InfoSectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
        color = AnimaColors.TextPrimary,
    )
}

@Composable
private fun MetricStatColumn(
    value: String,
    label: String,
    valueColor: Color,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium.copy(
                fontWeight = FontWeight.Bold,
                fontFeatureSettings = "tnum",
            ),
            color = valueColor,
            maxLines = 1,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = AnimaColors.TextMuted,
            maxLines = 1,
        )
    }
}

@Composable
private fun InfoLedgerList(rows: List<Pair<String, String>>) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White.copy(alpha = 0.06f))
            .border(0.5.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(14.dp))
            .padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        rows.forEachIndexed { idx, (label, value) ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 11.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                    color = AnimaColors.TextMuted,
                    modifier = Modifier.padding(end = 16.dp),
                )
                Text(
                    text = value,
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                    color = AnimaColors.TextPrimary,
                    textAlign = TextAlign.End,
                    modifier = Modifier.weight(1f),
                )
            }
            if (idx < rows.lastIndex) {
                HorizontalDivider(thickness = 0.5.dp, color = Color.White.copy(alpha = 0.08f))
            }
        }
    }
}

private fun buildBroadcastRows(detail: AnimeMeta): List<Pair<String, String>> = buildList {
    detail.format.takeIf { it != AnimeFormat.UNKNOWN }?.let { add("Format" to it.name.replace('_', ' ')) }
    detail.status.takeIf { it != AnimeStatus.UNKNOWN }?.let { st ->
        add("Status" to st.name.lowercase().replace('_', ' ').replaceFirstChar { it.uppercase() })
    }
    detail.episodeCount?.takeIf { it > 0 }?.let { eps ->
        val dur = detail.durationMinutes?.takeIf { it > 0 }?.let { " · ${it}m/ep" }.orEmpty()
        add("Episodes" to "$eps$dur")
    }
    val seasonStr = detail.season?.name?.lowercase()?.replaceFirstChar { it.uppercase() }
    if (seasonStr != null && detail.year != null) add("Premiered" to "$seasonStr ${detail.year}")
    val aired = listOfNotNull(
        detail.startDate?.takeIf { it.isNotBlank() },
        detail.endDate?.takeIf { it.isNotBlank() },
    ).joinToString(" → ")
    if (aired.isNotBlank()) add("Broadcast" to aired)
    detail.sourceMaterial?.takeIf { it.isNotBlank() }?.let { raw ->
        add("Source" to raw.lowercase().replace('_', ' ').replaceFirstChar { it.uppercase() })
    }
    detail.countryOfOrigin?.takeIf { it.isNotBlank() }?.let { add("Origin" to it.uppercase()) }
}

private fun formatCompactCount(count: Int): String = when {
    count >= 1_000_000 -> String.format(Locale.US, "%.1fM", count / 1_000_000.0)
    count >= 1_000 -> String.format(Locale.US, "%.1fK", count / 1_000.0)
    else -> count.toString()
}
