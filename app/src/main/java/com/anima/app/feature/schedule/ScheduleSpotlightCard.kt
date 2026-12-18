package com.anima.app.feature.schedule

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anima.app.core.common.DateFormatters
import com.anima.app.core.designsystem.components.AnimaAsyncImage
import com.anima.app.core.designsystem.components.AnimaIcons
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
    val countdown = DateFormatters.formatScheduleCountdown(entry.airingAtUnix, nowEpochSec)
    val timeLabel = if (use24HourTime) {
        DateFormatters.formatAirTime(entry.airingAtUnix)
    } else {
        DateFormatters.formatAirTime12h(entry.airingAtUnix)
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
                        text = "AIRING NEXT · $countdown".uppercase(Locale.US),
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

            IconButton(onClick = onToggleBookmark, modifier = Modifier.size(48.dp)) {
                Icon(
                    painter = painterResource(
                        if (isBookmarked) AnimaIcons.BookmarkFilled else AnimaIcons.Bookmark,
                    ),
                    contentDescription = if (isBookmarked) "Remove from My List" else "Add to My List",
                    tint = if (isBookmarked) AnimaColors.PrimaryAccent else AnimaColors.TextSecondary,
                    modifier = Modifier.size(19.dp),
                )
            }
        }
    }
}
