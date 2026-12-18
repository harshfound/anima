package com.anima.app.feature.details

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import com.anima.app.R
import com.anima.app.core.data.MergedEpisode
import com.anima.app.core.data.WatchlistStatus
import com.anima.app.core.designsystem.components.AnimaTitleLogo
import com.anima.app.core.designsystem.components.EpisodeRowShimmer
import com.anima.app.core.designsystem.components.MonochromePill
import com.anima.app.core.designsystem.components.PillTone
import com.anima.app.core.designsystem.components.SkeletonBlock
import com.anima.app.core.designsystem.components.skeleton
import com.anima.app.core.designsystem.theme.AnimaColors
import com.anima.app.core.designsystem.theme.animaPressScale
import com.anima.app.core.model.AnimeMeta
import com.anima.app.core.model.AudioCategory

@Composable
internal fun DetailsLoadingState() {
    Column(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(380.dp)
                .skeleton(RectangleShape),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.0f to Color.Transparent,
                            0.55f to AnimaColors.Background.copy(alpha = 0.55f),
                            1.0f to AnimaColors.Background,
                        ),
                    ),
            )
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SkeletonBlock(modifier = Modifier.fillMaxWidth(0.56f), height = 38.dp, cornerRadius = 8.dp)
                SkeletonBlock(width = 160.dp, height = 14.dp, cornerRadius = 6.dp)
            }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            SkeletonBlock(modifier = Modifier.fillMaxWidth(), height = 50.dp, cornerRadius = 999.dp)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                repeat(4) {
                    Box(modifier = Modifier.size(44.dp).skeleton(CircleShape))
                }
            }
            SkeletonBlock(modifier = Modifier.fillMaxWidth(), height = 14.dp, cornerRadius = 6.dp)
            SkeletonBlock(modifier = Modifier.fillMaxWidth(0.82f), height = 14.dp, cornerRadius = 6.dp)
        }
        Spacer(modifier = Modifier.height(10.dp))
        repeat(3) {
            EpisodeRowShimmer()
        }
    }
}

@Composable
internal fun DetailsErrorState(
    message: String,
    onRetry: () -> Unit,
) {
    Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(text = message, style = MaterialTheme.typography.bodyLarge, color = AnimaColors.TextSecondary)
            MonochromePill(text = "Retry", tone = PillTone.Selected, onClick = onRetry)
        }
    }
}

@Composable
internal fun BoxScope.DetailsTopToolbar(
    statusBarTop: Dp,
    screenHeight: Dp,
    title: String?,
    logoUrl: String?,
    isHeroCollapsed: Boolean,
    cinematicBackdrop: ImageBitmap?,
    useCinematicHeader: Boolean,
    headerBackgroundColor: Color,
    onBack: () -> Unit,
) {
    val targetProgress = if (isHeroCollapsed) 1f else 0f
    val headerProgress by animateFloatAsState(
        targetValue = targetProgress,
        animationSpec = tween(
            durationMillis = if (targetProgress > 0f) 160 else 110,
            easing = LinearOutSlowInEasing,
        ),
        label = "details_floating_header_progress",
    )

    // Uncollapsed rest state: clean transparent back button only (no circles, no extra actions)
    if (headerProgress <= 0.05f) {
        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = 10.dp, top = statusBarTop + 6.dp)
                .size(48.dp)
                .clip(CircleShape)
                .animaPressScale(pressedScale = 0.92f, onClick = onBack),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_chevron_left),
                contentDescription = "Back",
                tint = Color.White,
                modifier = Modifier.size(22.dp),
            )
        }
    }

    val headerTopPadding = (statusBarTop - 4.dp).coerceAtLeast(statusBarTop * 0.85f)
    Box(
        modifier = Modifier
            .align(Alignment.TopCenter)
            .fillMaxWidth()
            .graphicsLayer {
                alpha = headerProgress
                translationY = lerp((-16).dp, 0.dp, headerProgress).toPx()
                shadowElevation = 4.dp.toPx()
                shape = RectangleShape
            },
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clipToBounds()
                .then(
                    if (!useCinematicHeader) {
                        Modifier.background(headerBackgroundColor)
                    } else {
                        Modifier
                    },
                ),
        ) {
            if (useCinematicHeader) {
                Box(modifier = Modifier.matchParentSize()) {
                    CinematicHeaderBackdrop(
                        image = cinematicBackdrop,
                        screenHeight = screenHeight,
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.22f)),
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = headerTopPadding, start = 12.dp, end = 12.dp)
                    .height(56.dp)
                    .graphicsLayer { alpha = headerProgress },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (headerProgress > 0.05f) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .animaPressScale(pressedScale = 0.92f, onClick = onBack),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_chevron_left),
                            contentDescription = "Back",
                            tint = Color.White,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                } else {
                    Spacer(modifier = Modifier.size(44.dp))
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    if (!logoUrl.isNullOrBlank()) {
                        AnimaTitleLogo(
                            logoUrl = logoUrl,
                            fallbackTitle = title.orEmpty(),
                            maxHeight = 40.dp,
                            maxWidthFraction = 0.60f,
                            alignment = Alignment.Center,
                            textStyle = MaterialTheme.typography.titleLarge.copy(
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center,
                            ),
                            maxLines = 1,
                        )
                    } else if (!title.isNullOrBlank()) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = AnimaColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                        )
                    }
                }

                // Balanced spacer matching left Back slot so the centered ClearLogo is symmetrical
                Spacer(modifier = Modifier.size(44.dp))
            }

            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(0.5.dp)
                    .background(Color.White.copy(alpha = 0.14f)),
            )
        }
    }
}

