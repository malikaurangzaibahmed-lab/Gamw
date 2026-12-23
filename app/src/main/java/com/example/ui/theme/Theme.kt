package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val AtlasDarkColorScheme = darkColorScheme(
    primary = HorizonAmber,
    onPrimary = ObsidianBg,
    primaryContainer = HorizonAmberDeep,
    onPrimaryContainer = TextPrimary,
    secondary = AeroCyan,
    onSecondary = ObsidianBg,
    secondaryContainer = ObsidianSurface,
    onSecondaryContainer = AeroCyanBright,
    tertiary = SolarGold,
    onTertiary = ObsidianBg,
    background = ObsidianBg,
    onBackground = TextPrimary,
    surface = ObsidianSurface,
    onSurface = TextPrimary,
    surfaceVariant = ObsidianGlass,
    onSurfaceVariant = TextSecondary,
    error = SignalCrimson,
    onError = TextPrimary,
    outline = HairlineLight
)

val AtlasShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun AtlasHorizonTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = AtlasDarkColorScheme,
        typography = Typography,
        shapes = AtlasShapes,
        content = content
    )
}
