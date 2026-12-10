package com.pingmee.app.ui.data

import org.junit.Assert.*
import org.junit.Test

class FocusSessionStateTest {
    private fun clock(elapsed: Long, wall: Long = 2_000_000, boot: String? = "17") =
        FocusClock(boot, elapsed, wall)
    private fun start() = FocusRun("test", "Work", 60_000, 60_000, null, null, null).resume(clock(100L))

    @Test fun pauseAndResumeCountOnlyRunningElapsedTime() {
        val paused = start().pause(clock(10_100L))
        assertFalse(paused.running)
        assertEquals(50_000L, paused.remaining(clock(10_000_000L)))
        assertEquals(40_000L, paused.resume(clock(10_000_000L)).remaining(clock(10_010_000L)))
    }

    @Test fun recreationAndWallClockCorrectionsDoNotAffectCountdown() {
        val state = FocusSessionState(start().copy(), emptyList())
        assertEquals(29_900L, state.active!!.remaining(clock(30_200L, 100L)))
        assertEquals(state, state.advance(clock(30_200L, Long.MAX_VALUE / 2L)))
    }

    @Test fun overdueSessionSavesOnceWithOriginalIdentityAndElapsedCompletion() {
        val state = FocusSessionState(start(), listOf(FocusResult("legacy", "Study", 60_000L, 500L)))
        val next = state.advance(clock(60_600L))
        assertNull(next.active)
        assertEquals(state.history.single(), next.history.first())
        assertEquals(FocusResult("test", "Work", 60_000L, 1_999_500L), next.history.last())
        assertEquals(next, next.advance(clock(600_000L)))
        assertEquals(next.history, state.copy(history = next.history).advance(clock(60_600L)).history)
    }

    @Test fun rebootOrMissingLegacyClockNeverFabricatesACompletion() {
        val state = FocusSessionState(start(), emptyList())
        for (now in listOf(clock(900_000L, boot = "18"), clock(20L), clock(900_000L, boot = null))) {
            val next = state.advance(now)
            assertFalse(next.active!!.running)
            assertEquals(60_000L, next.active!!.remainingMs)
            assertTrue(next.history.isEmpty())
        }
    }
}
