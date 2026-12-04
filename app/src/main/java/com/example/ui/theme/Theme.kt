package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val TeaShopColorScheme = darkColorScheme(
    primary = MilkTeaAmber,
    onPrimary = EspressoDark,
    primaryContainer = TeakWood,
    onPrimaryContainer = WarmCream,
    secondary = CounterTeal,
    onSecondary = WarmCream,
    secondaryContainer = ChalkboardGreen,
    onSecondaryContainer = WarmCream,
    tertiary = GoldenVip,
    onTertiary = EspressoDark,
    background = EspressoDark,
    onBackground = WarmCream,
    surface = SurfaceCardWarm,
    onSurface = WarmCream,
    surfaceVariant = Color(0xFF3B2419),
    onSurfaceVariant = MutedSepia,
    outline = Color(0xFF6E4B37)
)

@Composable
fun TeaShopLiveTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = TeaShopColorScheme,
        typography = AppTypography,
        content = content
    )
}
