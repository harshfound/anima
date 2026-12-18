package com.anima.app.core.designsystem.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp

/**
 * Closed radius scale (6 values). New code uses these shapes; raw
 * `RoundedCornerShape(N.dp)` outside this file is counted by
 * `scripts/token_lint.py` and must not increase.
 * Migration map for legacy values: 1/2/5/6/7 -> Xs or Sm by component,
 * 9/10/11 -> Sm or Md, 14 -> Md or Lg, 18 -> Lg.
 */
object AnimaRadius {
    val None = RoundedCornerShape(0.dp)
    val Xs = RoundedCornerShape(4.dp) // badges, micro chips
    val Sm = RoundedCornerShape(8.dp) // chips, thumbnails
    val Md = RoundedCornerShape(12.dp) // cards, rows
    val Lg = RoundedCornerShape(16.dp) // sheets, hero
    val Full = RoundedCornerShape(999.dp) // pills, buttons
}

/**
 * Closed spacing scale (4dp grid). Component heights are not spacing and
 * keep their own values; gaps/padding/margins come from here.
 * Migration map: 3/5 -> 4, 6/7 -> 8, 9/10/11 -> 12, 13/14 -> 12 or 16,
 * 18/20 -> 16 or 24.
 */
object AnimaSpacing {
    val Xxs = 2.dp // icon-text micro gap only
    val Xs = 4.dp
    val Sm = 8.dp
    val Md = 12.dp
    val Lg = 16.dp // screen margin (compact)
    val Xl = 24.dp // section gap
    val Xxl = 32.dp
    val Xxxl = 48.dp
}

/** Minimum interactive target. Visual size may be smaller; the hit area may not. */
object AnimaTargets {
    val MinTouch = 48.dp
    val PlayerControl = 56.dp
}
