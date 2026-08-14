package io.github.lespelos.punchtimer.di

import android.content.Context
import android.media.AudioManager
import android.os.Build
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.lespelos.punchtimer.core.audio.CallStateSource
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.isActive
import javax.inject.Inject

private const val POLL_INTERVAL_MS = 1_000L

private fun Int.isCallMode() =
    this == AudioManager.MODE_RINGTONE ||
        this == AudioManager.MODE_IN_CALL ||
        this == AudioManager.MODE_IN_COMMUNICATION ||
        this == AudioManager.MODE_CALL_SCREENING

/** Detects a phone call via [AudioManager.mode] rather than [android.telephony.TelephonyManager] -
 *  needs no permission (unlike TelephonyManager's call-state APIs) and is completely decoupled from
 *  [io.github.lespelos.punchtimer.core.audio.MusicController]'s [android.media.AudioFocusRequest]-
 *  based ducking (#56 design spec: a continuous focus hold to detect calls at any point in the
 *  workout would keep the user's music ducked for the whole workout, not just around cues). */
class AndroidCallStateSource
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) : CallStateSource {
        private val audioManager = context.getSystemService(AudioManager::class.java)

        override val isInCall: Flow<Boolean> =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                callbackFlow {
                    val listener = AudioManager.OnModeChangedListener { mode -> trySend(mode.isCallMode()) }
                    audioManager.addOnModeChangedListener(ContextCompat.getMainExecutor(context), listener)
                    trySend(audioManager.mode.isCallMode())
                    awaitClose { audioManager.removeOnModeChangedListener(listener) }
                }
            } else {
                // No push-based API below API 31. Polling a plain getter is not comparable in cost
                // to a wake lock or a continuous AudioFocusRequest.
                flow {
                    while (currentCoroutineContext().isActive) {
                        emit(audioManager.mode.isCallMode())
                        delay(POLL_INTERVAL_MS)
                    }
                }
            }.distinctUntilChanged()
    }
