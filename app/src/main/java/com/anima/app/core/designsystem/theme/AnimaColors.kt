package com.anima.app.core.designsystem.theme

import androidx.compose.ui.graphics.Color

/**
 * Closed alpha scale. These are the only alpha values new code may use;
 * `scripts/token_lint.py` ratchets raw alpha literals down toward this set.
 * Text must use the text colour roles below, never white-with-alpha: alpha
 * text over artwork has unknowable contrast.
 */
object AnimaAlpha {
    const val HairlineSubtle = 0.06f
    const val Hairline = 0.10f
    const val HairlineStrong = 0.18f
    const val Disabled = 0.38f
    const val ScrimLight = 0.25f
    const val Scrim = 0.65f
    const val Pill = 0.85f
    const val Opaque = 0.92f
}

/**
 * Anima colour roles: black canvas, four declared surfaces, one gold, one
 * airing green. Every role below is the single definition of its value;
 * features must reference the role, not re-declare the hex.
 *
 * Contrast (WCAG 2.x) of text roles on Background/SurfaceLow/Surface/
 * SurfaceHigh/SurfacePressed:
 * - TextPrimary #F5F7F8: >= 15.9:1 everywhere
 * - TextSecondary #A0A4A8: 8.37 / 7.53 / 6.87 / 6.19 / 5.34
 * - TextMuted #999999: 7.37 / 6.63 / 6.05 / 5.45 / 4.70 (AA pass on all)
 * The previous TextMuted (#70757A) failed AA on every raised surface.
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
    val TextMuted = Color(0xFF999999)

    val HairlineBorder = Color.White.copy(alpha = AnimaAlpha.Hairline)
    val HairlineBorderSubtle = Color.White.copy(alpha = AnimaAlpha.HairlineSubtle)
    val HairlineBorderStrong = Color.White.copy(alpha = AnimaAlpha.HairlineStrong)
    val HairlineBorderPill = Color.White.copy(alpha = AnimaAlpha.Hairline)

    val ScrimStrong = Color.Black.copy(alpha = AnimaAlpha.Scrim)
    val ScrimMid = Color.Black.copy(alpha = AnimaAlpha.ScrimLight)

    /** The one gold. Star ratings, filler markers and seek accents share it. */
    val SemanticGold = Color(0xFFF5C518)
    val SemanticStar = SemanticGold
    val SemanticFiller = SemanticGold

    /** The one airing/ok green. */
    val SemanticAiring = Color(0xFF4ADE80)

    /** Dub availability accent (single definition; was copied per feature). */
    val SemanticDub = Color(0xFF93C5FD)

    val SemanticError = Color(0xFFE06C75)

    val ShimmerBase = Color(0xFF141414)
    val ShimmerHighlight = Color(0xFF222222)
}
