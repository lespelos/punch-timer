package io.github.lespelos.punchtimer.service

import io.github.lespelos.punchtimer.core.timer.Phase
import io.github.lespelos.punchtimer.core.timer.WorkoutState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
            state.toNotificationContent(),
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
}
