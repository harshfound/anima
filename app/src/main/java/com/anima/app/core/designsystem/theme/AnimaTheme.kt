package com.anima.app.core.designsystem.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val AnimaDarkColorScheme = darkColorScheme(
    primary = AnimaColors.PrimaryAccent,
    onPrimary = AnimaColors.OnPrimary,
    secondary = AnimaColors.Secondary,
    onSecondary = AnimaColors.OnPrimary,
    background = AnimaColors.Background,
    onBackground = AnimaColors.TextPrimary,
    surface = AnimaColors.Surface,
    onSurface = AnimaColors.TextPrimary,
    surfaceVariant = AnimaColors.SurfaceHigh,
    onSurfaceVariant = AnimaColors.TextSecondary,
    surfaceContainerLowest = AnimaColors.PlayerScrimBase,
    surfaceContainerLow = AnimaColors.SurfaceLow,
    surfaceContainer = AnimaColors.Surface,
    surfaceContainerHigh = AnimaColors.SurfaceHigh,
    surfaceContainerHighest = AnimaColors.SurfacePressed,
    outline = AnimaColors.HairlineBorder,
    outlineVariant = AnimaColors.HairlineBorderSubtle,
    error = AnimaColors.SemanticError,
    onError = AnimaColors.OnPrimary,
)

@Composable
fun AnimaTheme(
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = AnimaDarkColorScheme,
        typography = AnimaTypography,
        content = content,
    )
}
