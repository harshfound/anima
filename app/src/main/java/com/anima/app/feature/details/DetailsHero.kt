package com.anima.app.feature.details

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anima.app.R
import com.anima.app.core.datastore.DetailsBackgroundMode
import com.anima.app.core.designsystem.components.AnimaAsyncImage
import com.anima.app.core.designsystem.components.AnimaTitleLogo
import com.anima.app.core.designsystem.components.rememberBackdropFocusState
import com.anima.app.core.designsystem.theme.AnimaColors
import com.anima.app.core.designsystem.theme.animaCombinedPressScale
import com.anima.app.core.designsystem.theme.animaPressScale
import com.anima.app.core.model.AnimeFormat
import com.anima.app.core.model.AnimeMeta
import com.anima.app.core.model.AnimeStatus
import java.util.Locale

private val DetailsStarGold = Color(0xFFF5C518)
private val DetailsDubIce = Color(0xFF93C5FD)
private val TrailingSourceRegex = Regex("""\s*\(\s*Source\s*:[^)]+\)\s*$""", RegexOption.IGNORE_CASE)

@Composable
internal fun DetailsCinemaHero(
    detail: AnimeMeta,
    activeSeasonDetail: AnimeMeta?,
    franchiseTitle: String?,
    activeSeasonShortLabel: String?,
    ctaLabel: String,
    ctaPlayable: Boolean,
    backgroundMode: DetailsBackgroundMode,
    atmosphericTint: Color,
    backdropParallaxProvider: () -> Float,
    isSaved: Boolean,
    savedLabel: String?,
    isSynopsisExpanded: Boolean,
    onHeroHeightMeasured: (Int) -> Unit,
    onHeroCtaBottomMeasured: (Int) -> Unit,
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
    var heroRootCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var heroCtaCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    LaunchedEffect(heroRootCoords, heroCtaCoords) {
        val root = heroRootCoords
        val cta = heroCtaCoords
        if (root != null && cta != null && root.isAttached && cta.isAttached) {
            val bottomPx = (cta.positionInWindow().y - root.positionInWindow().y + cta.size.height)
                .toInt()
                .coerceAtLeast(0)
            if (bottomPx > 0) onHeroCtaBottomMeasured(bottomPx)
        }
    }

    val usableBanner = remember(detail.banner) {
        detail.banner?.takeIf { !it.contains("/anime/banner/", ignoreCase = true) }
    }
    val heroImageUrl = if (isLandscape) {
        usableBanner ?: detail.poster ?: detail.banner
    } else {
        detail.poster ?: usableBanner ?: detail.banner
    }
    val backdropFocus = rememberBackdropFocusState(heroImageUrl)

    val canonicalTitle = franchiseTitle?.takeIf { it.isNotBlank() } ?: detail.displayTitle
    val activeMeta = activeSeasonDetail ?: detail
    val scoreText = activeMeta.score?.let { score ->
        val normalized = if (score > 10.0) score / 10.0 else score
        String.format(Locale.US, "%.1f", normalized)
    }

    val bottomFadeTarget = when (backgroundMode) {
        DetailsBackgroundMode.NORMAL -> AnimaColors.Background
        DetailsBackgroundMode.DOMINANT_COLOR -> atmosphericTint
        DetailsBackgroundMode.CINEMATIC -> Color.Transparent
    }

    val genresLine = remember(activeMeta.genres, detail.genres) {
        activeMeta.genres.ifEmpty { detail.genres }.take(3).joinToString("  •  ")
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .onGloballyPositioned { heroRootCoords = it },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(heroHeight)
                .clipToBounds(),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (backgroundMode == DetailsBackgroundMode.CINEMATIC) {
                            Modifier.featherArtwork()
                        } else {
                            Modifier
                        },
                    ),
            ) {
                if (!heroImageUrl.isNullOrBlank()) {
                    AnimaAsyncImage(
                        url = heroImageUrl,
                        contentDescription = canonicalTitle,
                        alignment = backdropFocus.focusedAlignment(
                            if (isLandscape) Alignment.Center else Alignment.TopCenter,
                        ),
                        exactSize = false,
                        enableCrossfade = true,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                translationY = backdropParallaxProvider()
                            },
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
                    textStyle = MaterialTheme.typography.displaySmall.copy(
                        fontWeight = FontWeight.Black,
                        textAlign = TextAlign.Center,
                    ),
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
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            DetailsMetaCluster(
                detail = activeMeta,
                activeSeasonShortLabel = activeSeasonShortLabel,
                scoreText = scoreText,
            )

            Button(
                onClick = onPlayClick,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .onGloballyPositioned { heroCtaCoords = it },
                colors = ButtonDefaults.buttonColors(
                    containerColor = AnimaColors.PrimaryAccent,
                    contentColor = AnimaColors.OnPrimary,
                ),
                shape = RoundedCornerShape(999.dp),
                contentPadding = PaddingValues(horizontal = 24.dp),
            ) {
                Icon(
                    painter = painterResource(
                        if (ctaPlayable) R.drawable.ic_play else R.drawable.ic_calendar,
                    ),
                    contentDescription = null,
                    tint = AnimaColors.OnPrimary,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = ctaLabel,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    color = AnimaColors.OnPrimary,
                )
            }

            // Borderless Subtle OTT Quick Actions Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.Top,
            ) {
                HeroCircleAction(
                    iconRes = if (isSaved) R.drawable.ic_bookmark_filled else R.drawable.ic_bookmark,
                    label = savedLabel ?: if (isSaved) "Saved" else "My List",
                    active = isSaved,
                    onClick = onLibraryClick,
                    onLongClick = onLibraryLongClick,
                    modifier = Modifier.weight(1f),
                )
                // Fixed slots: actions never move between titles. Download All
                // lives in the episode toolbar (and sticky bar), not here.
                if (onTrailerClick != null) {
                    HeroCircleAction(
                        iconRes = R.drawable.ic_play,
                        label = "Trailer",
                        onClick = onTrailerClick,
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    Spacer(modifier = Modifier.weight(1f))
                }
                HeroCircleAction(
                    iconRes = R.drawable.ic_info,
                    label = "Info",
                    onClick = onMoreInfoClick,
                    modifier = Modifier.weight(1f),
                )
                HeroCircleAction(
                    iconRes = R.drawable.ic_share,
                    label = "Share",
                    onClick = onShareClick,
                    modifier = Modifier.weight(1f),
                )
            }

            // Overflow-Aware Synopsis
            val cleanedSynopsis = remember(activeMeta.synopsis, detail.synopsis) {
                cleanSynopsisCopy(activeMeta.synopsis?.takeIf { it.isNotBlank() } ?: detail.synopsis)
            }
            if (!cleanedSynopsis.isNullOrBlank()) {
                ExpandableSynopsisBlock(
                    text = cleanedSynopsis,
                    expanded = isSynopsisExpanded,
                    onToggle = onToggleSynopsis,
                )
            }

            // Clean Typographic Metadata Ledger (Zero boxed card clutter)
            EditorialQuickSpecsLedger(
                detail = activeMeta,
                fallbackDetail = detail,
            )
        }
    }
}

