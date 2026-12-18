package com.anima.app.feature.details.sheets

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.anima.app.core.common.Formatters
import com.anima.app.core.common.cleanSynopsisCopy
import com.anima.app.core.datastore.DetailsBackgroundMode
import com.anima.app.core.designsystem.components.AnimaGlassIconButton
import com.anima.app.core.designsystem.components.AnimaIcons
import com.anima.app.core.designsystem.theme.AnimaColors
import com.anima.app.core.model.AnimeFormat
import com.anima.app.core.model.AnimeMeta
import com.anima.app.feature.details.components.DetailsAmbientSurface
import com.anima.app.feature.details.components.DetailsCastRail
import com.anima.app.feature.details.components.DetailsTrailerCard
import com.anima.app.feature.details.components.EpisodeAiringBanner
import com.anima.app.feature.details.components.InfoLedgerList
import com.anima.app.feature.details.state.DetailsSeasonMapper
import com.anima.app.feature.details.state.SeasonRelationChip
import java.util.Locale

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
            .distinctBy { it.lowercase(Locale.US) }
    }
    val producers = remember(detail.studios, animationStudios) {
        val animKeys = animationStudios.map { it.lowercase(Locale.US) }.toSet()
        detail.studios.filter { !it.isAnimationStudio }
            .map { it.name.trim() }
            .filter { it.isNotBlank() && it.lowercase(Locale.US) !in animKeys }
            .distinctBy { it.lowercase(Locale.US) }
    }
    val safeTags = remember(detail.tags) {
        detail.tags.filter { !it.isSpoiler }.distinctBy { it.name.lowercase(Locale.US) }.take(14)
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

    val scoreText = remember(detail.score) {
        detail.score?.let { s ->
            val normalized = if (s > 10.0) s / 10.0 else s
            String.format(Locale.US, "%.1f", normalized)
        }
    }
    val popularityText = remember(detail.popularity) {
        detail.popularity?.takeIf { it > 0 }?.let(Formatters::formatCompactCount)
    }
    val durationText = remember(detail.episodeCount, detail.durationMinutes) {
        buildList {
            detail.episodeCount?.takeIf { it > 0 }?.let { add(if (it == 1) "1 Ep" else "$it Eps") }
            detail.durationMinutes?.takeIf { it > 0 }?.let { add("${it}m") }
        }.joinToString(" · ").takeIf { it.isNotBlank() }
    }
    val quickSpecLine = remember(detail) {
        buildList {
            detail.format.takeIf { it != AnimeFormat.UNKNOWN }?.let { add(it.name.replace('_', ' ')) }
            detail.year?.let { add(it.toString()) }
            add(if (detail.hasDub) "SUB · DUB" else "SUB")
            detail.countryOfOrigin?.takeIf { it.isNotBlank() }?.let { add(it.uppercase(Locale.US)) }
        }.joinToString("  ·  ")
    }
    val relatedEntries = remember(seasonChips, detail.id) {
        seasonChips.filter { it.animeId != detail.id && !it.poster.isNullOrBlank() }.take(12)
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
                    AnimaGlassIconButton(
                        iconRes = AnimaIcons.ChevronLeft,
                        contentDescription = "Back",
                        size = 48.dp,
                        iconSize = 20.dp,
                        onClick = onDismiss,
                    )
                    Text(
                        text = "About",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = AnimaColors.TextPrimary,
                    )
                    Spacer(modifier = Modifier.size(48.dp))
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
                    MoreDetailsIdentityHeader(
                        detail = detail,
                        canonicalTitle = canonicalTitle,
                        quickSpecLine = quickSpecLine,
                    )

                    MoreDetailsMetricsCard(
                        scoreText = scoreText,
                        popularityText = popularityText,
                        durationText = durationText,
                    )

                    detail.nextAiring?.takeIf { it.timeUntilAiringSeconds > 0L }?.let { next ->
                        EpisodeAiringBanner(
                            titleText = "Next episode (${next.episode})",
                            etaText = DetailsSeasonMapper.formatAiringEta(next.timeUntilAiringSeconds),
                            modifier = Modifier.padding(horizontal = 20.dp),
                        )
                    }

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

                    val trailer = detail.trailer?.takeIf { it.url.isNotBlank() }
                    if (trailer != null && onWatchTrailer != null) {
                        DetailsTrailerCard(canonicalTitle, trailer, heroArtUrl, onClick = onWatchTrailer)
                    }
                    if (specRows.isNotEmpty()) {
                        Column(modifier = Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            InfoSectionHeader("Information")
                            InfoLedgerList(rows = specRows)
                        }
                    }
                    if (titleRows.isNotEmpty()) {
                        Column(modifier = Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            InfoSectionHeader("Titles")
                            InfoLedgerList(rows = titleRows)
                        }
                    }
                    if (safeTags.isNotEmpty()) InfoTagsFlowSection(tags = safeTags)
                    if (detail.characters.isNotEmpty()) DetailsCastRail(characters = detail.characters)
                    if (relatedEntries.isNotEmpty()) InfoFranchiseSection(relatedEntries, onSelectRelatedAnime)
                    if (detail.recommendations.isNotEmpty()) {
                        InfoSimilarTitlesSection(detail.recommendations.take(12), onSelectRelatedAnime)
                    }
                    if (externalLinks.isNotEmpty()) InfoExternalLinksSection(externalLinks, onOpenExternalLink)
                }
            }
        }
    }
}
