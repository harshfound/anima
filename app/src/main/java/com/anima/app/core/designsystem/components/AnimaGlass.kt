package com.anima.app.core.designsystem.components

import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.Shader
import android.os.Build
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.anima.app.core.designsystem.theme.AnimaColors
import dev.chrisbanes.haze.HazeEffectDrawScope
import dev.chrisbanes.haze.HazeEffectFactory
import dev.chrisbanes.haze.HazeEffectRenderer
import dev.chrisbanes.haze.HazeEffectRuntimeDrawScope
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.withGraphicsLayer

internal object HeroGlassHazeFactory : HazeEffectFactory<Color> {
    override fun createRenderer(): HazeEffectRenderer<Color> = AnimaGlassHazeRenderer(22.dp)
}

internal object ChipGlassHazeFactory : HazeEffectFactory<Color> {
    override fun createRenderer(): HazeEffectRenderer<Color> = AnimaGlassHazeRenderer(16.dp)
}

private class AnimaGlassHazeRenderer(
    private val blurRadius: Dp,
) : HazeEffectRenderer<Color> {
    override fun HazeEffectDrawScope.draw(style: Color) {
        val runtimeScope = this as? HazeEffectRuntimeDrawScope
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            runtimeScope != null &&
            runtimeScope.hasDrawableInput
        ) {
            val radiusPx = blurRadius.toPx()
            runtimeScope.withGraphicsLayer { layer ->
                layer.clip = true
                layer.renderEffect = AndroidRenderEffect
                    .createBlurEffect(radiusPx, radiusPx, Shader.TileMode.CLAMP)
                    .asComposeRenderEffect()
                layer.record {
                    with(runtimeScope) {
                        this@record.drawInput()
                    }
                }
                drawLayer(layer)
            }
            if (style.alpha > 0f) {
                drawRect(style)
            }
        } else {
            drawInput()
            if (style.alpha > 0f) {
                drawRect(style)
            }
        }
    }
}

internal val AnimaGlassTint = Color(0xFF16161A).copy(alpha = 0.56f)
internal val AnimaGlassFallbackTint = Color(0xFF222228).copy(alpha = 0.82f)
internal val AnimaGlassFrostOverlay = Color.White.copy(alpha = 0.10f)
internal val AnimaGlassBorderColor = Color.White.copy(alpha = 0.20f)

/**
 * Applies a clean, velvety smoked-frosted glass surface backed by Haze blur when [hazeState]
 * is provided, with a uniform hairline border and subtle frost overlay (no glossy bevels).
 */
internal fun Modifier.animaGlassSurface(
    shape: Shape,
    hazeState: HazeState?,
    hazeFactory: HazeEffectFactory<Color> = ChipGlassHazeFactory,
    tintColor: Color = AnimaGlassTint,
    frostColor: Color = AnimaGlassFrostOverlay,
    borderWidth: Dp = 0.75.dp,
    borderColor: Color = AnimaGlassBorderColor,
): Modifier = this
    .clip(shape)
    .then(
        if (hazeState != null) {
            Modifier.hazeEffect(
                factory = hazeFactory,
                input = HazeInput.Sources(state = hazeState),
                style = tintColor,
            )
        } else {
            Modifier.background(AnimaGlassFallbackTint)
        },
    )
    .background(frostColor)
    .border(width = borderWidth, color = borderColor, shape = shape)

@Composable
internal fun AnimaGlassIconButton(
    @DrawableRes iconRes: Int,
    contentDescription: String,
    active: Boolean = false,
    size: Dp = 40.dp,
    iconSize: Dp = 18.dp,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(
                if (active) AnimaColors.PrimaryAccent.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.08f),
            )
            .border(
                width = 0.65.dp,
                color = if (active) AnimaColors.PrimaryAccent.copy(alpha = 0.65f) else AnimaGlassBorderColor,
                shape = CircleShape,
            )
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = contentDescription,
            tint = if (active) AnimaColors.PrimaryAccent else AnimaColors.TextPrimary,
            modifier = Modifier.size(iconSize),
        )
    }
}
