package io.github.lespelos.punchtimer.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import io.github.lespelos.punchtimer.core.data.AppTheme

private val LightColors: ColorScheme =
    lightColorScheme(
        primary = PhaseWork,
        onPrimary = Color.White,
        background = Color.White,
        onBackground = Ink,
        surface = Color.White,
        onSurface = Ink,
        onSurfaceVariant = WarmOutline,
        surfaceContainerHigh = Blush,
        secondaryContainer = Blush,
        onSecondaryContainer = Ink,
        outline = WarmOutline,
        outlineVariant = WarmDivider,
    )

@Suppress("MagicNumber") // ARGB hex literals: dark counterpart of the maquette palette
private val DarkColors: ColorScheme =
    darkColorScheme(
        primary = Color(0xFFFFB4AB),
        onPrimary = Color(0xFF690005),
        background = Ink,
        onBackground = Blush,
        surface = Ink,
        onSurface = Blush,
        onSurfaceVariant = Color(0xFFA8928D),
        surfaceContainerHigh = Color(0xFF2E2220),
        secondaryContainer = Color(0xFF2E2220),
        onSecondaryContainer = Blush,
        outline = Color(0xFFA8928D),
        outlineVariant = Color(0xFF4A3C39),
    )

@Composable
fun PunchTimerTheme(
    theme: AppTheme,
    content: @Composable () -> Unit,
) {
    val useDarkTheme =
        when (theme) {
            AppTheme.SYSTEM -> isSystemInDarkTheme()
            AppTheme.LIGHT -> false
            AppTheme.DARK -> true
        }
    MaterialTheme(
        colorScheme = if (useDarkTheme) DarkColors else LightColors,
        typography = barlowTypography(),
        content = content,
    )
}
