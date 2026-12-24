package com.pingmee.app.ui.utilities

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test

class FocusWallClockTest {
    @Test
    fun locksAndNavigationDoNotLoseElapsedTime() {
        val timer = FocusTimerState(preset = PomodoroPreset.SHORT_BREAK).start(100_000L, "initial")
        assertEquals(400_000L, timer.endTimeEpochMs)
        assertEquals(145_000L, timer.remainingAt(255_000L))
        assertEquals(0L, timer.remainingAt(400_001L))
    }

    @Test
    fun pauseResumesFromExactStoredMilliseconds() {
        val original = FocusTimerState().start(1000L, "original")
        val paused = original.pause(2401L)
        assertNull(paused.endTimeEpochMs)
        assertNull(paused.runId)
        assertEquals(1_498_599L, paused.remainingAt(3_000_000L))
        val resumed = paused.start(3_000_000L, "next")
        assertEquals(4_498_599L, resumed.endTimeEpochMs)
        assertEquals("next", resumed.runId)
    }

    @Test
    fun displayDoesNotShowZeroBeforeDeadline() {
        assertEquals(1, focusDisplayedSeconds(1))
        assertEquals(1, focusDisplayedSeconds(1000))
        assertEquals(2, focusDisplayedSeconds(1001))
        assertEquals(0, focusDisplayedSeconds(focusRemainingMillis(1000, 1001)))
    }

    @Test
    fun movingClockBackDoesNotDisplayMoreThanThePreset() {
        val timer = FocusTimerState(preset = PomodoroPreset.SHORT_BREAK).start(200_000L, "initial")
        assertEquals(300_000L, timer.remainingAt(10_000L))
    }

    @Test
    fun screenOnBackgroundCountsLeaveAndAwaySecondsWhileScreenOffDoesNot() {
        val running = FocusTimerState(preset = PomodoroPreset.FOCUS).start(1_000L, "run-1")
        // Screen-off lock must not count as leaving the app.
        val screenOff = running.onAppBackground(5_000L, screenInteractive = false)
        assertNull(screenOff.awayStartedAt)
        val afterLock = screenOff.onAppForeground(25_000L)
        assertEquals(0, afterLock.leaveCount)
        assertEquals(0L, afterLock.awaySeconds)

        // Screen-on departure increments leaveCount and accumulates awaySeconds.
        val leftApp = running.onAppBackground(10_000L, screenInteractive = true)
        val returned = leftApp.onAppForeground(75_500L)
        assertNull(returned.awayStartedAt)
        assertEquals(1, returned.leaveCount)
        assertEquals(65L, returned.awaySeconds)

        // Paused timer ignores background transitions.
        val paused = returned.pause(80_000L)
        assertNull(paused.onAppBackground(85_000L, screenInteractive = true).awayStartedAt)

        // Completing while away settles up to endTimeEpochMs, not past deadline.
        val awayAtFinish = running.onAppBackground(running.endTimeEpochMs!! - 12_000L, screenInteractive = true)
        val completed = requireNotNull(awayAtFinish.completedRun("run-1", running.endTimeEpochMs!! + 30_000L))
        assertEquals(1, completed.leaveCount)
        assertEquals(12L, completed.awaySeconds)
    }

    @Test
    fun formatAwayDurationUsesSecondsAndMinutes() {
        assertEquals("45s", formatAwayDuration(45L, Locale.US))
        assertEquals("2m 15s", formatAwayDuration(135L, Locale.US))
        assertEquals("45 से.", formatAwayDuration(45L, Locale.forLanguageTag("hi-IN"), "%1\$s से.", "%1\$s मि. %2\$s से."))
        assertEquals("2 मि. 15 से.", formatAwayDuration(135L, Locale.forLanguageTag("hi-IN"), "%1\$s से.", "%1\$s मि. %2\$s से."))
    }

    @Test
    fun restoreActiveFutureClassifiesOverdueClockJumpAsDeliver() {
        val paused = FocusTimerState(preset = PomodoroPreset.FOCUS)
        assertEquals(FocusRestoreAction.NONE, classifyFocusRestore(paused, 10_000L))

        val running = paused.start(10_000L, "run-overdue")
        val end = requireNotNull(running.endTimeEpochMs)
        assertEquals(FocusRestoreAction.RESCHEDULE, classifyFocusRestore(running, end - 1L))
        assertEquals(FocusRestoreAction.DELIVER_OVERDUE, classifyFocusRestore(running, end))
        assertEquals(FocusRestoreAction.DELIVER_OVERDUE, classifyFocusRestore(running, end + 300_000L))
    }

    @Test
    fun destructiveActionsProtectRunningAndPausedProgress() {
        val idle = FocusTimerState()
        assertFalse(idle.hasUnloggedProgress(100L))
        val running = idle.start(100L, "run-a")
        assertTrue(running.hasUnloggedProgress(100L))
        val paused = running.pause(1500L)
        assertTrue(paused.hasUnloggedProgress(5000L))
        val finished = requireNotNull(running.completedRun("run-a", running.endTimeEpochMs!!))
        assertFalse(finished.hasUnloggedProgress(5000L))
    }

    @Test
    fun discardConfirmationCannotTargetReplacementOrCompletedRun() {
        val active = FocusTimerState().start(100L, "run-a")
        val updatedAway = active.onAppBackground(500L, true)
        assertTrue(active.sameSessionAs(updatedAway))
        val completed = requireNotNull(active.completedRun("run-a", active.endTimeEpochMs!!))
        assertFalse(active.sameSessionAs(completed))
        val replacement = active.pause(500L).start(800L, "run-b")
        assertFalse(active.sameSessionAs(replacement))
    }

    @Test
    fun skewedAwayTimestampsDoNotInflateAwayStatsOrStartAfterDeadline() {
        val running = FocusTimerState(preset = PomodoroPreset.SHORT_BREAK).start(10_000L, "run-skew")
        val end = requireNotNull(running.endTimeEpochMs)
        // Background after deadline is ignored.
        assertNull(running.onAppBackground(end, screenInteractive = true).awayStartedAt)

        // Future awayStartedAt clears cleanly without counting a bogus leave.
        val futureAway = running.copy(awayStartedAt = 50_000L).onAppForeground(20_000L)
        assertNull(futureAway.awayStartedAt)
        assertEquals(0, futureAway.leaveCount)
        assertEquals(0L, futureAway.awaySeconds)

        // Huge forward clock jump clamps awaySeconds to remaining preset window.
        val jumped = running.onAppBackground(15_000L, screenInteractive = true).onAppForeground(end + 86_400_000L)
        assertEquals(1, jumped.leaveCount)
        assertEquals((end - 15_000L) / 1000L, jumped.awaySeconds)
    }
}