@Composable
internal fun BoxScope.DetailsStickyCtaBar(
    visible: Boolean,
    ctaLabel: String,
    ctaPlayable: Boolean,
    isSaved: Boolean,
    onPlayClick: () -> Unit,
    onBookmarkClick: () -> Unit,
    onDownloadAllClick: () -> Unit,
) {
    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(initialOffsetY = { it }, animationSpec = tween(220)) + fadeIn(tween(180)),
        exit = slideOutVertically(targetOffsetY = { it }, animationSpec = tween(180)) + fadeOut(tween(140)),
        modifier = Modifier.align(Alignment.BottomCenter),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        0.0f to Color.Transparent,
                        0.40f to Color.Black.copy(alpha = 0.88f),
                        1.0f to Color.Black.copy(alpha = 0.98f),
                    ),
                )
                .navigationBarsPadding()
                .padding(start = 16.dp, end = 16.dp, top = 22.dp, bottom = 12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Button(
                    onClick = onPlayClick,
                    modifier = Modifier.weight(1f).height(48.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AnimaColors.PrimaryAccent,
                        contentColor = AnimaColors.OnPrimary,
                    ),
                    shape = RoundedCornerShape(999.dp),
                ) {
                    Icon(
                        painter = painterResource(
                            if (ctaPlayable) R.drawable.ic_play else R.drawable.ic_calendar,
                        ),
                        contentDescription = null,
                        tint = AnimaColors.OnPrimary,
                        modifier = Modifier.size(15.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = ctaLabel,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = AnimaColors.OnPrimary,
                    )
                }

                StickyActionIconButton(
                    iconRes = if (isSaved) R.drawable.ic_bookmark_filled else R.drawable.ic_bookmark,
                    contentDescription = "Save to Library",
                    tint = if (isSaved) AnimaColors.PrimaryAccent else AnimaColors.TextPrimary,
                    onClick = onBookmarkClick,
                )

                StickyActionIconButton(
                    iconRes = R.drawable.ic_download,
                    contentDescription = "Download all episodes",
                    tint = AnimaColors.TextPrimary,
                    onClick = onDownloadAllClick,
                )
            }
        }
    }
}

@Composable
private fun StickyActionIconButton(
    iconRes: Int,
    contentDescription: String,
    tint: Color,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(AnimaColors.Surface)
            .border(0.75.dp, AnimaColors.HairlineBorderStrong, CircleShape)
            .animaPressScale(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(19.dp),
        )
    }
}

