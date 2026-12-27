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
private const val MS_PER_SECOND = 1_000L
private const val EVENTS_BUFFER_CAPACITY = 8

/** A paused snapshot older than this is treated as abandoned (or as predating a reboot) on restore. */
const val MAX_PAUSED_SNAPSHOT_AGE_MS = 60 * 60 * 1000L

@Suppress("TooManyFunctions") // the lifecycle calls plus the small accounting helpers share one lock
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

    // Time really spent in each phase type, for every phase that has ended (the current one is added
    // when it ends). Written under `mutex` (or before the engine is shared); read through [summary].
    private var prepMs = 0L
    private var workMs = 0L
    private var restMs = 0L

    fun start() {
        if (_state.value != WorkoutState.Idle) return
        phaseSequence = buildPhaseSequence(config)
        phaseIndex = -1
        prepMs = 0
        workMs = 0
        restMs = 0
        advanceToNextPhase(isInitial = true)
    }

    /** Rebuilds an in-progress workout from [snapshot] (taken from this same [config]) using
     *  `elapsedRealtime` math: a running snapshot is fast-forwarded through however many phases have
     *  elapsed while the process was dead; a paused one resumes paused with its remaining time.
     *  Emits no events (missed phases are not replayed). Returns false, leaving the engine idle, if
     *  the workout would already be over, the snapshot is inconsistent with the config, or the clock
     *  went backwards (reboot). Like [start], only valid on an idle engine. */
    @Suppress("ReturnCount") // a flat list of independent "snapshot unusable" guards reads best
    fun restore(snapshot: WorkoutSnapshot): Boolean {
        if (_state.value != WorkoutState.Idle) return false
        val sequence = buildPhaseSequence(config)
        if (snapshot.phaseIndex !in sequence.indices) return false
        val now = clock.elapsedRealtimeMs()
        val paused = snapshot.pausedRemainingMs
        var index = snapshot.phaseIndex
        val remaining: Long
        if (paused != null) {
            val age = now - snapshot.savedAtMs
            if (age < 0 || age > MAX_PAUSED_SNAPSHOT_AGE_MS) return false
            remaining = paused.coerceIn(1, sequence[index].durationMs)
        } else {
            var elapsed = now - snapshot.phaseAnchorMs
            if (elapsed < 0) return false
            while (elapsed >= sequence[index].durationMs) {
                elapsed -= sequence[index].durationMs
                if (++index > sequence.lastIndex) return false
            }
            remaining = sequence[index].durationMs - elapsed
            phaseAnchorMs = now - elapsed
        }
        prepMs = snapshot.completedPrepMs
        workMs = snapshot.completedWorkMs
        restMs = snapshot.completedRestMs
        // Every phase fully elapsed while the process was dead was spent in full.
        for (skipped in snapshot.phaseIndex until index) {
            credit(sequence[skipped].phase, sequence[skipped].durationMs)
        }
        phaseSequence = sequence
        phaseIndex = index
        // A warning already due when we come back would be stale (or was already fired before the kill).
        warningFiredThisPhase = remaining <= config.warningOffsetMs
        val spec = sequence[index]
        _state.value =
            WorkoutState.Running(spec.phase, spec.round, config.rounds, remaining, isPaused = paused != null)
        if (paused == null) startTicking()
        return true
    }

    /** Current state in restorable form, or null if no workout is in progress. */
    suspend fun snapshot(): WorkoutSnapshot? =
        mutex.withLock {
            val current = _state.value as? WorkoutState.Running ?: return@withLock null
            WorkoutSnapshot(
                config = config,
                phaseIndex = phaseIndex,
                phaseAnchorMs = phaseAnchorMs,
                pausedRemainingMs = if (current.isPaused) current.remainingMs else null,
                savedAtMs = clock.elapsedRealtimeMs(),
                completedPrepMs = prepMs,
                completedWorkMs = workMs,
                completedRestMs = restMs,
            )
        }

    /** The config and the time actually spent so far, over the phases that have ended. Complete once the
     *  state is [WorkoutState.Finished]. */
    fun summary(): WorkoutSummary = WorkoutSummary(config, prepMs, workMs, restMs)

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
        if (!isInitial) creditCurrentPhase()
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

    // Adds what the phase that is ending really lasted. Measured from the clock, never from ticks; a
    // paused phase is frozen at its remaining time, and a late tick can never credit more than the phase.
    private fun creditCurrentPhase() {
        val spec = phaseSequence.getOrNull(phaseIndex) ?: return
        val current = _state.value as? WorkoutState.Running ?: return
        val elapsed =
            if (current.isPaused) spec.durationMs - current.remainingMs else clock.elapsedRealtimeMs() - phaseAnchorMs
        credit(spec.phase, elapsed.coerceIn(0, spec.durationMs))
    }

    private fun credit(
        phase: Phase,
        ms: Long,
    ) {
        when (phase) {
            Phase.PREP -> prepMs += ms
            Phase.WORK -> workMs += ms
            Phase.REST -> restMs += ms
        }
    }

    private fun startTicking() {
        tickJob =
            scope.launch {
                while (true) {
                    var finished = false
                    var nextTickMs = tickIntervalMs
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
                        nextTickMs = minOf(tickIntervalMs, msToNextWholeSecond(remaining))
                    }
                    if (finished) return@launch
                    delay(nextTickMs)
                }
            }
    }
}

/** Time until [remainingMs] reaches a whole second, so that a tick lands exactly when the displayed
 *  second changes instead of up to one tick interval later. */
private fun msToNextWholeSecond(remainingMs: Long): Long = (remainingMs - 1) % MS_PER_SECOND + 1
