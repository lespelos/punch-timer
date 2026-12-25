package io.github.lespelos.punchtimer.ui.theme

import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButtonColors
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SwitchColors
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.Composable

private const val DISABLED_CONTAINER_ALPHA = 0.12f
private const val DISABLED_CONTENT_ALPHA = 0.38f

/** Brand-red filled button (Start, Done, Next): the same red with white content in both themes. */
@Composable
fun mainButtonColors(): ButtonColors {
    val scheme = MaterialTheme.colorScheme
    return ButtonDefaults.buttonColors(
        containerColor = scheme.primaryContainer,
        contentColor = scheme.onPrimaryContainer,
        disabledContainerColor = scheme.onSurface.copy(alpha = DISABLED_CONTAINER_ALPHA),
        disabledContentColor = scheme.onSurface.copy(alpha = DISABLED_CONTENT_ALPHA),
    )
}

/** Prominent neutral button: the selected chip pair (ink on light, blush on dark). */
@Composable
fun selectedButtonColors(): ButtonColors {
    val scheme = MaterialTheme.colorScheme
    return ButtonDefaults.buttonColors(containerColor = scheme.onSurface, contentColor = scheme.surface)
}

/** Switch that turns brand red with a white thumb when on. */
@Composable
fun activeSwitchColors(): SwitchColors {
    val scheme = MaterialTheme.colorScheme
    return SwitchDefaults.colors(
        checkedTrackColor = scheme.primaryContainer,
        checkedThumbColor = scheme.onPrimaryContainer,
        checkedBorderColor = scheme.primaryContainer,
    )
}

/** Segmented buttons whose selected segment matches the Home chips (ink fill, blush in dark). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun selectedSegmentColors(): SegmentedButtonColors {
    val scheme = MaterialTheme.colorScheme
    return SegmentedButtonDefaults.colors(
        activeContainerColor = scheme.onSurface,
        activeContentColor = scheme.surface,
        activeBorderColor = scheme.onSurface,
        inactiveContainerColor = scheme.surface,
        inactiveContentColor = scheme.onSurface,
        inactiveBorderColor = scheme.outline,
    )
}