@Composable
private fun ExpandableSynopsisBlock(
    text: String,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    var hasOverflow by remember(text) { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow,
                ),
            )
            .clickable(enabled = hasOverflow || expanded, onClick = onToggle),
        horizontalAlignment = Alignment.Start,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium.copy(
                lineHeight = 21.sp,
            ),
            color = AnimaColors.TextPrimary.copy(alpha = 0.88f),
            maxLines = if (expanded) Int.MAX_VALUE else 3,
            overflow = TextOverflow.Ellipsis,
            onTextLayout = { result ->
                if (!expanded) {
                    hasOverflow = result.hasVisualOverflow
                }
            },
        )
        if (hasOverflow || expanded) {
            Row(
                modifier = Modifier
                    .padding(top = 6.dp)
                    .heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = if (expanded) "Show less" else "Show more",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = AnimaColors.TextSecondary,
                )
                Icon(
                    painter = painterResource(
                        if (expanded) R.drawable.ic_chevron_left else R.drawable.ic_chevron_down,
                    ),
                    contentDescription = null,
                    tint = AnimaColors.TextSecondary,
                    modifier = Modifier
                        .size(14.dp)
                        .then(
                            if (expanded) Modifier.graphicsLayer { rotationZ = 90f } else Modifier,
                        ),
                )
            }
        }
    }
}

