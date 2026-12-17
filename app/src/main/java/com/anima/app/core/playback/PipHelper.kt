package com.anima.app.core.playback

import android.app.PictureInPictureParams
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.os.Build
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.core.util.Consumer

/**
 * Locked PiP contract for `MainActivity` and `PlayerScreen`.
 */
object PipHelper {

    fun isPipSupported(context: Context): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)

    fun enterPip(
        activity: ComponentActivity,
        aspectRatioFloat: Float = 16f / 9f,
    ): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || !isPipSupported(activity)) return false
        val params = buildPipParams(aspectRatioFloat = aspectRatioFloat, autoEnter = false)
            ?: return false
        return runCatching {
            activity.enterPictureInPictureMode(params)
            true
        }.getOrDefault(false)
    }

    fun updatePipParams(
        activity: ComponentActivity,
        aspectRatioFloat: Float = 16f / 9f,
        autoEnter: Boolean = false,
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || !isPipSupported(activity)) return
        val params = buildPipParams(aspectRatioFloat = aspectRatioFloat, autoEnter = autoEnter)
            ?: return
        runCatching {
            activity.setPictureInPictureParams(params)
        }
    }

    fun observePipMode(
        activity: ComponentActivity,
        onPipChanged: (Boolean) -> Unit,
    ): () -> Unit {
        val listener = Consumer<androidx.core.app.PictureInPictureModeChangedInfo> { info ->
            onPipChanged(info.isInPictureInPictureMode)
        }
        activity.addOnPictureInPictureModeChangedListener(listener)
        onPipChanged(activity.isInPictureInPictureMode)
        return {
            activity.removeOnPictureInPictureModeChangedListener(listener)
        }
    }

    private fun buildPipParams(
        aspectRatioFloat: Float,
        autoEnter: Boolean,
    ): PictureInPictureParams? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return null
        val clampedRatio = aspectRatioFloat.coerceIn(0.45f, 2.39f)
        val num = (clampedRatio * 1000f).toInt().coerceAtLeast(450)
        val builder = PictureInPictureParams.Builder()
            .setAspectRatio(Rational(num, 1000))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setAutoEnterEnabled(autoEnter)
            builder.setSeamlessResizeEnabled(true)
        }
        return builder.build()
    }
}

tailrec fun Context.findComponentActivity(): ComponentActivity? = when (this) {
    is ComponentActivity -> this
    is ContextWrapper -> baseContext.findComponentActivity()
    else -> null
}
