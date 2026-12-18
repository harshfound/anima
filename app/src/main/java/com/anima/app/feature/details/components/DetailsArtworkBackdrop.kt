package com.anima.app.feature.details.components

import android.graphics.Bitmap
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.core.graphics.toColorInt
import coil3.Image as CoilImage
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.size.Precision
import coil3.toBitmap
import com.anima.app.core.common.suspendRunCatching
import com.anima.app.core.datastore.DetailsBackgroundMode
import com.anima.app.core.designsystem.theme.AnimaColors
import com.kmpalette.rememberDominantColorState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val DefaultCinemaTint = Color(0xFF141824)

private val backdropBitmapCache = object : LinkedHashMap<String, ImageBitmap>(12, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ImageBitmap>): Boolean = size > 10
}

private val sampleBitmapCache = object : LinkedHashMap<String, ImageBitmap>(12, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ImageBitmap>): Boolean = size > 12
}

private val CinematicBackdropScrim = Brush.verticalGradient(
    0f to Color.Black.copy(alpha = 0.42f),
    0.50f to Color.Black.copy(alpha = 0.60f),
    1f to Color.Black.copy(alpha = 0.78f),
)

internal fun blendDominantBackdropTint(dominantColor: Color, accentHex: String?): Color {
    val hasValidSample = dominantColor != Color.Unspecified &&
        dominantColor != AnimaColors.Background &&
        dominantColor.luminance() > 0.015f
    val source = if (hasValidSample) dominantColor else parseAccentHex(accentHex) ?: DefaultCinemaTint
    val clamped = if (source.luminance() > 0.35f) lerp(source, Color.Black, 0.35f) else source
    return lerp(AnimaColors.Background, clamped, 0.44f)
}

private fun parseAccentHex(raw: String?): Color? {
    val clean = raw?.trim()?.takeIf { it.startsWith("#") && (it.length == 7 || it.length == 9) } ?: return null
    return runCatching { Color(clean.toColorInt()) }.getOrNull()
}

@Composable
internal fun rememberDetailsArtworkBackdrop(imageUrl: String?, enabled: Boolean = true): ImageBitmap? {
    val context = LocalContext.current
    var image by remember(imageUrl) { mutableStateOf(backdropBitmapCache[imageUrl]) }

    LaunchedEffect(imageUrl, enabled, context) {
        if (!enabled || imageUrl.isNullOrBlank() || image != null) return@LaunchedEffect
        val req = ImageRequest.Builder(context)
            .data(imageUrl)
            .size(128)
            .precision(Precision.EXACT)
            .allowHardware(false)
            .build()
        val result = suspendRunCatching { SingletonImageLoader.get(context).execute(req) as? SuccessResult }
            .getOrNull() ?: return@LaunchedEffect
        val blurred = withContext(Dispatchers.Default) {
            suspendRunCatching { createBlurredBackdropBitmap(result.image) }.getOrNull()
        } ?: return@LaunchedEffect
        synchronized(backdropBitmapCache) { backdropBitmapCache[imageUrl] = blurred }
        image = blurred
    }
    return image
}

@Composable
internal fun rememberDominantBackdropColor(
    imageUrl: String?,
    accentHex: String?,
    enabled: Boolean = true,
): Color {
    val context = LocalContext.current
    var sampleBitmap by remember(imageUrl) { mutableStateOf(sampleBitmapCache[imageUrl]) }
    val dominantColorState = rememberDominantColorState(defaultColor = AnimaColors.Background)

    LaunchedEffect(imageUrl, enabled, context) {
        if (!enabled || imageUrl.isNullOrBlank() || sampleBitmap != null) return@LaunchedEffect
        val req = ImageRequest.Builder(context)
            .data(imageUrl)
            .size(96)
            .allowHardware(false)
            .build()
        val result = suspendRunCatching { SingletonImageLoader.get(context).execute(req) as? SuccessResult }
            .getOrNull() ?: return@LaunchedEffect
        val bmp = runCatching { result.image.toBitmap().asImageBitmap() }.getOrNull() ?: return@LaunchedEffect
        synchronized(sampleBitmapCache) { sampleBitmapCache[imageUrl] = bmp }
        sampleBitmap = bmp
    }

    LaunchedEffect(enabled, sampleBitmap) {
        if (enabled) {
            sampleBitmap?.let { bmp -> dominantColorState.updateFrom(bmp) }
        }
    }

    val targetTint = if (enabled) {
        blendDominantBackdropTint(dominantColor = dominantColorState.color, accentHex = accentHex)
    } else {
        AnimaColors.Background
    }
    val animatedTint by animateColorAsState(
        targetValue = targetTint,
        animationSpec = tween(durationMillis = 320, easing = LinearOutSlowInEasing),
        label = "details_dominant_tint",
    )
    return animatedTint
}

