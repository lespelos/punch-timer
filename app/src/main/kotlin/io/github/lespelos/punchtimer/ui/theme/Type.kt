package io.github.lespelos.punchtimer.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import io.github.lespelos.punchtimer.R

/** Maquette body font (Barlow, SIL OFL). Normal maps to Medium, as in the maquette (500). */
val BarlowFamily =
    FontFamily(
        Font(R.font.barlow_medium, FontWeight.Normal),
        Font(R.font.barlow_medium, FontWeight.Medium),
        Font(R.font.barlow_semibold, FontWeight.SemiBold),
        Font(R.font.barlow_bold, FontWeight.Bold),
    )

/** Maquette display font for the title and the big numbers (Barlow Condensed, SIL OFL). */
val BarlowCondensedFamily =
    FontFamily(
        Font(R.font.barlow_condensed_semibold, FontWeight.SemiBold),
        Font(R.font.barlow_condensed_bold, FontWeight.Bold),
        Font(R.font.barlow_condensed_bold, FontWeight.Normal),
    )

private fun TextStyle.barlow() = copy(fontFamily = BarlowFamily)

/** The Material 3 default scale with every style switched to Barlow. */
fun barlowTypography(base: Typography = Typography()): Typography =
    Typography(
        displayLarge = base.displayLarge.barlow(),
        displayMedium = base.displayMedium.barlow(),
        displaySmall = base.displaySmall.barlow(),
        headlineLarge = base.headlineLarge.barlow(),
        headlineMedium = base.headlineMedium.barlow(),
        headlineSmall = base.headlineSmall.barlow(),
        titleLarge = base.titleLarge.barlow(),
        titleMedium = base.titleMedium.barlow(),
        titleSmall = base.titleSmall.barlow(),
        bodyLarge = base.bodyLarge.barlow(),
        bodyMedium = base.bodyMedium.barlow(),
        bodySmall = base.bodySmall.barlow(),
        labelLarge = base.labelLarge.barlow(),
        labelMedium = base.labelMedium.barlow(),
        labelSmall = base.labelSmall.barlow(),
    )
