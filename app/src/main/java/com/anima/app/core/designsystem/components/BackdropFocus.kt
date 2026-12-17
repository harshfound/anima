package com.anima.app.core.designsystem.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import coil3.Image
import coil3.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

private const val FOCUS_SAMPLE_WIDTH = 96

/**
 * Saliency-guided crop framing for wide backdrops inside portrait hero containers.
 * Computes alignment asynchronously without ever gating image alpha visibility.
 */
@Stable
class BackdropFocusState internal constructor(
    imageKey: String?,
) {
    private var key by mutableStateOf(imageKey)
    private var profile by mutableStateOf<FloatArray?>(null)
    private var imageAspect by mutableStateOf<Float?>(null)
    internal var pendingImage by mutableStateOf<Image?>(null)
        private set

    fun reset(imageKey: String?) {
        if (key == imageKey) return
        key = imageKey
        profile = null
        imageAspect = null
        pendingImage = null
    }

    fun onImageLoaded(image: Image) {
        if (imageAspect == null && image.width > 0 && image.height > 0) {
            imageAspect = image.width.toFloat() / image.height.toFloat()
        }
        if (profile == null && pendingImage == null) {
            pendingImage = image
        }
    }

    fun focusedAlignment(fallback: Alignment = Alignment.Center): Alignment {
        val currentProfile = profile ?: return fallback
        val aspect = imageAspect ?: return fallback
        if (currentProfile.isEmpty() || aspect <= 1.05f) return fallback
        return object : Alignment {
            override fun align(
                size: IntSize,
                space: IntSize,
                layoutDirection: LayoutDirection,
            ): IntOffset {
                if (size.width <= space.width || size.width <= 0) {
                    return fallback.align(size, space, layoutDirection)
                }
                val visibleFraction = (space.width.toFloat() / size.width.toFloat()).coerceIn(0f, 1f)
                val bias = computeHorizontalBias(currentProfile, visibleFraction)
                return BiasAlignment(bias, -0.15f).align(size, space, layoutDirection)
            }
        }
    }

    internal suspend fun analyzeIfPending() {
        val image = pendingImage ?: return
        if (profile != null || image.width < 32 || image.height < 32) {
            pendingImage = null
            return
        }
        profile = withContext(Dispatchers.Default) {
            analyzeColumns(image)
        }
        pendingImage = null
    }

    private fun analyzeColumns(image: Image): FloatArray? = runCatching {
        val rawBmp = image.toBitmap()
        val srcBmp = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O &&
            rawBmp.config == android.graphics.Bitmap.Config.HARDWARE
        ) {
            rawBmp.copy(android.graphics.Bitmap.Config.ARGB_8888, false)
        } else {
            rawBmp
        }
        try {
            val srcW = srcBmp.width
            val srcH = srcBmp.height
            if (srcW < 8 || srcH < 8) return@runCatching null

            val w = min(FOCUS_SAMPLE_WIDTH, srcW).coerceAtLeast(8)
            val h = max(8, (srcH.toLong() * w / srcW).toInt())
            val scaled = android.graphics.Bitmap.createScaledBitmap(srcBmp, w, h, true)
            val pixels = IntArray(w * h)
            try {
                scaled.getPixels(pixels, 0, w, 0, 0, w, h)
            } finally {
                if (scaled !== srcBmp) scaled.recycle()
            }

            val luma = FloatArray(w * h)
            for (i in pixels.indices) {
                val p = pixels[i]
                val r = ((p shr 16) and 0xFF) / 255f
                val g = ((p shr 8) and 0xFF) / 255f
                val b = (p and 0xFF) / 255f
                luma[i] = 0.299f * r + 0.587f * g + 0.114f * b
            }

            val columns = FloatArray(w)
            for (y in 1 until h - 1) {
                val rowFraction = y.toFloat() / (h - 1)
                val rowWeight = when {
                    rowFraction > 0.78f -> 0.30f
                    rowFraction < 0.08f -> 0.45f
                    else -> 1f
                }
                for (x in 1 until w - 1) {
                    val i = y * w + x
                    val gx = (luma[i + 1] - luma[i - 1]) * 0.5f
                    val gy = (luma[i + w] - luma[i - w]) * 0.5f
                    val edge = min(1f, sqrt(gx * gx + gy * gy) * 3f)
                    columns[x] += edge * rowWeight
                }
            }
            val smoothed = FloatArray(w)
            for (x in 0 until w) {
                var sum = 0f
                var count = 0
                for (k in -2..2) {
                    val xx = x + k
                    if (xx in 0 until w) {
                        sum += columns[xx]
                        count++
                    }
                }
                smoothed[x] = sum / count
            }
            val total = smoothed.sum()
            if (total > 0f) {
                for (x in 0 until w) smoothed[x] /= total
            }
            smoothed
        } finally {
            if (srcBmp !== rawBmp) srcBmp.recycle()
        }
    }.getOrNull()

    private fun computeHorizontalBias(columns: FloatArray, visibleFraction: Float): Float {
        if (columns.isEmpty() || visibleFraction >= 0.96f) return 0f
        val window = (visibleFraction * columns.size).roundToInt().coerceIn(1, columns.size)
        val maxStart = columns.size - window
        if (maxStart <= 0) return 0f

        var sum = 0f
        for (i in 0 until window) sum += columns[i]
        var bestSum = sum
        var bestStart = 0
        for (start in 1..maxStart) {
            sum += columns[start + window - 1] - columns[start - 1]
            if (sum > bestSum) {
                bestSum = sum
                bestStart = start
            }
        }

        val centerStart = maxStart / 2
        var centerSum = 0f
        for (i in centerStart until centerStart + window) centerSum += columns[i]
        if (bestSum <= centerSum * 1.12f) return 0f

        val bias = 2f * bestStart / maxStart - 1f
        return if (abs(bias) < 0.12f) 0f else bias.coerceIn(-1f, 1f)
    }
}

@Composable
fun rememberBackdropFocusState(imageUrl: String?): BackdropFocusState {
    val state = remember { BackdropFocusState(imageUrl) }
    state.reset(imageUrl)
    LaunchedEffect(imageUrl, state.pendingImage) {
        state.analyzeIfPending()
    }
    return state
}
