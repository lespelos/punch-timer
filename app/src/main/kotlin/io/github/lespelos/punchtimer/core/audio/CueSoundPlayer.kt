package io.github.lespelos.punchtimer.core.audio

import io.github.lespelos.punchtimer.core.data.MusicSettings
import io.github.lespelos.punchtimer.core.data.SettingsRepository
import io.github.lespelos.punchtimer.core.data.WorkoutStateRepository
import io.github.lespelos.punchtimer.core.timer.TimerEvent
import io.github.lespelos.punchtimer.di.ApplicationScope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

private const val LOAD_SUCCESS_STATUS = 0

@Singleton
class CueSoundPlayer
    @Inject
    constructor(
        private val soundPool: SoundPoolAdapter,
        settingsRepository: SettingsRepository,
        repository: WorkoutStateRepository,
        @ApplicationScope scope: CoroutineScope,
    ) {
        private val soundIds = mutableMapOf<Cue, Int?>()
        private val readyDeferred = CompletableDeferred<Unit>()
        private var pendingLoads = Cue.entries.size

        private val musicSettings =
            settingsRepository.musicSettings.stateIn(scope, SharingStarted.Eagerly, MusicSettings())

        init {
            val cueBySoundId = mutableMapOf<Int, Cue>()
            soundPool.setOnLoadCompleteListener { soundId, status ->
                val cue = cueBySoundId[soundId] ?: return@setOnLoadCompleteListener
                soundIds[cue] = if (status == LOAD_SUCCESS_STATUS) soundId else null
                pendingLoads--
                if (pendingLoads == 0) readyDeferred.complete(Unit)
            }
            Cue.entries.forEach { cue ->
                val soundId = soundPool.load(cue.rawResId)
                cueBySoundId[soundId] = cue
            }

            scope.launch {
                repository.events.collect { event ->
                    when (event) {
                        is TimerEvent.WarningReached -> play(Cue.BIP)
                        is TimerEvent.PhaseChanged -> play(Cue.GONG)
                        is TimerEvent.Finished -> Unit
                    }
                }
            }
        }

        private suspend fun play(cue: Cue) {
            if (!musicSettings.value.cueSoundsEnabled) return
            readyDeferred.await()
            soundIds[cue]?.let { soundPool.play(it) }
        }
    }
