package com.anima.app.feature.details

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.core.graphics.toColorInt
import com.anima.app.core.designsystem.theme.AnimaColors

/**
 * Extracts and blends a rich atmospheric backdrop tint prioritizing the poster/backdrop's
 * sampled palette color first, falling back to [accentHex] only while sampling or when
 * the extracted color is near-black.
 */
internal fun blendDominantBackdropTint(
    dominantColor: Color,
    accentHex: String?,
): Color {
    val hasValidSample = dominantColor != Color.Unspecified &&
        dominantColor != AnimaColors.Background &&
        dominantColor.luminance() > 0.015f

    val source = when {
        hasValidSample -> dominantColor
        else -> parseAccentHex(accentHex) ?: DefaultCinemaTint
    }

    // Clamp overly bright/muddy colors into a refined deep OTT surface wash
    val clampedLuminance = if (source.luminance() > 0.35f) {
        lerp(source, Color.Black, 0.35f)
    } else {
        source
    }
    return lerp(AnimaColors.Background, clampedLuminance, 0.44f)
}

private val DefaultCinemaTint = Color(0xFF141824)

private fun parseAccentHex(raw: String?): Color? {
    val clean = raw?.trim()?.takeIf { it.startsWith("#") && (it.length == 7 || it.length == 9) } ?: return null
    return runCatching { Color(clean.toColorInt()) }.getOrNull()
}