@Composable
private fun EditorialQuickSpecsLedger(
    detail: AnimeMeta,
    fallbackDetail: AnimeMeta,
) {
    val primaryStudios = remember(detail.studios, fallbackDetail.studios) {
        val list = detail.studios.ifEmpty { fallbackDetail.studios }
        list.sortedByDescending { it.isAnimationStudio }
            .map { it.name.trim() }
            .filter { it.isNotBlank() }
            .distinctBy { it.lowercase() }
            .take(2)
            .joinToString(", ")
    }
    val broadcastText = remember(detail, fallbackDetail) {
        val src = detail.takeIf { it.season != null || it.year != null } ?: fallbackDetail
        val seasonName = src.season?.name?.lowercase()?.replaceFirstChar(Char::uppercase)
        val yr = src.year?.toString()
        val timePart = listOfNotNull(seasonName, yr).joinToString(" ").takeIf { it.isNotBlank() }
        val statusName = src.status.takeIf { it != AnimeStatus.UNKNOWN }?.name
            ?.lowercase()
            ?.replace('_', ' ')
            ?.replaceFirstChar(Char::uppercase)
        listOfNotNull(timePart, statusName).joinToString(" · ").takeIf { it.isNotBlank() }
    }
    val formatSpecs = remember(detail, fallbackDetail) {
        val ep = detail.episodeCount ?: fallbackDetail.episodeCount
        val dur = detail.durationMinutes ?: fallbackDetail.durationMinutes
        val srcMat = (detail.sourceMaterial ?: fallbackDetail.sourceMaterial)
            ?.lowercase()
            ?.replace('_', ' ')
            ?.replaceFirstChar(Char::uppercase)
        buildList {
            ep?.takeIf { it > 0 }?.let { add(if (it == 1) "1 Ep" else "$it Eps") }
            dur?.takeIf { it > 0 }?.let { add("${it}m") }
            srcMat?.takeIf { it.isNotBlank() }?.let { add(it) }
        }.joinToString(" · ").takeIf { it.isNotBlank() }
    }

    val rows = remember(primaryStudios, broadcastText, formatSpecs) {
        buildList {
            if (primaryStudios.isNotBlank()) add("Studio" to primaryStudios)
            if (!broadcastText.isNullOrBlank()) add("Release" to broadcastText)
            if (!formatSpecs.isNullOrBlank()) add("Details" to formatSpecs)
        }
    }
    if (rows.isEmpty()) return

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
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                    color = AnimaColors.TextMuted,
                )
                Text(
                    text = value,
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                    color = AnimaColors.TextPrimary,
                    textAlign = TextAlign.End,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(start = 16.dp),
                )
            }
            if (idx < rows.lastIndex) {
                HorizontalDivider(thickness = 0.5.dp, color = Color.White.copy(alpha = 0.08f))
            }
        }
    }
}

internal fun cleanSynopsisCopy(raw: String?): String? {
    if (raw.isNullOrBlank()) return null
    return raw
        .replace(TrailingSourceRegex, "")
        .replace(Regex("\n{3,}"), "\n\n")
        .trim()
        .takeIf { it.isNotBlank() }
}

@Composable
private fun DetailsMetaCluster(
    detail: AnimeMeta,
    activeSeasonShortLabel: String?,
    scoreText: String?,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (detail.status == AnimeStatus.RELEASING) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(AnimaColors.SemanticAiring),
            )
        }
        if (scoreText != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_star),
                    contentDescription = null,
                    tint = DetailsStarGold,
                    modifier = Modifier.size(13.dp),
                )
                Text(
                    text = scoreText,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    color = AnimaColors.TextPrimary,
                )
            }
            MetaDot()
        }
        if (!activeSeasonShortLabel.isNullOrBlank()) {
            MetaText(activeSeasonShortLabel)
            MetaDot()
        }
        detail.format.takeIf { it != AnimeFormat.UNKNOWN }?.let { fmt ->
            MetaText(fmt.name.replace('_', ' '))
            MetaDot()
        }
        detail.year?.let { yr ->
            MetaText(yr.toString())
            MetaDot()
        }
        Text(
            text = "SUB",
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
            ),
            color = AnimaColors.TextSecondary,
        )
        if (detail.hasDub) {
            Text(
                text = "· DUB",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                ),
                color = DetailsDubIce,
            )
        }
    }
}

@Composable
private fun HeroCircleAction(
    iconRes: Int,
    label: String,
    active: Boolean = false,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val clickMod = if (onLongClick != null) {
        Modifier.animaCombinedPressScale(pressedScale = 0.94f, onClick = onClick, onLongClick = onLongClick)
    } else {
        Modifier.animaPressScale(pressedScale = 0.94f, onClick = onClick)
    }
    Column(
        modifier = modifier
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .then(clickMod)
            .padding(vertical = 4.dp, horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(
                    Brush.verticalGradient(
                        if (active) {
                            listOf(
                                AnimaColors.PrimaryAccent.copy(alpha = 0.24f),
                                AnimaColors.PrimaryAccent.copy(alpha = 0.14f),
                            )
                        } else {
                            listOf(
                                Color.White.copy(alpha = 0.16f),
                                Color.White.copy(alpha = 0.08f),
                            )
                        },
                    ),
                )
                .border(
                    width = 0.75.dp,
                    brush = Brush.verticalGradient(
                        if (active) {
                            listOf(
                                AnimaColors.PrimaryAccent.copy(alpha = 0.70f),
                                AnimaColors.PrimaryAccent.copy(alpha = 0.28f),
                            )
                        } else {
                            listOf(
                                Color.White.copy(alpha = 0.34f),
                                Color.White.copy(alpha = 0.10f),
                            )
                        },
                    ),
                    shape = CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = label,
                tint = if (active) AnimaColors.PrimaryAccent else AnimaColors.TextPrimary,
                modifier = Modifier.size(18.dp),
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 11.sp,
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
            ),
            color = if (active) AnimaColors.TextPrimary else AnimaColors.TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun MetaText(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp),
        color = AnimaColors.TextSecondary,
        maxLines = 1,
    )
}

@Composable
private fun MetaDot() {
    Box(
        modifier = Modifier
            .size(3.dp)
            .clip(CircleShape)
            .background(AnimaColors.TextMuted.copy(alpha = 0.7f)),
    )
}
