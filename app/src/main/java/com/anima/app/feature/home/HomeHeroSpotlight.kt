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
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.size.Size
import com.anima.app.R
import com.anima.app.core.data.ContinueWatchingItem
import com.anima.app.core.designsystem.components.AnimaAsyncImage
import com.anima.app.core.designsystem.components.AnimaTitleLogo
import com.anima.app.core.designsystem.components.ChipGlassHazeFactory
import com.anima.app.core.designsystem.components.HeroGlassHazeFactory
import com.anima.app.core.designsystem.components.animaGlassSurface
import com.anima.app.core.designsystem.components.rememberBackdropFocusState
import dev.chrisbanes.haze.HazeState
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import com.anima.app.core.designsystem.theme.AnimaColors
import com.anima.app.core.model.AnimeCard
import com.anima.app.core.model.AnimeFormat
import com.anima.app.core.model.AnimeStatus
import java.util.Locale
import kotlin.math.abs

private val StarGold = Color(0xFFF5C518)
private val DubIce = Color(0xFF93C5FD)
private val AiringEmerald = Color(0xFF4ADE80)
private const val HERO_BG_PARALLAX = 0.055f
private const val HERO_CONTENT_PARALLAX = 0.16f
private const val HERO_MAX_SLIDES = 3

@Composable
internal fun HeroSpotlightPager(
    spotlight: List<AnimeCard>,
    savedAnimeIds: Set<String>,
    historyByAnimeId: Map<String, ContinueWatchingItem>,
    listState: LazyListState,
    compact: Boolean = false,
    onPageSettled: (AnimeCard) -> Unit,
    onWatchClick: (AnimeCard, ContinueWatchingItem?) -> Unit,
    onDetailsClick: (AnimeCard) -> Unit,
    onToggleLibrary: (AnimeCard) -> Unit,
) {
    if (spotlight.isEmpty()) return

    // Manual pager, max 3 slides. Auto-rotation stole reading time,
    // failed reduced-motion, and billboard slides past the first are
    // barely clicked; the user swipes if they care.
    val slides = remember(spotlight) { spotlight.take(HERO_MAX_SLIDES) }
    val itemCount = slides.size
    val pagerState = key(itemCount) {
        rememberPagerState(initialPage = 0, pageCount = { itemCount })
    }

    val containerSize = LocalWindowInfo.current.containerSize
    val density = LocalDensity.current
    val isLandscape = containerSize.width > containerSize.height
    val screenWidthPx = containerSize.width.toFloat().coerceAtLeast(1f)
    val screenHeightDp = with(density) { containerSize.height.toDp().value }
    val heroHeight = when {
        isLandscape -> (screenHeightDp * 0.76f).dp.coerceIn(380.dp, 540.dp)
        // Returning users: shrink the billboard so Continue Watching
        // lands inside the first screenful.
        compact -> (screenHeightDp * 0.50f).dp.coerceIn(380.dp, 420.dp)
        else -> (screenHeightDp * 0.65f).dp.coerceIn(460.dp, 540.dp)
    }
    val heroHeightPx = with(density) { heroHeight.toPx() }
    val haptics = LocalHapticFeedback.current
    val context = LocalContext.current

    // Preload only the settled slide and the next one, size-capped to
    // the hero box, and never on metered connections. Preloading every
    // slide at original size burned data/decode for unseen billboards.
    val settledIndex = pagerState.settledPage.coerceIn(0, itemCount - 1)
    LaunchedEffect(settledIndex, slides, isLandscape) {
        if (isMeteredConnection(context)) return@LaunchedEffect
        val imageLoader = SingletonImageLoader.get(context)
        val heroWidthPxInt = containerSize.width.coerceAtLeast(1)
        val heroHeightPxInt = with(density) { heroHeight.roundToPx() }.coerceAtLeast(1)
        listOf(settledIndex, settledIndex + 1)
            .filter { it in slides.indices }
            .forEach { index ->
                val card = slides[index]
                val (bgUrl, _) = selectHeroImageUrl(card, isLandscape)
                bgUrl?.takeIf { it.isNotBlank() }?.let { url ->
                    imageLoader.enqueue(
                        ImageRequest.Builder(context)
                            .data(url)
                            .size(Size(heroWidthPxInt, heroHeightPxInt))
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

    LaunchedEffect(settledIndex, slides) {
        slides.getOrNull(settledIndex)?.let(onPageSettled)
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
            key = { page -> "${page}_${slides[page].id}" },
        ) { page ->
            val index = page
            val anime = slides[index]
            val resumeItem = historyByAnimeId[anime.id]
            HeroSpotlightSlide(
                anime = anime,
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
                val activeIndex = pagerState.currentPage
                repeat(itemCount) { index ->
                    val rawDelta = when {
                        index == activeIndex -> pagerState.currentPageOffsetFraction
                        index == activeIndex + 1 -> pagerState.currentPageOffsetFraction - 1f
                        index == activeIndex - 1 -> pagerState.currentPageOffsetFraction + 1f
                        else -> 1f
                    }.coerceIn(-1f, 1f)
                    val activeFraction = (1f - abs(rawDelta)).coerceIn(0f, 1f)
                    // Indicator only: 6dp dots were unusable touch
                    // targets; swiping is the interaction.
                    Box(
                        modifier = Modifier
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
                isAiring = anime.status == AnimeStatus.RELEASING,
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
                val isUnreleased = anime.status == AnimeStatus.NOT_YET_RELEASED && resumeItem == null
                Button(
                    onClick = if (isUnreleased) onDetailsClick else onWatchClick,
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
                        painter = painterResource(
                            if (isUnreleased) R.drawable.ic_info else R.drawable.ic_play,
                        ),
                        contentDescription = null,
                        tint = AnimaColors.OnPrimary,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = when {
                            resumeItem?.isUpNext == true -> "Next · Ep ${resumeItem.targetEpisodeNumber}"
                            resumeItem != null -> "Resume Ep ${resumeItem.targetEpisodeNumber}"
                            isUnreleased -> anime.year?.let { "Coming $it" } ?: "Not Yet Released"
                            anime.format == AnimeFormat.MOVIE -> "Watch Movie"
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
                            contentDescription = if (isSaved) "Remove from Library" else "Add to Library",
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
private fun HeroMetaLine(
    isAiring: Boolean,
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
        if (isAiring) {
            Text(
                text = "Airing",
                style = MaterialTheme.typography.labelMedium.copy(
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                ),
                color = AiringEmerald,
                maxLines = 1,
            )
            HeroMetaDot()
        }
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

private fun isMeteredConnection(context: Context): Boolean {
    val connectivityManager =
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
    val capabilities = connectivityManager.getNetworkCapabilities(
        connectivityManager.activeNetwork,
    ) ?: return false
    return !capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
}
