package com.anima.app.feature.home.hero

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anima.app.core.data.ContinueWatchingItem
import com.anima.app.core.designsystem.components.AnimaAsyncImage
import com.anima.app.core.designsystem.components.AnimaTitleLogo
import com.anima.app.core.designsystem.components.rememberBackdropFocusState
import com.anima.app.core.designsystem.theme.AnimaColors
import com.anima.app.core.model.AnimeCard
import com.anima.app.core.model.AnimeFormat
import com.anima.app.core.model.AnimeStatus
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import java.util.Locale
import kotlin.math.abs

private const val HERO_BG_PARALLAX = 0.055f
private const val HERO_CONTENT_PARALLAX = 0.16f

@Composable
internal fun HeroSpotlightSlide(
    anime: AnimeCard,
    spotlightIndex: Int,
    isLandscape: Boolean,
    isSaved: Boolean,
    resumeItem: ContinueWatchingItem?,
    pageOffsetProvider: () -> Float,
    heroWidthPx: Float,
    scrollOffsetProvider: () -> Float,
    onDetailsClick: () -> Unit,
    onWatchClick: () -> Unit,
    onToggleLibrary: () -> Unit,
) {
    val (heroImageUrl, isBackdropArtwork) = remember(anime.id, anime.banner, anime.poster, isLandscape) {
        selectHeroImageUrl(anime, isLandscape)
    }
    val backdropFocus = rememberBackdropFocusState(heroImageUrl)
    val heroHazeState = rememberHazeState()

    val scoreText = remember(anime.score) {
        anime.score?.let { score ->
            val normalized = if (score > 10.0) score / 10.0 else score
            if (normalized > 0.0) String.format(Locale.US, "%.1f", normalized) else null
        }
    }
    val eyebrowLabel = remember(anime.status, anime.format, spotlightIndex) {
        when {
            anime.status == AnimeStatus.RELEASING -> "AIRING NOW"
            anime.format == AnimeFormat.MOVIE -> "FEATURED FILM"
            spotlightIndex == 0 -> "SPOTLIGHT PICK"
            else -> "FEATURED SERIES"
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clipToBounds()
            .clickable(onClick = onDetailsClick),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .hazeSource(state = heroHazeState),
        ) {
            AnimaAsyncImage(
                url = heroImageUrl,
                contentDescription = anime.displayTitle,
                alignment = if (isBackdropArtwork) {
                    backdropFocus.focusedAlignment(if (isLandscape) Alignment.Center else Alignment.TopCenter)
                } else {
                    Alignment.TopCenter
                },
                exactSize = false,
                enableCrossfade = true,
                onImageSuccess = { img -> backdropFocus.onImageLoaded(img) },
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val pageOffset = pageOffsetProvider()
                        val scrollOffset = scrollOffsetProvider()
                        val scrollScale = 1.04f + (scrollOffset * 0.00014f).coerceIn(0f, 0.08f)
                        translationX = -pageOffset * heroWidthPx * HERO_BG_PARALLAX
                        translationY = (scrollOffset * 0.22f).coerceAtMost(120f)
                        scaleX = scrollScale
                        scaleY = scrollScale
                    },
            )

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.0f to AnimaColors.Background.copy(alpha = 0.42f),
                            0.18f to Color.Transparent,
                            0.48f to Color.Transparent,
                            0.70f to AnimaColors.Background.copy(alpha = 0.46f),
                            0.88f to AnimaColors.Background.copy(alpha = 0.78f),
                            1.0f to AnimaColors.Background,
                        ),
                    ),
            )
        }

        val contentHorizontalAlignment = if (isLandscape) Alignment.Start else Alignment.CenterHorizontally
        Column(
            modifier = Modifier
                .align(if (isLandscape) Alignment.BottomStart else Alignment.BottomCenter)
                .fillMaxWidth()
                .widthIn(max = if (isLandscape) 600.dp else 520.dp)
                .padding(
                    start = if (isLandscape) 32.dp else 20.dp,
                    end = 20.dp,
                    bottom = 36.dp,
                )
                .graphicsLayer {
                    val pageOffset = pageOffsetProvider()
                    alpha = (1f - abs(pageOffset)).coerceIn(0f, 1f)
                    translationX = -pageOffset * heroWidthPx * HERO_CONTENT_PARALLAX
                },
            horizontalAlignment = contentHorizontalAlignment,
            verticalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            HeroEyebrowPill(
                label = eyebrowLabel,
                isAiring = anime.status == AnimeStatus.RELEASING,
                hazeState = heroHazeState,
            )

            AnimaTitleLogo(
                logoUrl = anime.logoUrl,
                fallbackTitle = anime.displayTitle,
                alignment = if (isLandscape) Alignment.BottomStart else Alignment.BottomCenter,
                maxHeight = 72.dp,
                maxWidthFraction = if (isLandscape) 0.72f else 0.78f,
                textStyle = MaterialTheme.typography.displaySmall.copy(
                    fontWeight = FontWeight.Black,
                    letterSpacing = (-0.6).sp,
                    textAlign = if (isLandscape) TextAlign.Start else TextAlign.Center,
                ),
                maxLines = 2,
            )

            HeroMetaLine(
                format = anime.format,
                genre = anime.genres.firstOrNull(),
                year = anime.year,
                episodeCount = anime.episodeCount,
                scoreText = scoreText,
                hasDub = anime.hasDub,
                centered = !isLandscape,
                hazeState = heroHazeState,
            )

            val synopsis = anime.synopsis?.trim()?.takeIf { it.isNotBlank() }
            if (synopsis != null) {
                Text(
                    text = synopsis,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 12.5.sp,
                        lineHeight = 17.sp,
                    ),
                    color = AnimaColors.TextSecondary.copy(alpha = 0.90f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = if (isLandscape) TextAlign.Start else TextAlign.Center,
                    modifier = Modifier.padding(horizontal = if (isLandscape) 0.dp else 8.dp),
                )
            }

            Spacer(modifier = Modifier.height(2.dp))

            HeroActionBar(
                isSaved = isSaved,
                resumeItem = resumeItem,
                hazeState = heroHazeState,
                onWatchClick = onWatchClick,
                onToggleLibrary = onToggleLibrary,
                onDetailsClick = onDetailsClick,
            )
        }
    }
}