@Composable
internal fun DetailsOverlaysCoordinator(
    state: DetailsUiState,
    cinematicBackdrop: ImageBitmap?,
    dominantTint: Color,
    hasHeroArtwork: Boolean,
    showSeasonsSheet: Boolean,
    showMoreDetailsSheet: Boolean,
    rangeChunks: List<List<MergedEpisode>>,
    selectedRangeIndex: Int,
    onSelectRange: (Int) -> Unit,
    onDismissSeasonsSheet: () -> Unit,
    onDismissMoreDetailsSheet: () -> Unit,
    onSelectSeason: (String) -> Unit,
    onNavigateToDetails: (String) -> Unit,
    onOpenUri: (String) -> Unit,
    onPlayEpisode: (AnimeMeta, MergedEpisode) -> Unit,
    onSelectDownloadPickerCategory: (AudioCategory?) -> Unit,
    onPickDownloadCandidate: (DownloadStreamCandidate) -> Unit,
    onDismissDownloadPicker: () -> Unit,
    onStartBatchDownload: (AudioCategory, String, List<MergedEpisode>) -> Unit,
    onDismissBatchDownload: () -> Unit,
    onSetWatchlistStatus: (WatchlistStatus?) -> Unit,
    onSetWatchlistPickerVisible: (Boolean) -> Unit,
) {
    AnimatedVisibility(
        visible = showSeasonsSheet && state.detail != null,
        enter = slideInVertically(initialOffsetY = { it / 4 }, animationSpec = tween(250)) + fadeIn(tween(190)),
        exit = slideOutVertically(targetOffsetY = { it / 4 }, animationSpec = tween(190)) + fadeOut(tween(160)),
    ) {
        state.detail?.let { currentDet ->
            val playbackDet = state.activePlaybackDetail ?: currentDet
            SeasonsFullPage(
                currentTitle = state.displayTopBarTitle ?: currentDet.displayTitle,
                backgroundMode = state.backgroundMode,
                cinematicBackdrop = cinematicBackdrop,
                dominantTint = dominantTint,
                hasHeroArtwork = hasHeroArtwork,
                seasonChips = state.seasonChips,
                totalEpisodes = state.episodes.size,
                rangeChunks = rangeChunks,
                rangeLabels = state.episodeRanges.map { it.label },
                selectedRangeIndex = selectedRangeIndex.coerceIn(0, (rangeChunks.size - 1).coerceAtLeast(0)),
                onSelectRange = onSelectRange,
                onJumpToEpisode = { epNum ->
                    val target = state.episodes.firstOrNull { it.number == epNum }
                    val idx = rangeChunks.indexOfFirst { chunk -> chunk.any { it.number == epNum } }
                    if (idx >= 0) onSelectRange(idx) else onDismissSeasonsSheet()
                    if (target != null) onPlayEpisode(playbackDet, target)
                },
                onSelectMainSeason = { seasonId ->
                    onDismissSeasonsSheet()
                    onSelectSeason(seasonId)
                },
                onSelectRelatedAnime = { targetId ->
                    onDismissSeasonsSheet()
                    onNavigateToDetails(targetId)
                },
                onDismiss = onDismissSeasonsSheet,
            )
        }
    }

    val animeTitle = state.displayTopBarTitle ?: state.detail?.displayTitle.orEmpty()
    val currentSeasonChip = state.seasonChips.firstOrNull { it.isCurrent }
    val seasonTitle = currentSeasonChip?.shortSeasonLabel ?: currentSeasonChip?.label
    val heroPoster = state.detail?.banner ?: state.detail?.poster

    state.episodeDownloadPicker?.let { picker ->
        EpisodeDownloadPickerSheet(
            picker = picker,
            animeTitle = animeTitle,
            seasonLabel = seasonTitle,
            fallbackThumbnail = heroPoster,
            backgroundMode = state.backgroundMode,
            cinematicBackdrop = cinematicBackdrop,
            dominantTint = dominantTint,
            hasHeroArtwork = hasHeroArtwork,
            onSelectCategory = onSelectDownloadPickerCategory,
            onPickCandidate = onPickDownloadCandidate,
            onDismiss = onDismissDownloadPicker,
        )
    }

    if (state.showBatchDownloadSheet) {
        BatchDownloadSheet(
            animeTitle = animeTitle,
            seasonLabel = seasonTitle,
            posterUrl = state.detail?.poster ?: heroPoster,
            backdropUrl = heroPoster,
            backgroundMode = state.backgroundMode,
            cinematicBackdrop = cinematicBackdrop,
            dominantTint = dominantTint,
            hasHeroArtwork = hasHeroArtwork,
            episodes = state.episodes,
            downloadsByEpisode = state.visibleDownloadsByEpisode,
            defaultCategory = state.preferredCategory,
            defaultQuality = state.preferredQuality,
            onStartBatch = onStartBatchDownload,
            onDismiss = onDismissBatchDownload,
        )
    }

    if (showMoreDetailsSheet) {
        state.detail?.let { det ->
            MoreDetailsSheet(
                detail = det,
                franchiseTitle = state.displayTopBarTitle,
                seasonChips = state.seasonChips,
                backgroundMode = state.backgroundMode,
                cinematicBackdrop = cinematicBackdrop,
                dominantTint = dominantTint,
                hasHeroArtwork = hasHeroArtwork,
                onWatchTrailer = det.trailer?.url?.let { url -> { onOpenUri(url) } },
                onOpenExternalLink = { url -> onOpenUri(url) },
                onSelectRelatedAnime = { targetId ->
                    onDismissMoreDetailsSheet()
                    onNavigateToDetails(targetId)
                },
                onDismiss = onDismissMoreDetailsSheet,
            )
        }
    }

    if (state.showWatchlistPicker) {
        WatchlistPickerSheet(
            currentStatus = state.watchlistStatus,
            onSelectStatus = onSetWatchlistStatus,
            onDismiss = { onSetWatchlistPickerVisible(false) },
        )
    }
}
