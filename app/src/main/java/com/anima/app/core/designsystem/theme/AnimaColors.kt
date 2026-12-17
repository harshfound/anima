package com.anima.app.core.designsystem.theme

import androidx.compose.ui.graphics.Color

/**
 * Anima Pure OLED Monochrome Cinema palette.
 * Pitch-black `#000000` canvas for infinite OLED contrast, `#1B1B1B` surface/accent-ink,
 * and `#F5F7F8` crisp primary accents & typography.
 */
object AnimaColors {
    val Background = Color(0xFF000000)
    val PlayerScrimBase = Color(0xFF000000)

    val SurfaceLow = Color(0xFF111111)
    val Surface = Color(0xFF1B1B1B)
    val SurfaceHigh = Color(0xFF242424)
    val SurfacePressed = Color(0xFF2F2F2F)

    val NavFloatingPill = Color(0xFF121214)
    val NavDockedSurface = Color(0xFF0A0A0C)

    val PrimaryAccent = Color(0xFFF5F7F8)
    val AccentMuted = Color(0xFFD0D5D9)
    val OnPrimary = Color(0xFF1B1B1B)
    val Secondary = Color(0xFFA0A4A8)

    val TextPrimary = Color(0xFFF5F7F8)
    val TextSecondary = Color(0xFFA0A4A8)
    val TextMuted = Color(0xFF70757A)

    val HairlineBorder = Color.White.copy(alpha = 0.08f)
    val HairlineBorderSubtle = Color.White.copy(alpha = 0.05f)
    val HairlineBorderStrong = Color.White.copy(alpha = 0.16f)
    val HairlineBorderPill = Color.White.copy(alpha = 0.11f)

    val ScrimStrong = Color(0x99000000)
    val ScrimMid = Color(0x40000000)

    val SemanticAiring = Color(0xFF4ADE80)
    val SemanticFiller = Color(0xFFD4A359)
    val SemanticError = Color(0xFFE06C75)

    val ShimmerBase = Color(0xFF141414)
    val ShimmerHighlight = Color(0xFF222222)
}
