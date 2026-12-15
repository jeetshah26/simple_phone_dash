package com.example.alwaysondashboard.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

private val LightColors = lightColorScheme(
    primary = Color(0xFF805124),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFF1DFC6),
    onPrimaryContainer = Color(0xFF553719),
    secondary = Color(0xFF37685E),
    secondaryContainer = Color(0xFFDDEBE5),
    onSecondaryContainer = Color(0xFF214B42),
    background = Color(0xFFF1EFE9),
    surface = Color(0xFFFCFAF5),
    onSurface = Color(0xFF252B2C),
    surfaceVariant = Color(0xFFE8E5DD),
    onSurfaceVariant = Color(0xFF646A66),
    outline = Color(0xFFBABDB5),
    outlineVariant = Color(0xFFDADCD3)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFE4BB82),
    onPrimary = Color(0xFF35281B),
    primaryContainer = Color(0xFF3A332A),
    onPrimaryContainer = Color(0xFFEED9BA),
    secondary = Color(0xFFA4CEC0),
    secondaryContainer = Color(0xFF243C35),
    onSecondaryContainer = Color(0xFFBDDCCF),
    background = Color(0xFF11191A),
    surface = Color(0xFF1B2526),
    onSurface = Color(0xFFF1EFE6),
    surfaceVariant = Color(0xFF263132),
    onSurfaceVariant = Color(0xFFA7B3AD),
    outline = Color(0xFF53615B),
    outlineVariant = Color(0xFF34413E)
)

@Composable
fun AlwaysOnDashboardTheme(
    useDarkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colors = if (useDarkTheme) DarkColors else LightColors
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            window.statusBarColor = colors.background.toArgb()
            window.navigationBarColor = colors.background.toArgb()
            WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !useDarkTheme
        }
    }
    MaterialTheme(colorScheme = colors, typography = Typography, content = content)
}
