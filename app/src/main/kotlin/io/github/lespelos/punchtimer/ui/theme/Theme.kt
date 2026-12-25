package io.github.lespelos.punchtimer.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import io.github.lespelos.punchtimer.core.data.AppTheme
import io.github.lespelos.punchtimer.core.timer.Phase

/** Rest marker colour of the current theme (lighter green in the dark theme). */
val LocalRestMarker = staticCompositionLocalOf { LightPalette.restMarker }

/** Colour of a phase marker or strip block: like [phaseColor], but readable on the theme background. */
@Composable
fun markerColor(phase: Phase): Color = if (phase == Phase.REST) LocalRestMarker.current else phaseColor(phase)

/**
 * `primary` is the red for **text** (text buttons, outlined buttons); the brand red of filled buttons is
 * `primaryContainer`, because red text on the dark background needs the lighter tone.
 */
internal fun lightScheme(): ColorScheme = LightPalette.toScheme(isDark = false)

internal fun darkScheme(): ColorScheme = DarkPalette.toScheme(isDark = true)

private fun PunchPalette.toScheme(isDark: Boolean): ColorScheme {
    val base = if (isDark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = redText,
        onPrimary = background,
        primaryContainer = button,
        onPrimaryContainer = onButton,
        secondary = outline,
        onSecondary = background,
        secondaryContainer = card,
        onSecondaryContainer = text,
        tertiary = restMarker,
        onTertiary = background,
        tertiaryContainer = card,
        onTertiaryContainer = text,
        background = background,
        onBackground = text,
        surface = background,
        onSurface = text,
        surfaceVariant = card,
        onSurfaceVariant = outline,
        surfaceTint = Color.Transparent,
        surfaceDim = background,
        surfaceBright = card,
        surfaceContainerLowest = background,
        surfaceContainerLow = background,
        surfaceContainer = card,
        surfaceContainerHigh = card,
        surfaceContainerHighest = card,
        outline = outline,
        outlineVariant = divider,
    )
}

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
    val palette = if (useDarkTheme) DarkPalette else LightPalette
    CompositionLocalProvider(LocalRestMarker provides palette.restMarker) {
        MaterialTheme(
            colorScheme = if (useDarkTheme) darkScheme() else lightScheme(),
            typography = barlowTypography(),
            content = content,
        )
    }
}
