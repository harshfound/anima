package com.anima.app.core.designsystem.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.anima.app.core.designsystem.theme.AnimaColors
import com.anima.app.core.designsystem.theme.animaPressScale

enum class PillTone {
    Neutral,
    Selected,
    Airing,
    Filler,
    Error,
}

@Composable
fun MonochromePill(
    text: String,
    modifier: Modifier = Modifier,
    tone: PillTone = PillTone.Neutral,
    leadingIcon: Painter? = null,
    fontFeatureSettings: String? = null,
    onClick: (() -> Unit)? = null,
) {
    val shape = RoundedCornerShape(999.dp)
    val targetBg: Color
    val targetText: Color
    val targetBorder: Color

    when (tone) {
        PillTone.Neutral -> {
            targetBg = AnimaColors.SurfaceHigh
            targetText = AnimaColors.TextSecondary
            targetBorder = AnimaColors.HairlineBorder
        }
        PillTone.Selected -> {
            targetBg = AnimaColors.PrimaryAccent
            targetText = AnimaColors.OnPrimary
            targetBorder = Color.Transparent
        }
        PillTone.Airing -> {
            targetBg = AnimaColors.SemanticAiring.copy(alpha = 0.14f)
            targetText = AnimaColors.SemanticAiring
            targetBorder = AnimaColors.SemanticAiring.copy(alpha = 0.28f)
        }
        PillTone.Filler -> {
            targetBg = AnimaColors.SemanticFiller.copy(alpha = 0.14f)
            targetText = AnimaColors.SemanticFiller
            targetBorder = AnimaColors.SemanticFiller.copy(alpha = 0.28f)
        }
        PillTone.Error -> {
            targetBg = AnimaColors.SemanticError.copy(alpha = 0.14f)
            targetText = AnimaColors.SemanticError
            targetBorder = AnimaColors.SemanticError.copy(alpha = 0.28f)
        }
    }

    val bgColor by animateColorAsState(targetBg, tween(160), label = "pill_bg")
    val textColor by animateColorAsState(targetText, tween(160), label = "pill_text")

    val baseModifier = if (onClick != null) {
        modifier.animaPressScale(pressedScale = 0.96f, onClick = onClick)
    } else {
        modifier
    }

    Row(
        modifier = baseModifier
            .clip(shape)
            .background(bgColor)
            .then(
                if (targetBorder != Color.Transparent) {
                    Modifier.border(width = 1.dp, color = targetBorder, shape = shape)
                } else {
                    Modifier
                },
            )
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        if (leadingIcon != null) {
            Icon(
                painter = leadingIcon,
                contentDescription = null,
                tint = textColor,
                modifier = Modifier.size(12.dp),
            )
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = if (tone == PillTone.Selected) FontWeight.SemiBold else FontWeight.Medium,
                fontFeatureSettings = fontFeatureSettings,
            ),
            color = textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
