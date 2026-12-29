package io.github.lespelos.punchtimer.core.audio

import io.github.lespelos.punchtimer.core.data.MusicSettings
import io.github.lespelos.punchtimer.core.data.SettingsRepository
import io.github.lespelos.punchtimer.core.data.WorkoutStateRepository
import io.github.lespelos.punchtimer.core.timer.Phase
import io.github.lespelos.punchtimer.core.timer.TimerEvent
import io.github.lespelos.punchtimer.core.timer.WorkoutState
import io.github.lespelos.punchtimer.di.ApplicationScope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.ceil

private const val LOAD_SUCCESS_STATUS = 0
private const val COUNTDOWN_TICKS = 3
private const val MS_PER_SECOND = 1_000.0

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
        private var currentPhase: Phase? = null
        private var lastTick: TickKey? = null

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
                        is TimerEvent.WarningReached -> play(warningCue(currentPhase))
                        is TimerEvent.PhaseChanged -> cueForPhaseStart(event.newPhase)?.let { play(it) }
                        is TimerEvent.Finished -> play(Cue.WORKOUT_COMPLETE)
                    }
                }
            }
            scope.launch {
                repository.state.collect { state ->
                    currentPhase = (state as? WorkoutState.Running)?.phase
                    if (state is WorkoutState.Running && !state.isPaused && shouldTick(state)) {
                        // A tick that is late (sounds still loading) is worthless: drop it instead of waiting.
                        if (readyDeferred.isCompleted) play(Cue.COUNTDOWN_TICK)
                    }
                }
            }
        }

        // One tick per whole second left, once per phase: a pause/resume inside the same second, or the
        // engine publishing the same second again, must not tick twice.
        private fun shouldTick(state: WorkoutState.Running): Boolean {
            val secondsLeft = ceil(state.remainingMs / MS_PER_SECOND).toInt()
            val key = TickKey(state.phase, state.round, secondsLeft)
            val due = state.remainingMs > 0 && secondsLeft <= COUNTDOWN_TICKS && key != lastTick
            if (due) lastTick = key
            return due
        }

        private data class TickKey(
            val phase: Phase,
            val round: Int,
            val secondsLeft: Int,
        )

        private suspend fun play(cue: Cue) {
            if (!musicSettings.value.cueSoundsEnabled) return
            readyDeferred.await()
            soundIds[cue]?.let { soundPool.play(it) }
        }
    }
