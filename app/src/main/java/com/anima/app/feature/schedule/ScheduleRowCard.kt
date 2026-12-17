package com.anima.app.feature.schedule

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anima.app.R
import com.anima.app.core.designsystem.components.AnimaAsyncImage
import com.anima.app.core.designsystem.components.SkeletonBlock
import com.anima.app.core.designsystem.components.skeleton
import com.anima.app.core.designsystem.theme.AnimaColors
import com.anima.app.core.designsystem.theme.animaPressScale
import com.anima.app.core.model.ScheduleEntry
import java.util.Locale

@Composable
internal fun ScheduleNextUpSpotlightCard(
    entry: ScheduleEntry,
    isBookmarked: Boolean,
    nowEpochSec: Long,
    use24HourTime: Boolean,
    onClick: () -> Unit,
    onToggleBookmark: () -> Unit,
) {
    val countdown = ScheduleTimeFormatter.formatCountdown(entry.airingAtUnix, nowEpochSec)
    val timeLabel = if (use24HourTime) {
        ScheduleTimeFormatter.formatAirTime(entry.airingAtUnix)
    } else {
        ScheduleTimeFormatter.formatAirTime12h(entry.airingAtUnix)
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFF0E1412))
            .background(
                Brush.horizontalGradient(
                    listOf(
                        AnimaColors.SemanticAiring.copy(alpha = 0.16f),
                        Color.White.copy(alpha = 0.04f),
                    ),
                ),
            )
            .border(0.75.dp, AnimaColors.SemanticAiring.copy(alpha = 0.38f), RoundedCornerShape(16.dp))
            .animaPressScale(pressedScale = 0.985f, onClick = onClick)
            .padding(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .width(56.dp)
                    .aspectRatio(2f / 3f)
                    .clip(RoundedCornerShape(9.dp))
                    .background(AnimaColors.Surface),
            ) {
                AnimaAsyncImage(
                    url = entry.anime.poster,
                    contentDescription = entry.anime.displayTitle,
                    alignment = Alignment.TopCenter,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(AnimaColors.SemanticAiring),
                    )
                    Text(
                        text = "AIRING NEXT · $countdown".uppercase(),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp,
                            fontFeatureSettings = "tnum",
                        ),
                        color = AnimaColors.SemanticAiring,
                    )
                }

                Text(
                    text = entry.anime.displayTitle,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = AnimaColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )

                Text(
                    text = "Episode ${entry.episode} · $timeLabel${entry.anime.genres.firstOrNull()?.let { " · $it" }.orEmpty()}",
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = AnimaColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            IconButton(onClick = onToggleBookmark, modifier = Modifier.size(44.dp)) {
                Icon(
                    painter = painterResource(
                        if (isBookmarked) R.drawable.ic_bookmark_filled else R.drawable.ic_bookmark,
                    ),
                    contentDescription = if (isBookmarked) "Remove from My List" else "Add to My List",
                    tint = if (isBookmarked) AnimaColors.PrimaryAccent else AnimaColors.TextSecondary,
                    modifier = Modifier.size(19.dp),
                )
            }
        }
    }
}

