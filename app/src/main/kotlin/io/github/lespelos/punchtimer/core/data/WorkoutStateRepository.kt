package io.github.lespelos.punchtimer.core.data

import io.github.lespelos.punchtimer.core.timer.Clock
import io.github.lespelos.punchtimer.core.timer.Phase
import io.github.lespelos.punchtimer.core.timer.TimerEngine
import io.github.lespelos.punchtimer.core.timer.TimerEvent
import io.github.lespelos.punchtimer.core.timer.WorkoutConfig
import io.github.lespelos.punchtimer.core.timer.WorkoutState
import io.github.lespelos.punchtimer.core.timer.WorkoutSummary
import io.github.lespelos.punchtimer.di.ApplicationScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

private const val EVENTS_BUFFER_CAPACITY = 8

/** Single owner of a [TimerEngine] instance across the app: creates a fresh engine per
 *  [start] call and relays the engine's `state`/`events` flows into its own. Every other
 *  component (cue player, UI, foreground service) observes this repository, never a
 *  [TimerEngine] directly.
 *
 *  It also keeps a [WorkoutSnapshotStore] copy of the in-progress workout, rewritten at every phase
 *  change and pause/resume (never per tick), so [restore] can rebuild it after the process dies. */
@Singleton
class WorkoutStateRepository
    @Inject
    constructor(
        private val clock: Clock,
        @ApplicationScope private val scope: CoroutineScope,
        private val snapshotStore: WorkoutSnapshotStore = NoOpWorkoutSnapshotStore,
    ) {
        private val _state = MutableStateFlow<WorkoutState>(WorkoutState.Idle)
        val state: StateFlow<WorkoutState> = _state.asStateFlow()

        private val _events = MutableSharedFlow<TimerEvent>(extraBufferCapacity = EVENTS_BUFFER_CAPACITY)
        val events: SharedFlow<TimerEvent> = _events.asSharedFlow()

        // The config the running workout was started (or restored) with, not whatever is saved in the
        // settings now: the Timer screen derives each phase's length and the next step from it.
        private val _activeConfig = MutableStateFlow<WorkoutConfig?>(null)
        val activeConfig: StateFlow<WorkoutConfig?> = _activeConfig.asStateFlow()

        // What the last workout that ran to its end really took. Set just before the state becomes
        // Finished and kept after stop() (which the Timer screen and the service call right away), so the
        // complete screen can still show it; replaced by the next workout that finishes.
        private val _finishedWorkout = MutableStateFlow<WorkoutSummary?>(null)
        val finishedWorkout: StateFlow<WorkoutSummary?> = _finishedWorkout.asStateFlow()

        private var engine: TimerEngine? = null
        private var relayJob: Job? = null

        // Serializes start/restore/stop so a restore racing a start can never rebuild an engine from
        // the snapshot the start itself just wrote. Not reentrant: only the public entry points take it.
        private val lifecycleMutex = Mutex()

        suspend fun start(config: WorkoutConfig) =
            lifecycleMutex.withLock {
                stopLocked()
                val newEngine = TimerEngine(config, clock, scope)
                _activeConfig.value = config
                attach(newEngine)
                newEngine.start()
            }

        /** Rebuilds the workout that was in progress when the process died, from the persisted
         *  snapshot and `elapsedRealtime` math. Returns true if a workout is now running (including
         *  when one already was), false if there was nothing usable to restore — in which case any
         *  stale snapshot is discarded. Safe to call from several places (service restart, activity
         *  launch); only the first does the work. */
        suspend fun restore(): Boolean =
            lifecycleMutex.withLock {
                if (_state.value !is WorkoutState.Idle) return@withLock _state.value is WorkoutState.Running
                val snapshot = snapshotStore.load() ?: return@withLock false
                val newEngine = TimerEngine(snapshot.config, clock, scope)
                if (!newEngine.restore(snapshot)) {
                    snapshotStore.clear()
                    return@withLock false
                }
                _activeConfig.value = snapshot.config
                attach(newEngine)
                _state.value = newEngine.state.value
                true
            }

        private fun attach(newEngine: TimerEngine) {
            engine = newEngine
            relayJob =
                scope.launch {
                    launch { newEngine.state.collect { publish(newEngine, it) } }
                    launch { persist(newEngine) }
                    newEngine.events.collect { _events.tryEmit(it) }
                }
        }

        // The one way an engine state reaches `_state`: the summary is stored first so that nobody who sees
        // Finished can find it missing.
        private fun publish(
            source: TimerEngine,
            engineState: WorkoutState,
        ) {
            if (engineState is WorkoutState.Finished) _finishedWorkout.value = source.summary()
            _state.value = engineState
        }

        private data class PersistKey(
            val phase: Phase,
            val round: Int,
            val isPaused: Boolean,
        )

        // Only a change of phase/round/paused needs a new snapshot: everything else (remainingMs) is
        // derived from the anchor on restore.
        private suspend fun persist(source: TimerEngine) {
            source.state
                .map { state ->
                    (state as? WorkoutState.Running)?.let { PersistKey(it.phase, it.round, it.isPaused) }
                }.distinctUntilChanged()
                .collect { key ->
                    if (key == null) {
                        snapshotStore.clear()
                    } else {
                        source.snapshot()?.let { snapshotStore.save(it) }
                    }
                }
        }

        // These three delegate to a suspend engine call, then immediately mirror the engine's
        // resulting state into `_state`. The relay job (above) also mirrors it, but only once the
        // scope's dispatcher next runs — which callers observing `state.value` right after a control
        // call should not have to wait for.
        suspend fun pause() =
            engine?.let {
                it.pause()
                publish(it, it.state.value)
            } ?: Unit

        suspend fun resume() =
            engine?.let {
                it.resume()
                publish(it, it.state.value)
            } ?: Unit

        suspend fun skip() =
            engine?.let {
                it.skip()
                publish(it, it.state.value)
            } ?: Unit

        suspend fun stop() = lifecycleMutex.withLock { stopLocked() }

        private suspend fun stopLocked() {
            relayJob?.cancelAndJoin()
            relayJob = null
            engine?.stop()
            engine = null
            _state.value = WorkoutState.Idle
            _activeConfig.value = null
            snapshotStore.clear()
        }
    }
