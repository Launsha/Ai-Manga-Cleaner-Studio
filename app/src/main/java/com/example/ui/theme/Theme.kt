package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val MangaDarkColorScheme = darkColorScheme(
    primary = MangaPrimary,
    onPrimary = MangaOnPrimary,
    primaryContainer = MangaPrimaryContainer,
    onPrimaryContainer = MangaOnPrimaryContainer,
    secondary = MangaSecondary,
    onSecondary = MangaOnSecondary,
    secondaryContainer = MangaSecondaryContainer,
    onSecondaryContainer = MangaOnSecondaryContainer,
    background = MangaBackground,
    onBackground = MangaOnBackground,
    surface = MangaSurface,
    onSurface = MangaOnSurface,
    surfaceVariant = MangaSurfaceVariant,
    onSurfaceVariant = MangaOnSurfaceVariant,
    error = MangaError,
    onError = MangaOnError,
    errorContainer = MangaErrorContainer,
    onErrorContainer = MangaOnErrorContainer,
    outline = MangaOutline
)

private val MangaShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun MangaCleanerTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = MangaDarkColorScheme,
        typography = MangaTypography,
        shapes = MangaShapes,
        content = content
    )
}
