package com.anima.app.feature.details.components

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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import com.anima.app.core.designsystem.components.AnimaIcons
import com.anima.app.core.designsystem.components.AnimaTitleLogo
import com.anima.app.core.designsystem.theme.AnimaColors
import com.anima.app.core.designsystem.theme.animaPressScale

@Composable
internal fun BoxScope.DetailsTopToolbar(
    statusBarTop: Dp,
    screenHeight: Dp,
    title: String?,
    logoUrl: String?,
    isHeroCollapsedProvider: () -> Boolean,
    cinematicBackdrop: ImageBitmap?,
    useCinematicHeader: Boolean,
    headerBackgroundColor: Color,
    onBack: () -> Unit,
) {
    val isHeroCollapsed = isHeroCollapsedProvider()
    val targetProgress = if (isHeroCollapsed) 1f else 0f
    val headerProgress by animateFloatAsState(
        targetValue = targetProgress,
        animationSpec = tween(durationMillis = if (targetProgress > 0f) 160 else 110, easing = LinearOutSlowInEasing),
        label = "details_floating_header_progress",
    )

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
                painter = painterResource(AnimaIcons.ChevronLeft),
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
                .then(if (!useCinematicHeader) Modifier.background(headerBackgroundColor) else Modifier),
        ) {
            if (useCinematicHeader) {
                Box(modifier = Modifier.matchParentSize()) {
                    CinematicHeaderBackdrop(image = cinematicBackdrop, screenHeight = screenHeight)
                    Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.22f)))
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = headerTopPadding, start = 10.dp, end = 10.dp)
                    .height(56.dp)
                    .graphicsLayer { alpha = headerProgress },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (headerProgress > 0.05f) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .animaPressScale(pressedScale = 0.92f, onClick = onBack),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(AnimaIcons.ChevronLeft),
                            contentDescription = "Back",
                            tint = Color.White,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                } else {
                    Spacer(modifier = Modifier.size(48.dp))
                }

                Box(modifier = Modifier.weight(1f).padding(horizontal = 10.dp), contentAlignment = Alignment.Center) {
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

                Spacer(modifier = Modifier.size(48.dp))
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
    visibleProvider: () -> Boolean,
    episodeNumber: Int,
    hasWatchHistory: Boolean,
    isSaved: Boolean,
    onPlayClick: () -> Unit,
    onBookmarkClick: () -> Unit,
) {
    AnimatedVisibility(
        visible = visibleProvider(),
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
                        painter = painterResource(AnimaIcons.Play),
                        contentDescription = null,
                        tint = AnimaColors.OnPrimary,
                        modifier = Modifier.size(15.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (hasWatchHistory) "Resume E$episodeNumber" else "Watch E$episodeNumber",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = AnimaColors.OnPrimary,
                    )
                }

                StickyActionIconButton(
                    iconRes = if (isSaved) AnimaIcons.BookmarkFilled else AnimaIcons.Bookmark,
                    contentDescription = "Save to Library",
                    tint = if (isSaved) AnimaColors.PrimaryAccent else AnimaColors.TextPrimary,
                    onClick = onBookmarkClick,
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
