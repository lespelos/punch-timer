package io.github.lespelos.punchtimer.core.timer

/** The minimum state needed to rebuild an in-progress workout after the process was killed.
 *
 *  Times are on the [Clock] (`elapsedRealtime`) timeline, which keeps counting while the process is
 *  dead but resets on reboot. A running workout is rebuilt from [phaseAnchorMs] alone (elapsed time
 *  since the phase began); a paused one from [pausedRemainingMs], since no time elapses while paused.
 *
 *  @property phaseIndex index into the phase sequence derived from [config] (prep, work, rest, ...)
 *  @property phaseAnchorMs [Clock] time at which the current phase began (meaningless while paused)
 *  @property pausedRemainingMs time left in the current phase if paused, or null if running
 *  @property savedAtMs [Clock] time at which this snapshot was taken; used to reject paused
 *  snapshots that predate a reboot or were simply abandoned
 *  @property completedPrepMs time really spent in prep phases that ended before [phaseIndex]
 *  @property completedWorkMs same for work phases (default 0: snapshots saved before this was measured)
 *  @property completedRestMs same for rest phases */
data class WorkoutSnapshot(
    val config: WorkoutConfig,
    val phaseIndex: Int,
    val phaseAnchorMs: Long,
    val pausedRemainingMs: Long?,
    val savedAtMs: Long,
    val completedPrepMs: Long = 0,
    val completedWorkMs: Long = 0,
    val completedRestMs: Long = 0,
)