@Composable
internal fun DetailsAmbientSurface(
    backgroundMode: DetailsBackgroundMode,
    cinematicBackdrop: ImageBitmap?,
    dominantTint: Color,
    hasArtwork: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(modifier = modifier.fillMaxSize().background(AnimaColors.Background)) {
        when (backgroundMode) {
            DetailsBackgroundMode.NORMAL -> Unit
            DetailsBackgroundMode.CINEMATIC -> if (hasArtwork) DetailsArtworkBackdrop(image = cinematicBackdrop)
            DetailsBackgroundMode.DOMINANT_COLOR -> {
                Box(
                    modifier = Modifier.fillMaxSize().background(
                        Brush.verticalGradient(
                            0.0f to dominantTint,
                            0.65f to dominantTint.copy(alpha = 0.72f),
                            1.0f to AnimaColors.Background,
                        ),
                    ),
                )
            }
        }
        content()
    }
}

@Composable
internal fun DetailsArtworkBackdrop(
    image: ImageBitmap?,
    modifier: Modifier = Modifier,
    alignment: Alignment = Alignment.Center,
) {
    Box(modifier = modifier.fillMaxSize().background(AnimaColors.Background)) {
        Crossfade(
            targetState = image,
            animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
            label = "details_cinematic_backdrop",
        ) { bitmap ->
            if (bitmap != null) {
                Image(
                    bitmap = bitmap,
                    contentDescription = null,
                    alignment = alignment,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        Box(modifier = Modifier.fillMaxSize().background(CinematicBackdropScrim))
    }
}

@Composable
internal fun CinematicHeaderBackdrop(
    image: ImageBitmap?,
    screenHeight: Dp,
    alignment: Alignment = Alignment.Center,
) {
    DetailsArtworkBackdrop(
        image = image,
        alignment = alignment,
        modifier = Modifier.wrapContentHeight(align = Alignment.Top, unbounded = true).height(screenHeight),
    )
}

internal fun Modifier.featherArtwork(
    edgeMask: (CacheDrawScope.() -> Brush)? = null,
): Modifier = graphicsLayer {
    compositingStrategy = CompositingStrategy.Offscreen
}.drawWithCache {
    val fade = Brush.verticalGradient(
        colorStops = Array(17) { index ->
            val t = index / 16f
            val progress = t * t * t * (t * (t * 6f - 15f) + 10f)
            t to Color.Black.copy(alpha = 1f - progress)
        },
        startY = size.height * 0.56f,
        endY = size.height,
    )
    val extraFade = edgeMask?.invoke(this)
    onDrawWithContent {
        drawContent()
        drawRect(fade, blendMode = BlendMode.DstIn)
        if (extraFade != null) drawRect(extraFade, blendMode = BlendMode.DstIn)
    }
}

private fun createBlurredBackdropBitmap(image: CoilImage): ImageBitmap {
    val bitmap = image.toBitmap().copy(Bitmap.Config.ARGB_8888, true)
        ?: throw IllegalStateException("Unable to copy bitmap for backdrop blur")
    val w = bitmap.width
    val h = bitmap.height
    if (w > 1 && h > 1) {
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        val scratch = IntArray(pixels.size)
        val radius = (minOf(w, h) / 12).coerceAtLeast(2)
        repeat(3) {
            blurPass(pixels, scratch, w, h, radius, horizontal = true)
            blurPass(scratch, pixels, w, h, radius, horizontal = false)
        }
        bitmap.setPixels(pixels, 0, w, 0, 0, w, h)
    }
    return bitmap.asImageBitmap()
}

private fun blurPass(
    source: IntArray,
    target: IntArray,
    width: Int,
    height: Int,
    radius: Int,
    horizontal: Boolean,
) {
    val length = if (horizontal) width else height
    val lines = if (horizontal) height else width
    val stride = if (horizontal) 1 else width
    val count = radius * 2 + 1

    repeat(lines) { line ->
        val start = if (horizontal) line * width else line
        var alpha = 0
        var red = 0
        var green = 0
        var blue = 0
        for (offset in -radius..radius) {
            val pixel = source[start + offset.coerceIn(0, length - 1) * stride]
            alpha += pixel ushr 24
            red += (pixel ushr 16) and 255
            green += (pixel ushr 8) and 255
            blue += pixel and 255
        }
        repeat(length) { pos ->
            target[start + pos * stride] = ((alpha / count) shl 24) or
                ((red / count) shl 16) or ((green / count) shl 8) or (blue / count)
            val leaving = source[start + (pos - radius).coerceAtLeast(0) * stride]
            val entering = source[start + (pos + radius + 1).coerceAtMost(length - 1) * stride]
            alpha += (entering ushr 24) - (leaving ushr 24)
            red += ((entering ushr 16) and 255) - ((leaving ushr 16) and 255)
            green += ((entering ushr 8) and 255) - ((leaving ushr 8) and 255)
            blue += (entering and 255) - (leaving and 255)
        }
    }
}
