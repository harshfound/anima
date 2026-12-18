package com.anima.app.core.subtitle

import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.text.Cue
import androidx.media3.common.util.UnstableApi
import com.anima.app.core.model.SubtitleStyleConfig

/**
 * Transparent-by-default Compose overlay for `.vtt` / `.srt` cues (and libass fallback).
 * Applies curated font, anime color preset, stroke outline, optional shadow, optional box
 * opacity (`0%` default), scale, and bottom margin + dynamic controls clearance.
 */
@OptIn(UnstableApi::class)
@Composable
fun SubtitleOverlay(
    cues: List<Cue>,
    modifier: Modifier = Modifier,
    fontSizeSp: Float = 17f,
    styleConfig: SubtitleStyleConfig = SubtitleStyleConfig(),
    minBottomClearanceDp: Int = 0,
) {
    val lines = cues
        .mapNotNull { it.text?.toString()?.trim() }
        .filter { it.isNotEmpty() }

    if (lines.isEmpty()) return

    val scaledSp = (fontSizeSp * styleConfig.fontScale).coerceIn(10f, 44f)
    val lineHeightSp = (scaledSp * 1.28f).sp
    val fontFamily = SubtitleFontResources.fontFamilyFor(styleConfig.font)
    val fontWeight = SubtitleFontResources.fontWeightFor(styleConfig.font)
    val textColor = SubtitleFontResources.composeColorFor(styleConfig.color)
    val strokePx = (styleConfig.outlineWidthPx * 2.3f).coerceIn(0f, 10f)
    val shadow = if (styleConfig.dropShadowEnabled) {
        Shadow(
            color = Color(0xD8000000),
            offset = Offset(0f, 1.5f),
            blurRadius = 6f,
        )
    } else {
        null
    }
    val effectiveBottomDp = maxOf(styleConfig.bottomMarginDp.coerceIn(8, 64), minBottomClearanceDp)
    val bgAlpha = styleConfig.backgroundOpacity.coerceIn(0f, 0.75f)

    val strokeStyle = TextStyle(
        fontFamily = fontFamily,
        fontWeight = fontWeight,
        color = Color(0xEB000000),
        drawStyle = Stroke(width = strokePx, join = StrokeJoin.Round),
    )
    val fillStyle = TextStyle(
        fontFamily = fontFamily,
        fontWeight = fontWeight,
        color = textColor,
        shadow = shadow,
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(
                start = 24.dp,
                end = 24.dp,
                top = 16.dp,
                bottom = effectiveBottomDp.dp,
            ),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            modifier = if (bgAlpha > 0.01f) {
                Modifier
                    .background(Color.Black.copy(alpha = bgAlpha), RoundedCornerShape(6.dp))
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            } else {
                Modifier
            },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            lines.forEach { text ->
                Box(contentAlignment = Alignment.Center) {
                    if (strokePx > 0.1f) {
                        Text(
                            text = text,
                            fontSize = scaledSp.sp,
                            lineHeight = lineHeightSp,
                            textAlign = TextAlign.Center,
                            style = strokeStyle,
                        )
                    }
                    Text(
                        text = text,
                        fontSize = scaledSp.sp,
                        lineHeight = lineHeightSp,
                        textAlign = TextAlign.Center,
                        style = fillStyle,
                    )
                }
            }
        }
    }
}
