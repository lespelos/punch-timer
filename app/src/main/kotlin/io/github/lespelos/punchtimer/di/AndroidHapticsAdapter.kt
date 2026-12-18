package io.github.lespelos.punchtimer.di

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.lespelos.punchtimer.core.feedback.HapticEffect
import io.github.lespelos.punchtimer.core.feedback.HapticsAdapter
import javax.inject.Inject

private const val PULSE_MS = 200L
private const val PULSE_GAP_MS = 100L
private const val TICK_MS = 100L

// Waveform timings alternate off/on starting with "off": no initial delay, pulse, gap, pulse.
private val PHASE_CHANGE_TIMINGS = longArrayOf(0L, PULSE_MS, PULSE_GAP_MS, PULSE_MS)
private const val NO_REPEAT = -1

/** Android glue with no fake seam (same precedent as `AndroidSoundPoolAdapter`/`WorkoutWakeLock`):
 *  verified on-device, not unit-tested. */
class AndroidHapticsAdapter
    @Inject
    constructor(
        @ApplicationContext context: Context,
    ) : HapticsAdapter {
        private val vibrator: Vibrator? =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.getSystemService(VibratorManager::class.java)?.defaultVibrator
            } else {
                context.getSystemService(Vibrator::class.java)
            }

        override fun vibrate(effect: HapticEffect) {
            val target = vibrator?.takeIf { it.hasVibrator() } ?: return
            target.vibrate(
                when (effect) {
                    HapticEffect.PHASE_CHANGE -> VibrationEffect.createWaveform(PHASE_CHANGE_TIMINGS, NO_REPEAT)
                    HapticEffect.WARNING ->
                        VibrationEffect.createOneShot(TICK_MS, VibrationEffect.DEFAULT_AMPLITUDE)
                },
            )
        }
    }
