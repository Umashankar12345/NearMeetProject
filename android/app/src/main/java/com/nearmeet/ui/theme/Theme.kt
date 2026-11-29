package com.nearmeet.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColorScheme = lightColorScheme(
    primary = ElectricIndigoDark,
    onPrimary = Color.White,
    primaryContainer = ElectricIndigo,
    onPrimaryContainer = Color.White,
    secondary = CoralSunsetDark,
    onSecondary = Color.White,
    secondaryContainer = CoralSunset,
    onSecondaryContainer = Color.White,
    tertiary = AmberGoldDark,
    onTertiary = Color.White,
    tertiaryContainer = AmberGold,
    onTertiaryContainer = Color.White,
    background = SurfaceLight,
    onBackground = OnSurfaceLight,
    surface = SurfaceLight,
    onSurface = OnSurfaceLight,
    surfaceVariant = SurfaceContainerHighLight,
    onSurfaceVariant = OnSurfaceVariantLight,
    outline = OutlineLight,
    outlineVariant = OutlineVariantLight
)

private val DarkColorScheme = darkColorScheme(
    primary = ElectricIndigo,
    onPrimary = Color.White,
    primaryContainer = ElectricIndigo,
    onPrimaryContainer = Color.White,
    secondary = CoralSunset,
    onSecondary = Color.White,
    secondaryContainer = CoralSunsetDark,
    onSecondaryContainer = Color.White,
    tertiary = AmberGold,
    onTertiary = Color.White,
    tertiaryContainer = AmberGoldDark,
    onTertiaryContainer = Color.White,
    background = SurfaceDark,
    onBackground = OnSurfaceDark,
    surface = SurfaceDark,
    onSurface = OnSurfaceDark,
    surfaceVariant = SurfaceContainerDark,
    onSurfaceVariant = OnSurfaceVariantDark,
    outline = OutlineDark,
    outlineVariant = OutlineVariantDark
)

@Composable
fun NearMeetTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        shapes = Shapes,
        content = content
    )
}
