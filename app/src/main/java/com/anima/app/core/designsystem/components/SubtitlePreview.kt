package com.anima.app.core.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anima.app.core.designsystem.theme.AnimaColors
import com.anima.app.core.model.SubtitleStyleConfig
import com.anima.app.core.subtitle.SubtitleFontResources

private val PreviewLightDayTop = Color(0xFFD6E2EE)
private val PreviewLightDayBottom = Color(0xFF8FA1B5)
private val PreviewDarkNightTop = Color(0xFF14161D)
private val PreviewDarkNightBottom = Color(0xFF0A0B0E)
private val PreviewOutlineColor = Color(0xEB000000)
private val PreviewShadowColor = Color(0xD8000000)

@Composable
internal fun DualToneSubtitlePreview(
    style: SubtitleStyleConfig,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val previewSp = (16f * style.fontScale).coerceIn(11f, 26f)
    val fontFamily = SubtitleFontResources.fontFamilyFor(style.font)
    val fontWeight = SubtitleFontResources.fontWeightFor(style.font)
    val textColor = SubtitleFontResources.composeColorFor(style.color)
    val strokePx = (style.outlineWidthPx * 2.3f).coerceIn(0f, 10f)
    val bgAlpha = style.backgroundOpacity.coerceIn(0f, 0.75f)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(if (compact) 84.dp else 98.dp)
            .clip(RoundedCornerShape(12.dp))
            .border(0.75.dp, AnimaColors.HairlineBorder, RoundedCornerShape(12.dp)),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Row(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(Brush.verticalGradient(listOf(PreviewLightDayTop, PreviewLightDayBottom))),
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(Brush.verticalGradient(listOf(PreviewDarkNightTop, PreviewDarkNightBottom))),
            )
        }

        val sampleBottomPad = (style.bottomMarginDp / 4f).coerceIn(6f, 16f).dp
        Box(
            modifier = Modifier
                .padding(horizontal = 14.dp, vertical = sampleBottomPad)
                .then(
                    if (bgAlpha > 0.01f) {
                        Modifier
                            .background(Color.Black.copy(alpha = bgAlpha), RoundedCornerShape(6.dp))
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    } else {
                        Modifier
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (strokePx > 0.1f) {
                Text(
                    text = "I won't turn back now!",
                    fontSize = previewSp.sp,
                    textAlign = TextAlign.Center,
                    style = TextStyle(
                        fontFamily = fontFamily,
                        fontWeight = fontWeight,
                        color = PreviewOutlineColor,
                        drawStyle = Stroke(width = strokePx, join = StrokeJoin.Round),
                    ),
                )
            }
            Text(
                text = "I won't turn back now!",
                fontSize = previewSp.sp,
                textAlign = TextAlign.Center,
                style = TextStyle(
                    fontFamily = fontFamily,
                    fontWeight = fontWeight,
                    color = textColor,
                    shadow = if (style.dropShadowEnabled) {
                        Shadow(
                            color = PreviewShadowColor,
                            offset = Offset(0f, 1.5f),
                            blurRadius = 6f,
                        )
                    } else {
                        null
                    },
                ),
            )
        }
    }
}
