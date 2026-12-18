package com.anima.app.feature.home.hero

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import com.anima.app.core.data.ContinueWatchingItem
import com.anima.app.core.designsystem.theme.AnimaColors
import com.anima.app.core.model.AnimeCard
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs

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

    val scrollOffsetState = remember(listState, heroHeightPx) {
        derivedStateOf {
            when {
                listState.firstVisibleItemIndex > 0 -> heroHeightPx
                else -> listState.firstVisibleItemScrollOffset.toFloat()
            }
        }
    }

    LaunchedEffect(pagerState, spotlight) {
        snapshotFlow { pagerState.settledPage % itemCount }
            .distinctUntilChanged()
            .collect { settledIndex ->
                spotlight.getOrNull(settledIndex)?.let(onPageSettled)
            }
    }

    LaunchedEffect(lifecycleOwner, pagerState, itemCount) {
        if (itemCount <= 1) return@LaunchedEffect
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            snapshotFlow { pagerState.isScrollInProgress }
                .distinctUntilChanged()
                .collectLatest { isDragging ->
                    if (!isDragging) {
                        while (isActive) {
                            delay(HERO_AUTO_SCROLL_MS)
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
            HeroPagerDots(
                pagerState = pagerState,
                itemCount = itemCount,
                onSelectPage = { targetPage ->
                    coroutineScope.launch { pagerState.animateScrollToPage(targetPage) }
                },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 4.dp),
            )
        }
    }
}

@Composable
private fun HeroPagerDots(
    pagerState: PagerState,
    itemCount: Int,
    onSelectPage: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val activeIndex = pagerState.currentPage % itemCount
        val pageOffsetFraction = pagerState.currentPageOffsetFraction
        repeat(itemCount) { index ->
            val rawDelta = when {
                index == activeIndex -> pageOffsetFraction
                (activeIndex + 1) % itemCount == index -> pageOffsetFraction - 1f
                (activeIndex - 1 + itemCount) % itemCount == index -> pageOffsetFraction + 1f
                else -> 1f
            }.coerceIn(-1f, 1f)
            val activeFraction = (1f - abs(rawDelta)).coerceIn(0f, 1f)
            Box(
                modifier = Modifier
                    .defaultMinSize(minWidth = 24.dp, minHeight = 40.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) {
                        onSelectPage(
                            nearestVirtualPage(
                                currentPage = pagerState.currentPage,
                                targetIndex = index,
                                itemCount = itemCount,
                            ),
                        )
                    }
                    .padding(horizontal = 3.dp),
                contentAlignment = Alignment.Center,
            ) {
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

private fun nearestVirtualPage(currentPage: Int, targetIndex: Int, itemCount: Int): Int {
    val currentMod = currentPage % itemCount
    var diff = targetIndex - currentMod
    if (diff > itemCount / 2) diff -= itemCount
    if (diff < -itemCount / 2) diff += itemCount
    return (currentPage + diff).coerceAtLeast(0)
}

internal fun selectHeroImageUrl(anime: AnimeCard, isLandscape: Boolean): Pair<String?, Boolean> {
    val banner = anime.banner?.takeIf { it.isNotBlank() }
    val poster = anime.poster?.takeIf { it.isNotBlank() }
    if (isLandscape) {
        return (banner ?: poster) to (banner != null)
    }
    // AniList bannerImage URLs are ultra-wide (~4.75:1) strips; prefer HD 16:9 backdrops or vertical poster art.
    val isHighResBackdrop = banner != null && !banner.contains("/anime/banner/", ignoreCase = true)
    return if (isHighResBackdrop) {
        banner to true
    } else {
        (poster ?: banner) to false
    }
}
