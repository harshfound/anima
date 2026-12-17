package com.anima.app.core.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anima.app.R
import com.anima.app.core.designsystem.theme.AnimaColors
import com.anima.app.core.designsystem.theme.animaCombinedPressScale
import com.anima.app.core.model.AnimeCard
import com.anima.app.core.model.AnimeFormat
import com.anima.app.core.model.AnimeStatus
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import java.util.Locale

private val CardStarGold = Color(0xFFF5C518)
private val CardDubIce = Color(0xFF93C5FD)

@Composable
fun PosterCard(
    anime: AnimeCard,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    width: Dp? = 130.dp,
    sharedElementPrefix: String? = null,
    rankNumber: Int? = null,
    isSaved: Boolean = false,
    onLongClick: (() -> Unit)? = null,
) {
    val cardModifier = if (width != null) modifier.width(width) else modifier.fillMaxWidth()
    val cornerRadius = 12.dp
    val shape = RoundedCornerShape(cornerRadius)
    val imageUrl = anime.poster ?: anime.banner
    val cardHazeState = rememberHazeState()

    val scoreText = remember(anime.score) {
        anime.score?.let { score ->
            val normalized = if (score > 10.0) score / 10.0 else score
            if (normalized > 0.0) String.format(Locale.US, "%.1f", normalized) else null
        }
    }

    val formatLabel = remember(anime.format) {
        when (anime.format) {
            AnimeFormat.MOVIE -> "Movie"
            AnimeFormat.OVA -> "OVA"
            AnimeFormat.ONA -> "ONA"
            AnimeFormat.SPECIAL -> "Special"
            else -> null
        }
    }

    Column(
        modifier = cardModifier.animaCombinedPressScale(
            pressedScale = 0.96f,
            onLongClick = onLongClick,
            onClick = onClick,
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(shape)
                .background(AnimaColors.SurfaceLow)
                .border(0.75.dp, AnimaColors.HairlineBorderStrong, shape),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .hazeSource(state = cardHazeState),
            ) {
                AnimaAsyncImage(
                    url = imageUrl,
                    contentDescription = anime.displayTitle,
                    enableCrossfade = true,
                    modifier = Modifier.fillMaxSize(),
                )

                // Subtle bottom edge depth gradient for corner badge legibility
                if (rankNumber != null || scoreText != null || anime.status == AnimeStatus.RELEASING || isSaved) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .height(42.dp)
                            .background(
                                Brush.verticalGradient(
                                    0.0f to Color.Transparent,
                                    1.0f to Color.Black.copy(alpha = 0.55f),
                                ),
                            ),
                    )
                }
            }

            if (rankNumber != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(7.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(AnimaColors.PrimaryAccent)
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = "#$rankNumber",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = (-0.2).sp,
                        ),
                        color = AnimaColors.OnPrimary,
                        maxLines = 1,
                    )
                }
            } else if (anime.status == AnimeStatus.RELEASING) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(7.dp)
                        .animaGlassSurface(
                            shape = CircleShape,
                            hazeState = cardHazeState,
                            hazeFactory = ChipGlassHazeFactory,
                            borderWidth = 0.65.dp,
                        )
                        .padding(horizontal = 7.dp, vertical = 2.5.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(5.dp)
                                .clip(CircleShape)
                                .background(AnimaColors.SemanticAiring),
                        )
                        Text(
                            text = "AIRING",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 8.5.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.4.sp,
                            ),
                            color = AnimaColors.TextPrimary,
                            maxLines = 1,
                        )
                    }
                }
            }

            if (isSaved) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(7.dp)
                        .size(24.dp)
                        .animaGlassSurface(
                            shape = CircleShape,
                            hazeState = cardHazeState,
                            hazeFactory = ChipGlassHazeFactory,
                            borderWidth = 0.75.dp,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_bookmark_filled),
                        contentDescription = "In My List",
                        tint = AnimaColors.PrimaryAccent,
                        modifier = Modifier.size(11.dp),
                    )
                }
            }

            if (scoreText != null) {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .animaGlassSurface(
                            shape = CircleShape,
                            hazeState = cardHazeState,
                            hazeFactory = ChipGlassHazeFactory,
                            borderWidth = 0.65.dp,
                        )
                        .padding(horizontal = 7.dp, vertical = 2.5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_star),
                        contentDescription = null,
                        tint = CardStarGold,
                        modifier = Modifier.size(9.dp),
                    )
                    Text(
                        text = scoreText,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                        color = AnimaColors.TextPrimary,
                        maxLines = 1,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(7.dp))

        Text(
            text = anime.displayTitle,
            style = MaterialTheme.typography.titleSmall.copy(
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                lineHeight = 16.sp,
            ),
            color = AnimaColors.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )

        Spacer(modifier = Modifier.height(2.dp))

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            val primaryMeta = listOfNotNull(
                anime.year?.toString(),
                formatLabel ?: anime.genres.firstOrNull(),
            ).joinToString(" · ")
            if (primaryMeta.isNotEmpty()) {
                Text(
                    text = primaryMeta,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                    color = AnimaColors.TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
            }
            if (anime.hasDub) {
                if (primaryMeta.isNotEmpty()) {
                    Text(
                        text = "·",
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                        color = AnimaColors.TextMuted,
                    )
                }
                Text(
                    text = "DUB",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.4.sp,
                    ),
                    color = CardDubIce,
                    maxLines = 1,
                )
            }
        }
    }
}
