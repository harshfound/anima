package com.anima.app.core.designsystem.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.Image as CoilImage
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import coil3.compose.LocalPlatformContext
import coil3.compose.rememberAsyncImagePainter
import coil3.compose.rememberConstraintsSizeResolver
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.request.allowRgb565
import coil3.request.crossfade
import coil3.size.Precision
import coil3.size.Size
import com.anima.app.core.designsystem.theme.AnimaColors

@Composable
fun AnimaAsyncImage(
    url: String?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    alignment: Alignment = Alignment.Center,
    placeholderColor: Color = AnimaColors.SurfaceLow,
    exactSize: Boolean = false,
    allowRgb565: Boolean = true,
    allowHardware: Boolean = true,
    enableCrossfade: Boolean = false,
    onImageSuccess: ((CoilImage) -> Unit)? = null,
    onImageError: (() -> Unit)? = null,
) {
    val context = LocalPlatformContext.current
    val sizeResolver = rememberConstraintsSizeResolver()
    val request = remember(context, url, exactSize, sizeResolver, allowRgb565, allowHardware, enableCrossfade) {
        ImageRequest.Builder(context)
            .data(url)
            .size(sizeResolver)
            .precision(if (exactSize) Precision.EXACT else Precision.INEXACT)
            .allowHardware(allowHardware)
            .allowRgb565(allowRgb565)
            .apply {
                if (enableCrossfade) crossfade(160) else crossfade(false)
            }
            .build()
    }

    AsyncImage(
        model = request,
        contentDescription = contentDescription,
        contentScale = contentScale,
        alignment = alignment,
        onSuccess = onImageSuccess?.let { callback -> { state -> callback(state.result.image) } },
        onError = onImageError?.let { callback -> { _ -> callback() } },
        modifier = modifier
            .then(sizeResolver)
            .background(placeholderColor),
    )
}

/**
 * Renders transparent title artwork when available without flashing fallback text behind the logo
 * while Coil resolves from cache or network, and renders crisp shadowed editorial typography if absent.
 */
@Composable
fun AnimaTitleLogo(
    logoUrl: String?,
    fallbackTitle: String,
    modifier: Modifier = Modifier,
    maxHeight: Dp = 64.dp,
    maxWidthFraction: Float = 0.84f,
    alignment: Alignment = Alignment.BottomStart,
    textStyle: TextStyle = MaterialTheme.typography.displaySmall,
    maxLines: Int = 2,
) {
    val normalizedLogo = logoUrl?.takeIf { it.isNotBlank() }
    val textAlign = if (alignment == Alignment.BottomCenter || alignment == Alignment.Center) {
        TextAlign.Center
    } else {
        TextAlign.Start
    }
    val editorialTextStyle = remember(textStyle) {
        textStyle.copy(
            shadow = Shadow(
                color = Color.Black.copy(alpha = 0.72f),
                offset = Offset(0f, 3f),
                blurRadius = 12f,
            ),
        )
    }

    if (normalizedLogo != null) {
        val context = LocalPlatformContext.current
        val request = remember(context, normalizedLogo) {
            ImageRequest.Builder(context)
                .data(normalizedLogo)
                .size(Size(800, 360))
                .precision(Precision.INEXACT)
                .allowHardware(true)
                .crossfade(false)
                .build()
        }
        val painter = rememberAsyncImagePainter(model = request)
        val painterState = painter.state.collectAsStateWithLifecycle().value
        val logoAlpha by animateFloatAsState(
            targetValue = if (painterState is AsyncImagePainter.State.Success) 1f else 0f,
            animationSpec = tween(durationMillis = 220),
            label = "anima_logo_reveal",
        )

        Box(
            modifier = modifier.fillMaxWidth(),
            contentAlignment = alignment,
        ) {
            when (painterState) {
                is AsyncImagePainter.State.Error -> {
                    Text(
                        text = fallbackTitle,
                        style = editorialTextStyle,
                        color = AnimaColors.TextPrimary,
                        textAlign = textAlign,
                        maxLines = maxLines,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.align(alignment),
                    )
                }
                is AsyncImagePainter.State.Success -> {
                    Image(
                        painter = painter,
                        contentDescription = fallbackTitle,
                        contentScale = ContentScale.Fit,
                        alignment = alignment,
                        modifier = Modifier
                            .align(alignment)
                            .fillMaxWidth(maxWidthFraction)
                            .height(maxHeight)
                            .graphicsLayer { alpha = logoAlpha },
                    )
                }
                else -> {
                    Box(
                        modifier = Modifier
                            .align(alignment)
                            .fillMaxWidth(maxWidthFraction)
                            .height(maxHeight),
                    )
                }
            }
        }
    } else {
        Text(
            text = fallbackTitle,
            style = editorialTextStyle,
            color = AnimaColors.TextPrimary,
            textAlign = textAlign,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
            modifier = modifier,
        )
    }
}
