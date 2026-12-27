package io.github.lespelos.punchtimer.service

import io.github.lespelos.punchtimer.core.timer.Phase
import io.github.lespelos.punchtimer.core.timer.WorkoutConfig
import io.github.lespelos.punchtimer.core.timer.WorkoutState
import io.github.lespelos.punchtimer.ui.theme.PhasePaused
import io.github.lespelos.punchtimer.ui.theme.PhasePrep
import io.github.lespelos.punchtimer.ui.theme.PhaseRest
import io.github.lespelos.punchtimer.ui.theme.PhaseWork
import io.github.lespelos.punchtimer.ui.timer.NextStep
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkoutNotificationTest {
    @Test
    fun `Running maps to matching NotificationContent`() {
        val state =
            WorkoutState.Running(
                phase = Phase.WORK,
                round = 3,
                totalRounds = 12,
                remainingMs = 45_000,
                isPaused = false,
            )

        assertEquals(
            NotificationContent(phase = Phase.WORK, round = 3, totalRounds = 12, seconds = 45, isPaused = false),
            state.toNotificationContent(null),
        )
    }

    @Test
    fun `Idle maps to null`() {
        assertNull(WorkoutState.Idle.toNotificationContent())
    }

    @Test
    fun `Finished maps to null`() {
        assertNull(WorkoutState.Finished.toNotificationContent())
    }

    @Test
    fun `remainingMs rounds up to whole seconds`() {
        fun secondsFor(remainingMs: Long) =
            WorkoutState.Running(Phase.WORK, 1, 1, remainingMs, isPaused = false).toNotificationContent()!!.seconds

        assertEquals(1, secondsFor(1))
        assertEquals(1, secondsFor(1_000))
        assertEquals(2, secondsFor(1_001))
    }

    @Test
    fun `throttle passes the first content through`() {
        val throttle = NotificationThrottle()
        val content = NotificationContent(Phase.WORK, 1, 1, seconds = 10, isPaused = false)

        assertEquals(content, throttle.accept(content))
    }

    @Test
    fun `throttle suppresses an identical repeat`() {
        val throttle = NotificationThrottle()
        val content = NotificationContent(Phase.WORK, 1, 1, seconds = 10, isPaused = false)

        throttle.accept(content)

        assertNull(throttle.accept(content))
    }

    @Test
    fun `throttle passes a changed second value through`() {
        val throttle = NotificationThrottle()
        throttle.accept(NotificationContent(Phase.WORK, 1, 1, seconds = 10, isPaused = false))

        val next = NotificationContent(Phase.WORK, 1, 1, seconds = 9, isPaused = false)

        assertEquals(next, throttle.accept(next))
    }

    @Test
    fun `throttle passes null through without touching last-seen content`() {
        val throttle = NotificationThrottle()
        val content = NotificationContent(Phase.WORK, 1, 1, seconds = 10, isPaused = false)
        throttle.accept(content)

        assertNull(throttle.accept(null))
        assertNull(throttle.accept(content)) // still suppressed - null did not reset `last`
    }

    @Test
    fun `reset makes the next content pass through even if identical to the last one shown`() {
        val throttle = NotificationThrottle()
        val content = NotificationContent(Phase.WORK, 1, 1, seconds = 10, isPaused = false)
        throttle.accept(content)

        throttle.reset()

        assertEquals(content, throttle.accept(content))
    }

    // --- text for each state (English copy from issue #124) ---

    private val strings =
        object : NotificationStrings {
            override fun phaseLabel(phase: Phase) =
                when (phase) {
                    Phase.PREP -> "Get ready"
                    Phase.WORK -> "Work"
                    Phase.REST -> "Rest"
                }

            override fun runningTitle(
                time: String,
                phaseLabel: String,
            ) = "$time · $phaseLabel"

            override fun pausedTitle(time: String) = "Paused at $time"

            override fun prepText(workTime: String) = "Next: work $workTime"

            override fun roundNextWork(
                round: Int,
                total: Int,
                workTime: String,
            ) = "Round $round of $total, next: work $workTime"

            override fun roundNextRest(
                round: Int,
                total: Int,
                restTime: String,
            ) = "Round $round of $total, next: rest $restTime"

            override fun roundLast(
                round: Int,
                total: Int,
            ) = "Round $round of $total, last round"

            override fun round(
                round: Int,
                total: Int,
            ) = "Round $round of $total"

            override fun pausedText(
                phaseLabel: String,
                round: Int,
                total: Int,
            ) = "$phaseLabel, round $round of $total"
        }

    private val config =
        WorkoutConfig(rounds = 12, prepDurationMs = 10_000, workDurationMs = 180_000, restDurationMs = 60_000)

    private fun textFor(
        phase: Phase,
        round: Int,
        remainingMs: Long,
        isPaused: Boolean = false,
        config: WorkoutConfig? = this.config,
    ): NotificationText =
        WorkoutState
            .Running(phase, round, config?.rounds ?: 12, remainingMs, isPaused)
            .toNotificationContent(config)!!
            .toText(strings)

    @Test
    fun `prep shows the countdown and the next work`() {
        assertEquals(NotificationText("0:07 · Get ready", "Next: work 3:00"), textFor(Phase.PREP, 1, 7_000))
    }

    @Test
    fun `work shows the round and the next rest`() {
        assertEquals(
            NotificationText("2:17 · Work", "Round 3 of 12, next: rest 1:00"),
            textFor(Phase.WORK, 3, 137_000),
        )
    }

    @Test
    fun `last round says so instead of announcing a rest`() {
        assertEquals(
            NotificationText("2:17 · Work", "Round 12 of 12, last round"),
            textFor(Phase.WORK, 12, 137_000),
        )
    }

    @Test
    fun `rest shows the round and the next work`() {
        assertEquals(
            NotificationText("0:42 · Rest", "Round 3 of 12, next: work 3:00"),
            textFor(Phase.REST, 3, 42_000),
        )
    }

    @Test
    fun `zero rest announces the next work after a work phase`() {
        val noRest = config.copy(restDurationMs = 0)

        assertEquals(
            NotificationText("2:17 · Work", "Round 3 of 12, next: work 3:00"),
            textFor(Phase.WORK, 3, 137_000, config = noRest),
        )
    }

    @Test
    fun `paused shows where it stopped`() {
        assertEquals(
            NotificationText("Paused at 2:17", "Work, round 3 of 12"),
            textFor(Phase.WORK, 3, 137_000, isPaused = true),
        )
    }

    @Test
    fun `unknown config falls back to the round only`() {
        assertEquals(
            NotificationText("2:17 · Work", "Round 3 of 12"),
            textFor(Phase.WORK, 3, 137_000, config = null),
        )
    }

    // --- progress and colour ---

    @Test
    fun `content carries the phase duration and the next step`() {
        val content = WorkoutState.Running(Phase.WORK, 3, 12, 137_000, false).toNotificationContent(config)!!

        assertEquals(180, content.phaseSeconds)
        assertEquals(NextStep.Rest(60), content.next)
    }

    @Test
    fun `content has no progress when the config is unknown`() {
        val content = WorkoutState.Running(Phase.WORK, 3, 12, 137_000, false).toNotificationContent(null)!!

        assertEquals(0, content.phaseSeconds)
        assertNull(content.next)
    }

    @Test
    fun `accent colour follows the phase and is neutral when paused`() {
        fun accent(
            phase: Phase,
            paused: Boolean = false,
        ) = NotificationContent(phase, 1, 1, 10, paused).accentColor()

        assertEquals(PhasePrep, accent(Phase.PREP))
        assertEquals(PhaseWork, accent(Phase.WORK))
        assertEquals(PhaseRest, accent(Phase.REST))
        assertEquals(PhasePaused, accent(Phase.WORK, paused = true))
    }

    // --- Live Update (Android 16+): segment colour, chip, throttle, dismissal ---

    private fun content(
        phase: Phase = Phase.WORK,
        paused: Boolean = false,
        phaseSeconds: Int = 180,
    ) = NotificationContent(phase, 1, 12, 100, paused, phaseSeconds)

    @Test
    fun `segment colour follows the phase`() {
        assertEquals(PhasePrep, content(Phase.PREP).progressSegmentColor())
        assertEquals(PhaseWork, content(Phase.WORK).progressSegmentColor())
        assertEquals(PhaseRest, content(Phase.REST).progressSegmentColor())
    }

    @Test
    fun `no segment colour while paused`() {
        assertNull(content(paused = true).progressSegmentColor())
    }

    @Test
    fun `no progress style with an unknown config`() {
        assertFalse(content(phaseSeconds = 0).hasProgress())
        assertTrue(content(phaseSeconds = 180).hasProgress())
    }

    @Test
    fun `chip counts down while running and says Paused while paused`() {
        assertEquals(NotificationChip.COUNTDOWN, content().chip())
        assertEquals(NotificationChip.PAUSED, content(paused = true).chip())
    }

    @Test
    fun `sub-second changes of the remaining time do not pass the throttle`() {
        fun contentFor(remainingMs: Long) =
            WorkoutState.Running(Phase.WORK, 3, 12, remainingMs, false).toNotificationContent(config)
        val throttle = NotificationThrottle()

        assertEquals(contentFor(45_000), throttle.accept(contentFor(45_000)))
        assertNull(throttle.accept(contentFor(44_400)))
        assertEquals(contentFor(44_000), throttle.accept(contentFor(44_000)))
    }

    @Test
    fun `system countdown shows the same second as the title whatever the display latency`() {
        val now = 1_000_000L
        for (remainingMs in 1_000L..61_000L step 7) {
            val end = chipEndOfPhaseMillis(now, remainingMs)
            for (latencyMs in listOf(1L, 50L, 120L, 400L)) {
                val leftMs = remainingMs - latencyMs
                // At the exact millisecond a second changes, either value is right.
                if (leftMs % 1_000 == 0L) continue
                val title =
                    WorkoutState.Running(Phase.WORK, 3, 12, leftMs, false).toNotificationContent(config)!!.seconds
                val systemLeftMs = end - (now + latencyMs)

                assertEquals("header, $leftMs ms left", title, androidChronometerSeconds(systemLeftMs))
                assertEquals("chip, $leftMs ms left", title, (systemLeftMs / 1_000).toInt())
            }
        }
    }

    /** Rounding of a counting-down android.widget.Chronometer (Chronometer.updateText in AOSP). */
    private fun androidChronometerSeconds(leftMs: Long): Int = Math.round((leftMs - 499) / 1000f)

    @Test
    fun `dismissal is off at first, set by dismiss and cleared by reset`() {
        val dismissal = NotificationDismissal()
        assertFalse(dismissal.isDismissed)

        dismissal.dismiss()
        assertTrue(dismissal.isDismissed)

        dismissal.reset()
        assertFalse(dismissal.isDismissed)
    }
}
