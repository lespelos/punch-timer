package io.github.lespelos.punchtimer.core.data

import io.github.lespelos.punchtimer.core.timer.Clock
import io.github.lespelos.punchtimer.core.timer.TimerEngine
import io.github.lespelos.punchtimer.core.timer.TimerEvent
import io.github.lespelos.punchtimer.core.timer.WorkoutConfig
import io.github.lespelos.punchtimer.core.timer.WorkoutState
import io.github.lespelos.punchtimer.di.ApplicationScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

private const val EVENTS_BUFFER_CAPACITY = 8

/** Single owner of a [TimerEngine] instance across the app: creates a fresh engine per
 *  [start] call and relays the engine's `state`/`events` flows into its own. Every other
 *  component (cue player, UI, foreground service) observes this repository, never a
 *  [TimerEngine] directly. */
@Singleton
class WorkoutStateRepository
    @Inject
    constructor(
        private val clock: Clock,
        @ApplicationScope private val scope: CoroutineScope,
    ) {
        private val _state = MutableStateFlow<WorkoutState>(WorkoutState.Idle)
        val state: StateFlow<WorkoutState> = _state.asStateFlow()

        private val _events = MutableSharedFlow<TimerEvent>(extraBufferCapacity = EVENTS_BUFFER_CAPACITY)
        val events: SharedFlow<TimerEvent> = _events.asSharedFlow()

        private var engine: TimerEngine? = null
        private var relayJob: Job? = null

        suspend fun start(config: WorkoutConfig) {
            stop()
            val newEngine = TimerEngine(config, clock, scope)
            engine = newEngine
            relayJob =
                scope.launch {
                    launch { newEngine.state.collect { _state.value = it } }
                    newEngine.events.collect { _events.tryEmit(it) }
                }
            newEngine.start()
        }

        // These three delegate to a suspend engine call, then immediately mirror the engine's
        // resulting state into `_state`. The relay job (above) also mirrors it, but only once the
        // scope's dispatcher next runs — which callers observing `state.value` right after a control
        // call should not have to wait for.
        suspend fun pause() =
            engine?.let {
                it.pause()
                _state.value = it.state.value
            } ?: Unit

        suspend fun resume() =
            engine?.let {
                it.resume()
                _state.value = it.state.value
            } ?: Unit

        suspend fun skip() =
            engine?.let {
                it.skip()
                _state.value = it.state.value
            } ?: Unit

        suspend fun stop() {
            relayJob?.cancel()
            relayJob = null
            engine?.stop()
            engine = null
            _state.value = WorkoutState.Idle
        }
    }
