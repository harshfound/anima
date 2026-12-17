package com.anima.app.navigation

import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.Shader
import android.os.Build
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeEffectDrawScope
import dev.chrisbanes.haze.HazeEffectFactory
import dev.chrisbanes.haze.HazeEffectRenderer
import dev.chrisbanes.haze.HazeEffectRuntimeDrawScope
import dev.chrisbanes.haze.withGraphicsLayer

/**
 * Monochrome frosted-glass Haze renderer for bottom navigation chrome.
 * Never attach to the video player's Media3 SurfaceView/ContentFrame.
 */
internal object MonochromeHazeFactory : HazeEffectFactory<Color> {
    override fun createRenderer(): HazeEffectRenderer<Color> = MonochromeHazeRenderer(18.dp)
}

internal object GlassHazeFactory : HazeEffectFactory<Color> {
    override fun createRenderer(): HazeEffectRenderer<Color> = MonochromeHazeRenderer(24.dp)
}

private class MonochromeHazeRenderer(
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
