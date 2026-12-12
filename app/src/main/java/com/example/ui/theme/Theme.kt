package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val LazybonesDarkScheme = darkColorScheme(
    primary = ElectricCyan,
    onPrimary = ObsidianBg,
    primaryContainer = Color(0xFF003B45),
    onPrimaryContainer = ElectricCyan,
    secondary = WarmAmber,
    onSecondary = ObsidianBg,
    secondaryContainer = Color(0xFF3E2C00),
    onSecondaryContainer = WarmAmber,
    tertiary = EmeraldOk,
    onTertiary = ObsidianBg,
    background = ObsidianBg,
    onBackground = TextPrimary,
    surface = GraphiteSurface,
    onSurface = TextPrimary,
    surfaceVariant = CarbonElevated,
    onSurfaceVariant = TextSecondary,
    surfaceContainerHigh = SlateCard,
    outline = SteelBorder,
    error = CoralRed,
    onError = Color.White
)

private val LazybonesLightScheme = lightColorScheme(
    primary = Color(0xFF007B8C),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD0F4FA),
    onPrimaryContainer = Color(0xFF00363E),
    secondary = Color(0xFFC77C00),
    onSecondary = Color.White,
    tertiary = Color(0xFF008744),
    background = LightBg,
    onBackground = LightTextPrimary,
    surface = LightSurface,
    onSurface = LightTextPrimary,
    surfaceVariant = LightCard,
    onSurfaceVariant = LightTextSecondary,
    surfaceContainerHigh = LightCard,
    outline = Color(0xFFC8D2E0),
    error = Color(0xFFD32F2F),
    onError = Color.White
)

private val LazybonesShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun LazybonesTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) LazybonesDarkScheme else LazybonesLightScheme
    MaterialTheme(
        colorScheme = colorScheme,
        typography = LazybonesTypography,
        shapes = LazybonesShapes,
        content = content
    )
}
