package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val ColorOverlayBorder = ObsidianBorder.copy(alpha = 0.55f)

private val JarvisColorScheme = darkColorScheme(
    primary = CyanPrimary,
    onPrimary = ObsidianDeep,
    primaryContainer = CyanContainer,
    onPrimaryContainer = CyanBright,
    secondary = CobaltSecondary,
    onSecondary = ObsidianDeep,
    secondaryContainer = CobaltContainer,
    onSecondaryContainer = HudTextPrimary,
    tertiary = IndigoTertiary,
    onTertiary = ObsidianDeep,
    tertiaryContainer = IndigoContainer,
    onTertiaryContainer = HudTextPrimary,
    background = ObsidianDeep,
    onBackground = HudTextPrimary,
    surface = ObsidianSurface,
    onSurface = HudTextPrimary,
    surfaceVariant = ObsidianSurfaceElevated,
    onSurfaceVariant = HudTextSecondary,
    surfaceContainerLowest = ObsidianDeep,
    surfaceContainerLow = ObsidianSurface,
    surfaceContainer = ObsidianSurfaceElevated,
    surfaceContainerHigh = ObsidianSurfaceHigh,
    outline = ObsidianBorder,
    outlineVariant = ColorOverlayBorder,
    error = CrimsonDanger,
    onError = HudTextPrimary,
    errorContainer = CrimsonContainer,
    onErrorContainer = HudTextPrimary
)

val JarvisShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun JarvisTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = JarvisColorScheme,
        typography = Typography,
        shapes = JarvisShapes,
        content = content
    )
}
