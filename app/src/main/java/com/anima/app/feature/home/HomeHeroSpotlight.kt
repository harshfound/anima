package com.anima.app.feature.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import com.anima.app.R
import com.anima.app.core.data.ContinueWatchingItem
import com.anima.app.core.designsystem.components.AnimaAsyncImage
import com.anima.app.core.designsystem.components.AnimaTitleLogo
import com.anima.app.core.designsystem.components.ChipGlassHazeFactory
import com.anima.app.core.designsystem.components.HeroGlassHazeFactory
import com.anima.app.core.designsystem.components.animaGlassSurface
import com.anima.app.core.designsystem.components.rememberBackdropFocusState
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import com.anima.app.core.designsystem.theme.AnimaColors
import com.anima.app.core.model.AnimeCard
import com.anima.app.core.model.AnimeFormat
import com.anima.app.core.model.AnimeStatus
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs

private val StarGold = Color(0xFFF5C518)
private val DubIce = Color(0xFF93C5FD)
private val AiringEmerald = Color(0xFF4ADE80)
private const val HERO_BG_PARALLAX = 0.055f
private const val HERO_CONTENT_PARALLAX = 0.16f
private const val HERO_AUTO_SCROLL_MS = 8_000L

@Composable
internal fun HeroSpotlightPager(
    spotlight: List<AnimeCard>,
    savedAnimeIds: Set<String>,
    historyByAnimeId: Map<String, ContinueWatchingItem>,
    listState: LazyListState,
    onPageSettled: (AnimeCard) -> Unit,
    onWatchClick: (AnimeCard, ContinueWatchingItem?) -> Unit,
    onDetailsClick: (AnimeCard) -> Unit,
    onToggleLibrary: (AnimeCard) -> Unit,
) {
    if (spotlight.isEmpty()) return

    val itemCount = spotlight.size
    val virtualPageCount = if (itemCount > 1) Int.MAX_VALUE else 1
    val initialVirtualPage = remember(itemCount) {
        if (itemCount > 1) {
            val mid = Int.MAX_VALUE / 2
            mid - (mid % itemCount)
        } else {
            0
        }
    }
    val pagerState = key(itemCount) {
        rememberPagerState(
            initialPage = initialVirtualPage,
            pageCount = { virtualPageCount },
        )
    }

    val coroutineScope = rememberCoroutineScope()
    val containerSize = LocalWindowInfo.current.containerSize
    val density = LocalDensity.current
    val isLandscape = containerSize.width > containerSize.height
    val screenWidthPx = containerSize.width.toFloat().coerceAtLeast(1f)
    val screenHeightDp = with(density) { containerSize.height.toDp().value }
    val heroHeight = if (isLandscape) {
        (screenHeightDp * 0.76f).dp.coerceIn(380.dp, 540.dp)
    } else {
        (screenHeightDp * 0.70f).dp.coerceIn(470.dp, 600.dp)
    }
    val heroHeightPx = with(density) { heroHeight.toPx() }
    val haptics = LocalHapticFeedback.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val context = LocalContext.current

    // Warm Coil memory & disk cache for every spotlight slide backdrop and ClearLogo immediately
    LaunchedEffect(spotlight, isLandscape) {
        val imageLoader = SingletonImageLoader.get(context)
        spotlight.forEach { card ->
            val (bgUrl, _) = selectHeroImageUrl(card, isLandscape)
            bgUrl?.takeIf { it.isNotBlank() }?.let { url ->
                imageLoader.enqueue(
                    ImageRequest.Builder(context)
                        .data(url)
                        .allowHardware(true)
                        .build(),
                )
            }
            card.logoUrl?.takeIf { it.isNotBlank() }?.let { logo ->
                imageLoader.enqueue(
                    ImageRequest.Builder(context)
                        .data(logo)
                        .allowHardware(true)
                        .build(),
                )
            }
        }
    }

    // Read inside graphicsLayer only so vertical scrolling never recomposes Hero slides.
    val scrollOffsetState = remember(listState, heroHeightPx) {
        derivedStateOf {
            when {
                listState.firstVisibleItemIndex > 0 -> heroHeightPx
                else -> listState.firstVisibleItemScrollOffset.toFloat()
            }
        }
    }

    val settledIndex = pagerState.settledPage % itemCount
    LaunchedEffect(settledIndex, spotlight) {
        spotlight.getOrNull(settledIndex)?.let(onPageSettled)
    }

    LaunchedEffect(lifecycleOwner, itemCount, pagerState.isScrollInProgress) {
        if (itemCount > 1 && !pagerState.isScrollInProgress) {
            lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                while (true) {
                    delay(HERO_AUTO_SCROLL_MS)
                    if (!pagerState.isScrollInProgress) {
                        pagerState.animateScrollToPage(pagerState.currentPage + 1)
                    }
                }
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(heroHeight)
            .clipToBounds(),
    ) {
        HorizontalPager(
            state = pagerState,
            beyondViewportPageCount = 1,
            modifier = Modifier.fillMaxSize(),
            key = { page -> "${page % itemCount}_${spotlight[page % itemCount].id}" },
        ) { page ->
            val index = page % itemCount
            val anime = spotlight[index]
            val resumeItem = historyByAnimeId[anime.id]
            HeroSpotlightSlide(
                anime = anime,
                spotlightIndex = index,
                isLandscape = isLandscape,
                isSaved = anime.id in savedAnimeIds,
                resumeItem = resumeItem,
                pageOffsetProvider = {
                    ((pagerState.currentPage - page) + pagerState.currentPageOffsetFraction)
                        .coerceIn(-1f, 1f)
                },
                heroWidthPx = screenWidthPx,
                scrollOffsetProvider = { scrollOffsetState.value },
                onDetailsClick = { onDetailsClick(anime) },
                onWatchClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onWatchClick(anime, resumeItem)
                },
                onToggleLibrary = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onToggleLibrary(anime)
                },
            )
        }

        if (itemCount > 1) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val activeIndex = pagerState.currentPage % itemCount
                repeat(itemCount) { index ->
                    val rawDelta = when {
                        index == activeIndex -> pagerState.currentPageOffsetFraction
                        (activeIndex + 1) % itemCount == index -> pagerState.currentPageOffsetFraction - 1f
                        (activeIndex - 1 + itemCount) % itemCount == index -> pagerState.currentPageOffsetFraction + 1f
                        else -> 1f
                    }.coerceIn(-1f, 1f)
                    val activeFraction = (1f - abs(rawDelta)).coerceIn(0f, 1f)
                    Box(
                        modifier = Modifier
                            .clickable {
                                val targetPage = nearestVirtualPage(
                                    currentPage = pagerState.currentPage,
                                    targetIndex = index,
                                    itemCount = itemCount,
                                )
                                coroutineScope.launch { pagerState.animateScrollToPage(targetPage) }
                            }
                            .clip(CircleShape)
                            .background(AnimaColors.PrimaryAccent)
                            .graphicsLayer { alpha = 0.28f + (0.68f * activeFraction) }
                            .width(6.dp + (18.dp * activeFraction))
                            .height(6.dp),
                    )
                }
            }
        }
    }
}

