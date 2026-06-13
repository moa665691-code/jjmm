package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val DarkColorScheme = darkColorScheme(
    primary = CoralOrange,
    secondary = CharcoalText,
    tertiary = CoralOrange,
    background = WarmCreamBg,
    surface = PureWhite,
    surfaceVariant = WarmGrayCard,
    onPrimary = PureWhite,
    onSecondary = PureWhite,
    onTertiary = PureWhite,
    onBackground = CharcoalText,
    onSurface = CharcoalText,
    error = AlertRed
)

private val LightColorScheme = lightColorScheme(
    primary = CoralOrange,
    secondary = CharcoalText,
    tertiary = WarmGrayCard,
    background = WarmCreamBg,
    surface = PureWhite,
    surfaceVariant = WarmGrayCard,
    onPrimary = PureWhite,
    onSecondary = PureWhite,
    onTertiary = CharcoalText,
    onBackground = CharcoalText,
    onSurface = CharcoalText,
    error = AlertRed
)

@Composable
fun MyApplicationTheme(
    darkTheme: Boolean = false, // Use our gorgeous warm light cream layout by default
    content: @Composable () -> Unit,
) {
    // Both mapped to our custom WarmCream mockup colors for stunning visual cohesion
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}
