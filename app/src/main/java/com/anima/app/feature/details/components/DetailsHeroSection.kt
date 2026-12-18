package com.anima.app.feature.details.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anima.app.core.common.cleanSynopsisCopy
import com.anima.app.core.datastore.DetailsBackgroundMode
import com.anima.app.core.designsystem.components.AnimaAsyncImage
import com.anima.app.core.designsystem.components.AnimaIcons
import com.anima.app.core.designsystem.components.AnimaTitleLogo
import com.anima.app.core.designsystem.components.rememberBackdropFocusState
import com.anima.app.core.designsystem.theme.AnimaColors
import com.anima.app.core.model.AnimeMeta
import java.util.Locale

@Composable
internal fun DetailsCinemaHero(
    detail: AnimeMeta,
    activeSeasonDetail: AnimeMeta?,
    franchiseTitle: String?,
    activeSeasonShortLabel: String?,
    primaryEpisodeNumber: Int,
    hasWatchHistory: Boolean,
    backgroundMode: DetailsBackgroundMode,
    atmosphericTint: Color,
    backdropParallaxProvider: () -> Float,
    isSaved: Boolean,
    savedLabel: String?,
    isSynopsisExpanded: Boolean,
    onHeroHeightMeasured: (Int) -> Unit,
    onPlayClick: () -> Unit,
    onToggleSynopsis: () -> Unit,
    onLibraryClick: () -> Unit,
    onLibraryLongClick: () -> Unit,
    onMoreInfoClick: () -> Unit,
    onShareClick: () -> Unit,
    onTrailerClick: (() -> Unit)?,
) {
    val containerSize = LocalWindowInfo.current.containerSize
    val density = LocalDensity.current
    val screenWidthDp = with(density) { containerSize.width.toDp().value }
    val screenHeightDp = with(density) { containerSize.height.toDp().value }
    val isLandscape = screenWidthDp > screenHeightDp
    val heroHeight = if (isLandscape) 330.dp else (screenHeightDp * 0.48f).dp.coerceIn(360.dp, 450.dp)
    val heroHeightPx = with(density) { heroHeight.roundToPx() }
    LaunchedEffect(heroHeightPx) { onHeroHeightMeasured(heroHeightPx) }

    val heroImageUrl = remember(detail.banner, detail.poster, isLandscape) {
        val usableBanner = detail.banner?.takeIf { !it.contains("/anime/banner/", ignoreCase = true) }
        if (isLandscape) usableBanner ?: detail.poster ?: detail.banner
        else detail.poster ?: usableBanner ?: detail.banner
    }
    val backdropFocus = rememberBackdropFocusState(heroImageUrl)

    val canonicalTitle = remember(franchiseTitle, detail.displayTitle) {
        franchiseTitle?.takeIf { it.isNotBlank() } ?: detail.displayTitle
    }
    val activeMeta = activeSeasonDetail ?: detail
    val scoreText = remember(activeMeta.score) {
        activeMeta.score?.let { score ->
            val normalized = if (score > 10.0) score / 10.0 else score
            String.format(Locale.US, "%.1f", normalized)
        }
    }
    val ctaEpLabel = remember(activeSeasonShortLabel, primaryEpisodeNumber, hasWatchHistory) {
        if (!activeSeasonShortLabel.isNullOrBlank()) {
            val shortSeason = activeSeasonShortLabel.replace("Season ", "S", ignoreCase = true)
            if (hasWatchHistory) "Resume $shortSeason · E$primaryEpisodeNumber" else "Watch $shortSeason · E$primaryEpisodeNumber"
        } else {
            if (hasWatchHistory) "Resume Episode $primaryEpisodeNumber" else "Watch Episode $primaryEpisodeNumber"
        }
    }

    val bottomFadeTarget = when (backgroundMode) {
        DetailsBackgroundMode.NORMAL -> AnimaColors.Background
        DetailsBackgroundMode.DOMINANT_COLOR -> atmosphericTint
        DetailsBackgroundMode.CINEMATIC -> Color.Transparent
    }
    val genresLine = remember(activeMeta.genres, detail.genres) {
        activeMeta.genres.ifEmpty { detail.genres }.take(3).joinToString("  •  ")
    }
    val cleanedSynopsis = remember(activeMeta.synopsis, detail.synopsis) {
        cleanSynopsisCopy(activeMeta.synopsis?.takeIf { it.isNotBlank() } ?: detail.synopsis)
    }

    Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(modifier = Modifier.fillMaxWidth().height(heroHeight).clipToBounds()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (backgroundMode == DetailsBackgroundMode.CINEMATIC) Modifier.featherArtwork() else Modifier),
            ) {
                if (!heroImageUrl.isNullOrBlank()) {
                    AnimaAsyncImage(
                        url = heroImageUrl,
                        contentDescription = canonicalTitle,
                        alignment = backdropFocus.focusedAlignment(if (isLandscape) Alignment.Center else Alignment.TopCenter),
                        exactSize = false,
                        enableCrossfade = true,
                        modifier = Modifier.fillMaxSize().graphicsLayer { translationY = backdropParallaxProvider() },
                    )
                }
            }

            if (backgroundMode != DetailsBackgroundMode.CINEMATIC) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(250.dp)
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                0.00f to Color.Transparent,
                                0.30f to bottomFadeTarget.copy(alpha = 0.20f),
                                0.65f to bottomFadeTarget.copy(alpha = 0.72f),
                                0.88f to bottomFadeTarget.copy(alpha = 0.96f),
                                1.00f to bottomFadeTarget,
                            ),
                        ),
                )
            }

            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                AnimaTitleLogo(
                    logoUrl = detail.logoUrl,
                    fallbackTitle = canonicalTitle,
                    maxHeight = 76.dp,
                    maxWidthFraction = 0.76f,
                    alignment = Alignment.BottomCenter,
                    textStyle = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Black, textAlign = TextAlign.Center),
                    maxLines = 2,
                )
                if (genresLine.isNotBlank()) {
                    Text(
                        text = genresLine,
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                        color = AnimaColors.TextSecondary,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            DetailsMetaCluster(activeMeta, activeSeasonShortLabel, scoreText)

            Button(
                onClick = onPlayClick,
                modifier = Modifier.fillMaxWidth().height(50.dp),
                colors = ButtonDefaults.buttonColors(containerColor = AnimaColors.PrimaryAccent, contentColor = AnimaColors.OnPrimary),
                shape = RoundedCornerShape(999.dp),
                contentPadding = PaddingValues(horizontal = 24.dp),
            ) {
                Icon(painter = painterResource(AnimaIcons.Play), contentDescription = null, tint = AnimaColors.OnPrimary, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = ctaEpLabel,
                    style = MaterialTheme.typography.labelLarge.copy(fontSize = 15.sp, fontWeight = FontWeight.Bold),
                    color = AnimaColors.OnPrimary,
                )
            }

            HeroQuickActionsRow(
                isSaved = isSaved, savedLabel = savedLabel,
                onLibraryClick = onLibraryClick, onLibraryLongClick = onLibraryLongClick,
                onMoreInfoClick = onMoreInfoClick,
                onShareClick = onShareClick, onTrailerClick = onTrailerClick,
            )

            if (!cleanedSynopsis.isNullOrBlank()) {
                ExpandableSynopsisBlock(text = cleanedSynopsis, expanded = isSynopsisExpanded, onToggle = onToggleSynopsis)
            }
            EditorialQuickSpecsLedger(detail = activeMeta, fallbackDetail = detail, onMoreInfoClick = onMoreInfoClick)
        }
    }
}
