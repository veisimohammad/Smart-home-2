package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

private val DarkColorScheme = darkColorScheme(
    primary = AccentTurquoise,
    onPrimary = PrimaryBackgroundDark,
    primaryContainer = SwitchHousingDark,
    onPrimaryContainer = AccentTurquoise,
    secondary = StateOnEmerald,
    onSecondary = PrimaryBackgroundDark,
    secondaryContainer = RaisedSwitchSurfaceDark,
    onSecondaryContainer = TextPrimaryDark,
    tertiary = StateWarningAmber,
    onTertiary = PrimaryBackgroundDark,
    background = PrimaryBackgroundDark,
    onBackground = TextPrimaryDark,
    surface = SecondaryBackgroundDark,
    onSurface = TextPrimaryDark,
    surfaceVariant = SwitchHousingDark,
    onSurfaceVariant = TextSecondaryDark,
    outline = BorderGlassDark,
    error = StateErrorRed,
    onError = Color.White,
)

private val LightColorScheme = lightColorScheme(
    primary = AccentTurquoiseDark,
    onPrimary = Color.White,
    primaryContainer = SwitchHousingLight,
    onPrimaryContainer = TextPrimaryLight,
    secondary = StateOnEmeraldDark,
    onSecondary = Color.White,
    secondaryContainer = RaisedSwitchSurfaceLight,
    onSecondaryContainer = TextPrimaryLight,
    tertiary = Color(0xFFD98200),
    onTertiary = Color.White,
    background = PrimaryBackgroundLight,
    onBackground = TextPrimaryLight,
    surface = SecondaryBackgroundLight,
    onSurface = TextPrimaryLight,
    surfaceVariant = SwitchHousingLight,
    onSurfaceVariant = TextSecondaryLight,
    outline = BorderGlassLight,
    error = Color(0xFFD93030),
    onError = Color.White,
)

val SmartHomeShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(30.dp),
)

@Composable
fun SmartHomeTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val smartHomeColors = if (darkTheme) DarkSmartHomeColors else LightSmartHomeColors

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = !darkTheme
                    isAppearanceLightNavigationBars = !darkTheme
                }
            }
        }
    }

    CompositionLocalProvider(LocalSmartHomeColors provides smartHomeColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = SmartHomeTypography,
            shapes = SmartHomeShapes,
            content = content,
        )
    }
}