private fun nearestVirtualPage(currentPage: Int, targetIndex: Int, itemCount: Int): Int {
    val currentMod = currentPage % itemCount
    var diff = targetIndex - currentMod
    if (diff > itemCount / 2) diff -= itemCount
    if (diff < -itemCount / 2) diff += itemCount
    return (currentPage + diff).coerceAtLeast(0)
}

private fun selectHeroImageUrl(anime: AnimeCard, isLandscape: Boolean): Pair<String?, Boolean> {
    val banner = anime.banner?.takeIf { it.isNotBlank() }
    val poster = anime.poster?.takeIf { it.isNotBlank() }
    if (isLandscape) {
        return (banner ?: poster) to (banner != null)
    }
    // AniList bannerImage URLs are ultra-wide (~4.75:1, 400px tall) strips; prefer HD 16:9
    // backdrops (TMDB/Metahub) with saliency focus, or crisp vertical poster art over thin strips.
    val isHighResBackdrop = banner != null && !banner.contains("/anime/banner/", ignoreCase = true)
    return if (isHighResBackdrop) {
        banner to true
    } else {
        (poster ?: banner) to false
    }
}

@Composable
private fun HeroSpotlightSlide(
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

            // Multi-stop cinema scrim blending seamlessly into OLED background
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

            // Refined Pill + Translucent Frosted Glass Action Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 420.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Button(
                    onClick = onWatchClick,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AnimaColors.PrimaryAccent,
                        contentColor = AnimaColors.OnPrimary,
                    ),
                    contentPadding = PaddingValues(horizontal = 18.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_play),
                        contentDescription = null,
                        tint = AnimaColors.OnPrimary,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = when {
                            resumeItem?.isUpNext == true -> "Next · Ep ${resumeItem.targetEpisodeNumber}"
                            resumeItem != null -> "Resume Ep ${resumeItem.targetEpisodeNumber}"
                            else -> "Watch Now"
                        },
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                // Unified split smoked-frosted glass pill (+ | i)
                Row(
                    modifier = Modifier
                        .height(48.dp)
                        .animaGlassSurface(
                            shape = CircleShape,
                            hazeState = heroHazeState,
                            hazeFactory = HeroGlassHazeFactory,
                            borderWidth = 0.8.dp,
                            borderColor = if (isSaved) {
                                AnimaColors.PrimaryAccent.copy(alpha = 0.45f)
                            } else {
                                Color.White.copy(alpha = 0.22f)
                            },
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .width(52.dp)
                            .fillMaxHeight()
                            .clickable(onClick = onToggleLibrary),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(if (isSaved) R.drawable.ic_check else R.drawable.ic_plus),
                            contentDescription = if (isSaved) "Remove from My List" else "Add to My List",
                            tint = if (isSaved) AnimaColors.PrimaryAccent else AnimaColors.TextPrimary,
                            modifier = Modifier.size(18.dp),
                        )
                    }

                    Box(
                        modifier = Modifier
                            .width(0.75.dp)
                            .height(18.dp)
                            .background(Color.White.copy(alpha = 0.20f)),
                    )

                    Box(
                        modifier = Modifier
                            .width(52.dp)
                            .fillMaxHeight()
                            .clickable(onClick = onDetailsClick),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_info),
                            contentDescription = "Details",
                            tint = AnimaColors.TextPrimary,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroEyebrowPill(
    label: String,
    isAiring: Boolean,
    hazeState: HazeState?,
) {
    if (isAiring) {
        Row(
            modifier = Modifier
                .animaGlassSurface(
                    shape = CircleShape,
                    hazeState = hazeState,
                    hazeFactory = ChipGlassHazeFactory,
                    borderWidth = 0.75.dp,
                    borderColor = AiringEmerald.copy(alpha = 0.38f),
                )
                .padding(horizontal = 11.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(AiringEmerald),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.0.sp,
                ),
                color = AiringEmerald,
                maxLines = 1,
            )
        }
    } else {
        Row(
            modifier = Modifier
                .animaGlassSurface(
                    shape = CircleShape,
                    hazeState = hazeState,
                    hazeFactory = ChipGlassHazeFactory,
                    borderWidth = 0.75.dp,
                )
                .padding(horizontal = 11.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(4.5.dp)
                    .clip(CircleShape)
                    .background(AnimaColors.PrimaryAccent.copy(alpha = 0.85f)),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.1.sp,
                ),
                color = AnimaColors.TextPrimary.copy(alpha = 0.92f),
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun HeroMetaLine(
    format: AnimeFormat,
    genre: String?,
    year: Int?,
    episodeCount: Int?,
    scoreText: String?,
    hasDub: Boolean,
    centered: Boolean,
    hazeState: HazeState?,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(7.dp, if (centered) Alignment.CenterHorizontally else Alignment.Start),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (scoreText != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_star),
                    contentDescription = null,
                    tint = StarGold,
                    modifier = Modifier.size(12.dp),
                )
                Text(
                    text = scoreText,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    color = AnimaColors.TextPrimary,
                )
            }
            HeroMetaDot()
        }

        if (format != AnimeFormat.UNKNOWN) {
            HeroMetaText(
                when (format) {
                    AnimeFormat.MOVIE -> "Movie"
                    AnimeFormat.TV_SHORT -> "Short"
                    else -> format.name
                },
            )
        }

        if (year != null) {
            if (format != AnimeFormat.UNKNOWN) HeroMetaDot()
            HeroMetaText(year.toString())
        }

        if (episodeCount != null && episodeCount > 1 && format != AnimeFormat.MOVIE) {
            HeroMetaDot()
            HeroMetaText("$episodeCount Eps")
        }

        if (genre != null) {
            HeroMetaDot()
            HeroMetaText(genre, modifier = Modifier.weight(1f, fill = false))
        }

        HeroMetaDot()
        Box(
            modifier = Modifier
                .animaGlassSurface(
                    shape = CircleShape,
                    hazeState = hazeState,
                    hazeFactory = ChipGlassHazeFactory,
                    borderWidth = 0.7.dp,
                )
                .padding(horizontal = 7.dp, vertical = 2.dp),
        ) {
            Text(
                text = if (hasDub) "SUB · DUB" else "SUB",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.4.sp,
                ),
                color = if (hasDub) DubIce else AnimaColors.TextSecondary,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun HeroMetaText(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        modifier = modifier,
        style = MaterialTheme.typography.bodySmall.copy(
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Medium,
        ),
        color = AnimaColors.TextSecondary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun HeroMetaDot() {
    Box(
        modifier = Modifier
            .size(3.dp)
            .clip(CircleShape)
            .background(AnimaColors.TextMuted.copy(alpha = 0.75f)),
    )
}
