package io.github.lespelos.punchtimer.core.timer

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private const val DEFAULT_TICK_INTERVAL_MS = 200L
private const val EVENTS_BUFFER_CAPACITY = 8

class TimerEngine(
    private val config: WorkoutConfig,
    private val clock: Clock,
    private val scope: CoroutineScope,
    private val tickIntervalMs: Long = DEFAULT_TICK_INTERVAL_MS,
) {
    private val _state = MutableStateFlow<WorkoutState>(WorkoutState.Idle)
    val state: StateFlow<WorkoutState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<TimerEvent>(extraBufferCapacity = EVENTS_BUFFER_CAPACITY)
    val events: SharedFlow<TimerEvent> = _events.asSharedFlow()

    // Guards every mutation below (phaseSequence/phaseIndex/phaseAnchorMs/tickJob/_state), both from
    // the tick loop's own coroutine and from pause/resume/skip/stop called by an external caller
    // (WorkoutService) on a possibly different thread of the same multi-threaded scope. Not reentrant:
    // advanceToNextPhase() must never itself acquire this lock, since both the tick loop and skip()
    // call it while already holding it.
    private val mutex = Mutex()

    private data class PhaseSpec(
        val phase: Phase,
        val round: Int,
        val durationMs: Long,
    )

    private var phaseSequence: List<PhaseSpec> = emptyList()
    private var phaseIndex = -1
    private var phaseAnchorMs = 0L
    private var tickJob: Job? = null
    private var warningFiredThisPhase = false

    fun start() {
        if (_state.value != WorkoutState.Idle) return
        phaseSequence = buildPhaseSequence(config)
        phaseIndex = -1
        advanceToNextPhase(isInitial = true)
    }

    suspend fun pause() =
        mutex.withLock {
            val current = _state.value as? WorkoutState.Running ?: return@withLock
            if (current.isPaused) return@withLock
            tickJob?.cancel()
            tickJob = null
            _state.value = current.copy(isPaused = true)
        }

    suspend fun resume() =
        mutex.withLock {
            val current = _state.value as? WorkoutState.Running ?: return@withLock
            if (!current.isPaused) return@withLock
            val spec = phaseSequence[phaseIndex]
            phaseAnchorMs = clock.elapsedRealtimeMs() - (spec.durationMs - current.remainingMs)
            _state.value = current.copy(isPaused = false)
            startTicking()
        }

    suspend fun skip() =
        mutex.withLock {
            if (_state.value !is WorkoutState.Running) return@withLock
            tickJob?.cancel()
            tickJob = null
            advanceToNextPhase(isInitial = false)
        }

    suspend fun stop() =
        mutex.withLock {
            tickJob?.cancel()
            tickJob = null
            phaseSequence = emptyList()
            phaseIndex = -1
            _state.value = WorkoutState.Idle
        }

    private fun buildPhaseSequence(config: WorkoutConfig): List<PhaseSpec> {
        val specs = mutableListOf<PhaseSpec>()
        if (config.prepDurationMs > 0) {
            specs += PhaseSpec(Phase.PREP, round = 0, durationMs = config.prepDurationMs)
        }
        for (round in 1..config.rounds) {
            specs += PhaseSpec(Phase.WORK, round, config.workDurationMs)
            if (round < config.rounds && config.restDurationMs > 0) {
                specs += PhaseSpec(Phase.REST, round, config.restDurationMs)
            }
        }
        return specs
    }

    // Never acquires `mutex` itself — always called from within a block that already holds it
    // (the tick loop, or skip()). Acquiring it here would self-deadlock (Mutex is not reentrant).
    private fun advanceToNextPhase(isInitial: Boolean) {
        phaseIndex++
        val next = phaseSequence.getOrNull(phaseIndex)
        if (next == null) {
            _state.value = WorkoutState.Finished
            _events.tryEmit(TimerEvent.Finished)
            return
        }
        warningFiredThisPhase = false
        phaseAnchorMs = clock.elapsedRealtimeMs()
        _state.value =
            WorkoutState.Running(
                phase = next.phase,
                round = next.round,
                totalRounds = config.rounds,
                remainingMs = next.durationMs,
                isPaused = false,
            )
        if (!isInitial) {
            _events.tryEmit(TimerEvent.PhaseChanged(next.phase))
        }
        startTicking()
    }

    private fun startTicking() {
        tickJob =
            scope.launch {
                while (true) {
                    var finished = false
                    mutex.withLock {
                        val spec = phaseSequence[phaseIndex]
                        val elapsed = clock.elapsedRealtimeMs() - phaseAnchorMs
                        val remaining = spec.durationMs - elapsed
                        if (remaining <= 0) {
                            advanceToNextPhase(isInitial = false)
                            finished = true
                            return@withLock
                        }
                        _state.value = (_state.value as WorkoutState.Running).copy(remainingMs = remaining)
                        // The remaining <= 0 check above always transitions to the next phase first, so a
                        // warningOffsetMs of 0 (numerically "at the very end") is never evaluated here and
                        // never fires. This is intentional; several tests rely on it.
                        if (!warningFiredThisPhase && remaining <= config.warningOffsetMs) {
                            warningFiredThisPhase = true
                            _events.tryEmit(TimerEvent.WarningReached)
                        }
                    }
                    if (finished) return@launch
                    delay(tickIntervalMs)
                }
            }
    }
}
