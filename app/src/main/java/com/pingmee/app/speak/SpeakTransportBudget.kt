package com.pingmee.app.speak

import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

/** Bounded RAM-only audio buffering and transport backpressure for an explicit Speak tap. */
internal object SpeakTransportBudget {
    const val INPUT_RATE = 16_000
    const val FRAME_DURATION_MS = 20
    const val FRAME_SAMPLES = INPUT_RATE * FRAME_DURATION_MS / 1_000
    // Token request allows 16s and WebSocket setup allows 12s. Cap startup as a
    // whole, including identity lookup. The buffer lasts longer than the cap.
    const val CONNECT_TIMEOUT_MS = 30_000L
    const val MIC_BUFFER_FRAMES = 31_000 / FRAME_DURATION_MS
    const val SOCKET_HIGH_WATER_BYTES = 192_000L
    const val INCOMING_MESSAGE_CAPACITY = 96
    // 60 seconds of raw 24 kHz mono PCM = 2.88 MB. Separate byte cap keeps
    // burst buffering safe even when provider packet sizes vary dramatically.
    const val PLAYBACK_MAX_BYTES = 24_000 * 2 * 60
    const val PLAYBACK_PACKET_CAPACITY = 3_072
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

/** Only queued/in-flight PCM bytes are counted; never retain a second audio copy. */
internal class SpeakPcmQueueBudget(private val maxBytes: Int = SpeakTransportBudget.PLAYBACK_MAX_BYTES) {
    private val pending = AtomicInteger(0)
    val pendingBytes: Int get() = pending.get()
    val hasPending: Boolean get() = pendingBytes > 0

    fun reserve(bytes: Int): Boolean {
        if (bytes <= 0 || bytes % 2 != 0 || bytes > maxBytes) return false
        while (true) {
            val used = pending.get()
            if (bytes > maxBytes - used) return false
            if (pending.compareAndSet(used, used + bytes)) return true
        }
    }

    fun release(bytes: Int) {
        pending.addAndGet(-bytes)
    }
}
