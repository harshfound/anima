package com.anima.app.feature.home.hero

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anima.app.core.data.ContinueWatchingItem
import com.anima.app.core.designsystem.components.AnimaIcons
import com.anima.app.core.designsystem.components.ChipGlassHazeFactory
import com.anima.app.core.designsystem.components.HeroGlassHazeFactory
import com.anima.app.core.designsystem.components.MetaDot
import com.anima.app.core.designsystem.components.animaGlassSurface
import com.anima.app.core.designsystem.theme.AnimaColors
import com.anima.app.core.model.AnimeFormat
import dev.chrisbanes.haze.HazeState

private val StarGold = Color(0xFFF5C518)
private val DubIce = Color(0xFF93C5FD)
private val AiringEmerald = Color(0xFF4ADE80)

@Composable
internal fun HeroEyebrowPill(
    label: String,
    isAiring: Boolean,
    hazeState: HazeState?,
) {
    val borderColor = if (isAiring) AiringEmerald.copy(alpha = 0.38f) else Color.White.copy(alpha = 0.16f)
    val dotColor = if (isAiring) AiringEmerald else AnimaColors.PrimaryAccent.copy(alpha = 0.85f)
    val dotSize = if (isAiring) 6.dp else 4.5.dp
    val textColor = if (isAiring) AiringEmerald else AnimaColors.TextPrimary.copy(alpha = 0.92f)

    Row(
        modifier = Modifier
            .animaGlassSurface(
                shape = CircleShape,
                hazeState = hazeState,
                hazeFactory = ChipGlassHazeFactory,
                borderWidth = 0.75.dp,
                borderColor = borderColor,
            )
            .padding(horizontal = 11.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(modifier = Modifier.size(dotSize).clip(CircleShape).background(dotColor))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = if (isAiring) 1.0.sp else 1.1.sp,
            ),
            color = textColor,
            maxLines = 1,
        )
    }
}

@Composable
internal fun HeroMetaLine(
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
        if (scoreText != null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                Icon(painter = painterResource(AnimaIcons.Star), contentDescription = null, tint = StarGold, modifier = Modifier.size(12.dp))
                Text(
                    text = scoreText,
                    style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.5.sp, fontWeight = FontWeight.Bold),
                    color = AnimaColors.TextPrimary,
                )
            }
            MetaDot()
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
            if (format != AnimeFormat.UNKNOWN) MetaDot()
            HeroMetaText(year.toString())
        }

        if (episodeCount != null && episodeCount > 1 && format != AnimeFormat.MOVIE) {
            MetaDot()
            HeroMetaText("$episodeCount Eps")
        }

        if (genre != null) {
            MetaDot()
            HeroMetaText(genre, modifier = Modifier.weight(1f, fill = false))
        }

        MetaDot()
        Box(
            modifier = Modifier
                .animaGlassSurface(shape = CircleShape, hazeState = hazeState, hazeFactory = ChipGlassHazeFactory, borderWidth = 0.7.dp)
                .padding(horizontal = 7.dp, vertical = 2.dp),
        ) {
            Text(
                text = if (hasDub) "SUB · DUB" else "SUB",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.4.sp),
                color = if (hasDub) DubIce else AnimaColors.TextSecondary,
                maxLines = 1,
            )
        }
    }
}

@Composable
internal fun HeroActionBar(
    isSaved: Boolean,
    resumeItem: ContinueWatchingItem?,
    hazeState: HazeState,
    onWatchClick: () -> Unit,
    onToggleLibrary: () -> Unit,
    onDetailsClick: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().widthIn(max = 420.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Button(
            onClick = onWatchClick,
            shape = CircleShape,
            colors = ButtonDefaults.buttonColors(containerColor = AnimaColors.PrimaryAccent, contentColor = AnimaColors.OnPrimary),
            contentPadding = PaddingValues(horizontal = 18.dp),
            modifier = Modifier.weight(1f).height(48.dp),
        ) {
            Icon(painter = painterResource(AnimaIcons.Play), contentDescription = null, tint = AnimaColors.OnPrimary, modifier = Modifier.size(14.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = when {
                    resumeItem?.isUpNext == true -> "Next · Ep ${resumeItem.targetEpisodeNumber}"
                    resumeItem != null -> "Resume Ep ${resumeItem.targetEpisodeNumber}"
                    else -> "Watch Now"
                },
                style = MaterialTheme.typography.labelLarge.copy(fontSize = 14.sp, fontWeight = FontWeight.Bold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Row(
            modifier = Modifier
                .height(48.dp)
                .animaGlassSurface(
                    shape = CircleShape,
                    hazeState = hazeState,
                    hazeFactory = HeroGlassHazeFactory,
                    borderWidth = 0.8.dp,
                    borderColor = if (isSaved) AnimaColors.PrimaryAccent.copy(alpha = 0.45f) else Color.White.copy(alpha = 0.22f),
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier.width(52.dp).fillMaxHeight().clickable(onClick = onToggleLibrary),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(if (isSaved) AnimaIcons.Check else AnimaIcons.Add),
                    contentDescription = if (isSaved) "Remove from My List" else "Add to My List",
                    tint = if (isSaved) AnimaColors.PrimaryAccent else AnimaColors.TextPrimary,
                    modifier = Modifier.size(18.dp),
                )
            }
            Box(modifier = Modifier.width(0.75.dp).height(18.dp).background(Color.White.copy(alpha = 0.20f)))
            Box(
                modifier = Modifier.width(52.dp).fillMaxHeight().clickable(onClick = onDetailsClick),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(AnimaIcons.Info),
                    contentDescription = "Details",
                    tint = AnimaColors.TextPrimary,
                    modifier = Modifier.size(19.dp),
                )
            }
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
        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp, fontWeight = FontWeight.Medium),
        color = AnimaColors.TextSecondary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}
