package com.anima.app.core.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anima.app.core.data.ContinueWatchingItem
import com.anima.app.core.designsystem.theme.AnimaColors
import com.anima.app.core.designsystem.theme.animaCombinedPressScale
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import java.util.Locale
import kotlin.math.roundToInt

private val UpNextGlassTint = Color(0xFF6D28D9).copy(alpha = 0.62f)

@Composable
fun ContinueWatchingCard(
    item: ContinueWatchingItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
) {
    val entry = item.entry
    val shape = RoundedCornerShape(14.dp)
    val progress = item.progressFraction
    val cardHazeState = rememberHazeState()

    val statusBadgeText = remember(item) {
        when {
            item.isUpNext -> "UP NEXT"
            entry.durationMs > entry.positionMs && entry.durationMs > 0L -> {
                val minsLeft = ((entry.durationMs - entry.positionMs) / 60_000L).coerceAtLeast(1L)
                val hours = minsLeft / 60L
                val mins = minsLeft % 60L
                if (hours > 0L) "${hours}h ${mins}m left" else "${minsLeft}m left"
            }
            progress > 0f -> "${(progress * 100f).roundToInt().coerceIn(1, 99)}% watched"
            else -> item.category.uppercase(Locale.ROOT)
        }
    }

    val episodeSubtitle = remember(item) {
        val epLabel = "Ep ${item.targetEpisodeNumber}"
        val epName = entry.episodeTitle?.takeIf { it.isNotBlank() }
        if (epName != null) "$epLabel · $epName" else epLabel
    }

    Box(
        modifier = modifier
            .width(260.dp)
            .aspectRatio(16f / 9f)
            .clip(shape)
            .background(AnimaColors.SurfaceLow)
            .border(0.75.dp, AnimaColors.HairlineBorderStrong, shape)
            .animaCombinedPressScale(
                pressedScale = 0.96f,
                onLongClick = onLongClick,
                onClick = onClick,
            ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .hazeSource(state = cardHazeState),
        ) {
            AnimaAsyncImage(
                url = item.artworkUrl,
                contentDescription = item.title,
                alignment = if (item.isLandscapeArtwork) Alignment.Center else Alignment.TopCenter,
                enableCrossfade = true,
                modifier = Modifier.fillMaxSize(),
            )

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.0f to Color.Black.copy(alpha = 0.22f),
                            0.34f to Color.Transparent,
                            0.66f to AnimaColors.Background.copy(alpha = 0.74f),
                            1.0f to AnimaColors.Background.copy(alpha = 0.96f),
                        ),
                    ),
            )
        }

        // Top-left: Episode & audio category frosted pill
        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(10.dp)
                .animaGlassSurface(
                    shape = CircleShape,
                    hazeState = cardHazeState,
                    hazeFactory = ChipGlassHazeFactory,
                    borderWidth = 0.65.dp,
                )
                .padding(horizontal = 9.dp, vertical = 3.5.dp),
        ) {
            Text(
                text = "EP ${item.targetEpisodeNumber} · ${item.category.uppercase(Locale.ROOT)}",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.4.sp,
                ),
                color = AnimaColors.TextPrimary,
                maxLines = 1,
            )
        }

        // Top-right: Remaining time / UP NEXT frosted pill
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(10.dp)
                .then(
                    if (item.isUpNext) {
                        Modifier.animaGlassSurface(
                            shape = CircleShape,
                            hazeState = cardHazeState,
                            hazeFactory = ChipGlassHazeFactory,
                            tintColor = UpNextGlassTint,
                            borderWidth = 0.75.dp,
                            borderColor = Color.White.copy(alpha = 0.26f),
                        )
                    } else {
                        Modifier.animaGlassSurface(
                            shape = CircleShape,
                            hazeState = cardHazeState,
                            hazeFactory = ChipGlassHazeFactory,
                            borderWidth = 0.65.dp,
                        )
                    },
                )
                .padding(horizontal = 9.dp, vertical = 3.5.dp),
        ) {
            Text(
                text = statusBadgeText,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.3.sp,
                ),
                color = Color.White,
                maxLines = 1,
            )
        }

        // Bottom content & play CTA
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(horizontal = 11.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = AnimaColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = episodeSubtitle,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                        color = AnimaColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(AnimaColors.PrimaryAccent),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(AnimaIcons.Play),
                        contentDescription = if (item.isUpNext) "Play Next" else "Resume",
                        tint = AnimaColors.OnPrimary,
                        modifier = Modifier.size(12.dp),
                    )
                }
            }

            if (!item.isUpNext && progress > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color.White.copy(alpha = 0.24f)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progress)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(999.dp))
                            .background(AnimaColors.PrimaryAccent),
                    )
                }
            }
        }
    }
}
