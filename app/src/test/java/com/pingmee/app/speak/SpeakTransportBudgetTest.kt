package com.pingmee.app.speak

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class SpeakTransportBudgetTest {
    @Test fun startupBufferCoversBoundedHandshakeWithoutUnboundedRam() {
        assertTrue(SpeakTransportBudget.MIC_BUFFER_FRAMES * SpeakTransportBudget.FRAME_DURATION_MS >
            SpeakTransportBudget.CONNECT_TIMEOUT_MS)
        assertTrue(SpeakTransportBudget.MIC_BUFFER_FRAMES * 480 * 2 < 1_048_576)
    }

    @Test fun recoverableSocketBacklogDrains() = runBlocking {
        var checks = 0
        assertTrue(SpeakTransportBudget.awaitSocketDrain(
            queuedBytes = { if (checks++ < 2) 200_000L else 0L },
            isCurrent = { true },
        ))
    }

    @Test fun stalledSocketStopsWithinDeadline() = runBlocking {
        assertFalse(SpeakTransportBudget.awaitSocketDrain(
            queuedBytes = { 200_000L }, isCurrent = { true }, timeoutMs = 80L,
        ))
    }

    @Test fun revokedIdentityCannotResumeSending() = runBlocking {
        assertFalse(SpeakTransportBudget.awaitSocketDrain(
            queuedBytes = { 200_000L }, isCurrent = { false },
        ))
        assertFalse(SpeakTransportBudget.awaitSocketDrain(
            queuedBytes = { 0L }, isCurrent = { false },
        ))
    }
}
