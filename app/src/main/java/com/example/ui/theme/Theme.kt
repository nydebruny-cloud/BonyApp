package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val TalatioDarkColorScheme = darkColorScheme(
    primary = TalatioColors.GoldPrimary,
    onPrimary = TalatioColors.Background,
    primaryContainer = TalatioColors.GoldSubtle,
    onPrimaryContainer = TalatioColors.AmberSecondary,
    secondary = TalatioColors.AmberSecondary,
    onSecondary = TalatioColors.Background,
    secondaryContainer = TalatioColors.RoyalBlueSubtle,
    onSecondaryContainer = TalatioColors.TextPrimary,
    tertiary = TalatioColors.CrimsonX,
    onTertiary = TalatioColors.TextPrimary,
    tertiaryContainer = TalatioColors.CrimsonSubtle,
    onTertiaryContainer = TalatioColors.TextPrimary,
    background = TalatioColors.Background,
    onBackground = TalatioColors.TextPrimary,
    surface = TalatioColors.Surface,
    onSurface = TalatioColors.TextPrimary,
    surfaceVariant = TalatioColors.SurfaceElevated,
    onSurfaceVariant = TalatioColors.TextMuted,
    outline = TalatioColors.SurfaceBorder,
    outlineVariant = TalatioColors.SurfaceBorder,
    error = TalatioColors.CrimsonX,
    onError = TalatioColors.TextPrimary,
    surfaceContainerLowest = TalatioColors.DeepObsidian,
    surfaceContainerLow = TalatioColors.Surface,
    surfaceContainer = TalatioColors.SurfaceElevated,
    surfaceContainerHigh = TalatioColors.SurfaceElevated,
    surfaceContainerHighest = TalatioColors.SurfaceElevated
)

val TalatioShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun TalatioTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = TalatioDarkColorScheme,
        typography = TalatioTypography,
        shapes = TalatioShapes,
        content = content
    )
}
