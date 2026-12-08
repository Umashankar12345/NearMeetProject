package com.nearmeet.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColorScheme = lightColorScheme(
    primary = BauhausBlack,
    onPrimary = Color.White,
    primaryContainer = BauhausYellow,
    onPrimaryContainer = BauhausBlack,
    secondary = BauhausRed,
    onSecondary = Color.White,
    secondaryContainer = BauhausRedContainer,
    onSecondaryContainer = BauhausBlack,
    tertiary = BauhausBlue,
    onTertiary = Color.White,
    tertiaryContainer = BauhausBlueContainer,
    onTertiaryContainer = BauhausBlack,
    background = SurfaceLight,
    onBackground = OnSurfaceLight,
    surface = SurfaceLight,
    onSurface = OnSurfaceLight,
    surfaceVariant = SurfaceContainerHighLight,
    onSurfaceVariant = OnSurfaceVariantLight,
    surfaceContainerLowest = SurfaceContainerLowestLight,
    surfaceContainerLow = SurfaceContainerLowLight,
    surfaceContainer = SurfaceContainerLight,
    surfaceContainerHigh = SurfaceContainerHighLight,
    surfaceContainerHighest = SurfaceContainerHighestLight,
    outline = BauhausBlack,
    outlineVariant = OutlineVariantLight,
    error = BauhausRedDark,
    onError = Color.White
)

private val DarkColorScheme = darkColorScheme(
    primary = BauhausYellow,
    onPrimary = BauhausBlack,
    primaryContainer = BauhausYellow,
    onPrimaryContainer = BauhausBlack,
    secondary = BauhausRed,
    onSecondary = Color.White,
    secondaryContainer = BauhausRedContainer,
    onSecondaryContainer = BauhausBlack,
    tertiary = Color(0xFF3B82F6),
    onTertiary = Color.White,
    tertiaryContainer = BauhausBlueContainer,
    onTertiaryContainer = BauhausBlack,
    background = SurfaceDark,
    onBackground = OnSurfaceDark,
    surface = SurfaceDark,
    onSurface = OnSurfaceDark,
    surfaceVariant = SurfaceContainerDark,
    onSurfaceVariant = OnSurfaceVariantDark,
    surfaceContainerLowest = SurfaceContainerLowestDark,
    surfaceContainerLow = SurfaceContainerLowDark,
    surfaceContainer = SurfaceContainerDark,
    surfaceContainerHigh = SurfaceContainerHighDark,
    surfaceContainerHighest = SurfaceContainerHighestDark,
    outline = BauhausPaper,
    outlineVariant = OutlineVariantDark,
    error = BauhausRed,
    onError = Color.White
)

@Composable
fun NearMeetTheme(
    darkTheme: Boolean = false,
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
