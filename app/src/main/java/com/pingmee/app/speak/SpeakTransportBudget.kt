package com.pingmee.app.speak

import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

/** Bounded RAM-only audio buffering and transport backpressure for an explicit Speak tap. */
internal object SpeakTransportBudget {
    const val INPUT_RATE = 16_000
    const val FRAME_DURATION_MS = 20
    const val FRAME_SAMPLES = INPUT_RATE * FRAME_DURATION_MS / 1_000
    // Token request and WebSocket setup each allow 12 seconds. Cap startup as a
    // whole, including identity lookup. The buffer lasts longer than the cap.
    const val CONNECT_TIMEOUT_MS = 26_000L
    const val MIC_BUFFER_FRAMES = 27_000 / FRAME_DURATION_MS
    const val SOCKET_HIGH_WATER_BYTES = 192_000L
    private const val DRAIN_TIMEOUT_MS = 4_000L

    suspend fun awaitSocketDrain(
        queuedBytes: () -> Long,
        isCurrent: () -> Boolean,
        timeoutMs: Long = DRAIN_TIMEOUT_MS,
    ): Boolean {
        if (!isCurrent()) return false
        // The normal audio frame must not allocate a timeout job.
        if (queuedBytes() <= SOCKET_HIGH_WATER_BYTES) return isCurrent()
        return withTimeoutOrNull(timeoutMs) {
            while (queuedBytes() > SOCKET_HIGH_WATER_BYTES) {
                if (!isCurrent()) return@withTimeoutOrNull false
                delay(20L)
            }
            isCurrent()
        } ?: false
    }
}
