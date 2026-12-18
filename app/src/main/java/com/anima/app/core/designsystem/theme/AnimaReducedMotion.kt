package com.anima.app.core.designsystem.theme

import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

/**
 * True when the user has turned system animations off (animator duration
 * scale = 0, the Android "remove animations" accessibility setting).
 *
 * Features must honour this: no auto-rotating hero, no parallax, no
 * shimmer sweep, no jelly/spring overshoot, and transition durations
 * collapse to [AnimaMotionTokens.reducedDuration]. Checked once per
 * composition entry; the setting cannot change while the app is foregrounded
 * in any way the user would expect to apply live.
 */
@Composable
fun rememberReducedMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            ) == 0f
        }.getOrDefault(false)
    }
}
