package io.github.lespelos.punchtimer.ui.components

import java.util.Locale

/** Pure conversion helpers behind [DurationPickerSheet]; kept free of Compose so they are JVM-testable. */

internal const val SECONDS_PER_MINUTE = 60
internal const val MAX_PICKER_MINUTES = 59
internal const val SECONDS_STEP = 5
internal const val MAX_PICKER_SECONDS = MAX_PICKER_MINUTES * SECONDS_PER_MINUTE + (SECONDS_PER_MINUTE - 1)

internal val MINUTE_VALUES: List<Int> = (0..MAX_PICKER_MINUTES).toList()
private val STEP_SECOND_VALUES: List<Int> = (0 until SECONDS_PER_MINUTE step SECONDS_STEP).toList()

/** Durations of one hour or more are out of scope; clamp so the wheels can always represent the value. */
internal fun clampPickerSeconds(totalSeconds: Int): Int = totalSeconds.coerceIn(0, MAX_PICKER_SECONDS)

internal fun minutesOf(totalSeconds: Int): Int = totalSeconds / SECONDS_PER_MINUTE

internal fun secondsOf(totalSeconds: Int): Int = totalSeconds % SECONDS_PER_MINUTE

internal fun withMinutes(
    total: Int,
    minutes: Int,
): Int = minutes * SECONDS_PER_MINUTE + secondsOf(total)

internal fun withSeconds(
    total: Int,
    seconds: Int,
): Int = minutesOf(total) * SECONDS_PER_MINUTE + seconds

/**
 * Values of the seconds wheel: 0..55 in steps of 5, plus the initial seconds when they are not a multiple of 5
 * (e.g. a stored 47 s), so an existing value is displayed exactly and never rounded silently.
 */
internal fun secondsWheelValues(initialSeconds: Int): List<Int> {
    val initial = secondsOf(clampPickerSeconds(initialSeconds))
    return if (initial in STEP_SECOND_VALUES) STEP_SECOND_VALUES else (STEP_SECOND_VALUES + initial).sorted()
}

internal fun isConfirmEnabled(
    totalSeconds: Int,
    minSeconds: Int,
): Boolean = totalSeconds >= minSeconds

internal fun padSeconds(seconds: Int): String = String.format(Locale.ROOT, "%02d", seconds)
