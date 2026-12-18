package com.anima.app.feature.details.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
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
import com.anima.app.core.designsystem.components.AnimaIcons
import com.anima.app.core.designsystem.components.MetaDot
import com.anima.app.core.designsystem.theme.AnimaColors
import com.anima.app.core.designsystem.theme.animaCombinedPressScale
import com.anima.app.core.designsystem.theme.animaPressScale
import com.anima.app.core.model.AnimeFormat
import com.anima.app.core.model.AnimeMeta
import com.anima.app.core.model.AnimeStatus

private val DetailsStarGold = Color(0xFFF5C518)
private val DetailsDubIce = Color(0xFF93C5FD)

@Composable
internal fun DetailsMetaCluster(
    detail: AnimeMeta,
    activeSeasonShortLabel: String?,
    scoreText: String?,
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (detail.status == AnimeStatus.RELEASING) {
            Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(AnimaColors.SemanticAiring))
        }
        if (scoreText != null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                Icon(painter = painterResource(AnimaIcons.Star), contentDescription = null, tint = DetailsStarGold, modifier = Modifier.size(13.dp))
                Text(
                    text = scoreText,
                    style = MaterialTheme.typography.labelMedium.copy(fontSize = 13.sp, fontWeight = FontWeight.Bold),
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
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
            color = AnimaColors.TextSecondary,
        )
        if (detail.hasDub) {
            Text(
                text = "· DUB",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, fontWeight = FontWeight.Bold),
                color = DetailsDubIce,
            )
        }
    }
}

@Composable
internal fun HeroQuickActionsRow(
    isSaved: Boolean,
    savedLabel: String?,
    onLibraryClick: () -> Unit,
    onLibraryLongClick: () -> Unit,
    onMoreInfoClick: () -> Unit,
    onShareClick: () -> Unit,
    onTrailerClick: (() -> Unit)?,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.Top,
    ) {
        HeroCircleAction(
            iconRes = if (isSaved) AnimaIcons.BookmarkFilled else AnimaIcons.Bookmark,
            label = savedLabel ?: if (isSaved) "Saved" else "My List",
            active = isSaved,
            onClick = onLibraryClick,
            onLongClick = onLibraryLongClick,
            modifier = Modifier.weight(1f),
        )
        if (onTrailerClick != null) {
            HeroCircleAction(
                iconRes = AnimaIcons.Play,
                label = "Trailer",
                onClick = onTrailerClick,
                modifier = Modifier.weight(1f),
            )
        }
        HeroCircleAction(
            iconRes = AnimaIcons.Info,
            label = "Info",
            onClick = onMoreInfoClick,
            modifier = Modifier.weight(1f),
        )
        HeroCircleAction(
            iconRes = AnimaIcons.Share,
            label = "Share",
            onClick = onShareClick,
            modifier = Modifier.weight(1f),
        )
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
                        if (active) listOf(AnimaColors.PrimaryAccent.copy(alpha = 0.24f), AnimaColors.PrimaryAccent.copy(alpha = 0.14f))
                        else listOf(Color.White.copy(alpha = 0.16f), Color.White.copy(alpha = 0.08f)),
                    ),
                )
                .border(
                    width = 0.75.dp,
                    brush = Brush.verticalGradient(
                        if (active) listOf(AnimaColors.PrimaryAccent.copy(alpha = 0.70f), AnimaColors.PrimaryAccent.copy(alpha = 0.28f))
                        else listOf(Color.White.copy(alpha = 0.34f), Color.White.copy(alpha = 0.10f)),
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