@Composable
internal fun ScheduleEntryRow(
    entry: ScheduleEntry,
    isBookmarked: Boolean,
    nowEpochSec: Long,
    use24HourTime: Boolean,
    onClick: () -> Unit,
    onToggleBookmark: () -> Unit,
) {
    val shape = RoundedCornerShape(14.dp)
    val isAired = entry.airingAtUnix <= nowEpochSec
    val countdownText = ScheduleTimeFormatter.formatCountdown(entry.airingAtUnix, nowEpochSec)
    val timeText = if (use24HourTime) {
        ScheduleTimeFormatter.formatAirTime(entry.airingAtUnix)
    } else {
        ScheduleTimeFormatter.formatAirTime12h(entry.airingAtUnix)
    }
    val scoreText = entry.anime.score?.let { sc ->
        val norm = if (sc > 10.0) sc / 10.0 else sc
        if (norm > 0.0) String.format(Locale.US, "★ %.1f", norm) else null
    }

    val cardBg = when {
        isBookmarked && !isAired -> Color.White.copy(alpha = 0.085f)
        !isAired -> Color.White.copy(alpha = 0.055f)
        else -> Color.White.copy(alpha = 0.032f)
    }
    val cardBorder = when {
        isBookmarked && !isAired -> AnimaColors.PrimaryAccent.copy(alpha = 0.35f)
        else -> Color.White.copy(alpha = 0.09f)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (isAired) 0.72f else 1f)
            .clip(shape)
            .background(cardBg)
            .border(0.6.dp, cardBorder, shape)
            .animaPressScale(pressedScale = 0.985f, onClick = onClick)
            .padding(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Time & Status Column
        Column(
            modifier = Modifier.width(52.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = timeText,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = FontWeight.Bold,
                    fontFeatureSettings = "tnum",
                ),
                color = if (isAired) AnimaColors.TextMuted else AnimaColors.TextPrimary,
                maxLines = 1,
            )
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(
                        if (!isAired) AnimaColors.SemanticAiring.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.08f),
                    )
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            ) {
                Text(
                    text = "E${entry.episode}",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        fontFeatureSettings = "tnum",
                    ),
                    color = if (!isAired) AnimaColors.SemanticAiring else AnimaColors.TextMuted,
                    maxLines = 1,
                )
            }
        }

        // Poster Artwork
        Box(
            modifier = Modifier
                .width(54.dp)
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(8.dp))
                .background(AnimaColors.Surface),
        ) {
            AnimaAsyncImage(
                url = entry.anime.poster,
                contentDescription = entry.anime.displayTitle,
                alignment = Alignment.TopCenter,
                modifier = Modifier.fillMaxSize(),
            )
        }

        // Show Metadata
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = entry.anime.displayTitle,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = AnimaColors.TextPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            val genreMeta = listOfNotNull(
                scoreText,
                entry.anime.genres.take(2).joinToString(" · ").takeIf { it.isNotBlank() },
            ).joinToString("  •  ")
            if (genreMeta.isNotBlank()) {
                Text(
                    text = genreMeta,
                    style = MaterialTheme.typography.labelSmall,
                    color = AnimaColors.TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ScheduleTagChip(
                    text = countdownText,
                    color = if (isAired) AnimaColors.TextMuted else AnimaColors.SemanticAiring,
                    bg = if (isAired) Color.White.copy(alpha = 0.06f) else AnimaColors.SemanticAiring.copy(alpha = 0.14f),
                )
                if (isBookmarked) {
                    ScheduleTagChip(
                        text = "My List",
                        color = AnimaColors.PrimaryAccent,
                        bg = AnimaColors.PrimaryAccent.copy(alpha = 0.14f),
                    )
                }
                if (entry.anime.hasDub) {
                    ScheduleTagChip(
                        text = "DUB",
                        color = Color(0xFF93C5FD),
                        bg = Color(0xFF93C5FD).copy(alpha = 0.14f),
                    )
                }
            }
        }

        IconButton(
            onClick = onToggleBookmark,
            modifier = Modifier.size(48.dp),
        ) {
            Icon(
                painter = painterResource(
                    if (isBookmarked) R.drawable.ic_bookmark_filled else R.drawable.ic_bookmark,
                ),
                contentDescription = if (isBookmarked) "Remove from My List" else "Add to My List",
                tint = if (isBookmarked) AnimaColors.PrimaryAccent else AnimaColors.TextMuted,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun ScheduleTagChip(
    text: String,
    color: Color,
    bg: Color,
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(5.dp))
            .background(bg)
            .padding(horizontal = 6.dp, vertical = 2.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                fontFeatureSettings = "tnum",
            ),
            color = color,
            maxLines = 1,
        )
    }
}

@Composable
internal fun ScheduleRowShimmer() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White.copy(alpha = 0.04f))
            .border(0.6.dp, Color.White.copy(alpha = 0.07f), RoundedCornerShape(14.dp))
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SkeletonBlock(width = 42.dp, height = 14.dp, cornerRadius = 4.dp)
            SkeletonBlock(width = 30.dp, height = 18.dp, cornerRadius = 99.dp)
        }
        Box(
            modifier = Modifier
                .width(54.dp)
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(8.dp))
                .skeleton(RoundedCornerShape(8.dp)),
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            SkeletonBlock(modifier = Modifier.fillMaxWidth(0.78f), height = 15.dp, cornerRadius = 4.dp)
            SkeletonBlock(modifier = Modifier.fillMaxWidth(0.50f), height = 11.dp, cornerRadius = 4.dp)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                SkeletonBlock(width = 58.dp, height = 18.dp, cornerRadius = 5.dp)
                SkeletonBlock(width = 44.dp, height = 18.dp, cornerRadius = 5.dp)
            }
        }
    }
}
