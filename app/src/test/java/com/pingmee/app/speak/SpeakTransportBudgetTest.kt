package com.pingmee.app.speak

import java.net.InetAddress
import java.net.Proxy
import java.net.ServerSocket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.WebSocketListener
import org.junit.Assert.*
import org.junit.Test

class SpeakTransportBudgetTest {
    @Test fun webSocketReusesAnonymousWarmupEvenWithNonSuccessStatus() {
        val client = OkHttpClient.Builder().proxy(Proxy.NO_PROXY).build().liveTransport()
        val idle = CountDownLatch(1)
        client.dispatcher.idleCallback = Runnable { idle.countDown() }
        try {
            ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { server ->
                server.soTimeout = 5_000
                val endpoint = "ws://127.0.0.1:" + server.localPort + "/ws/live"
                val warmup = client.warmLiveConnection(endpoint)
                server.accept().use { socket ->
                    socket.soTimeout = 5_000
                    val reader = socket.getInputStream().bufferedReader()
                    fun headers() = generateSequence { reader.readLine() }.takeWhile { it.isNotEmpty() }.toList()
                    val head = headers()
                    assertEquals("HEAD / HTTP/1.1", head.first())
                    assertFalse(head.any { it.startsWith("Authorization:", ignoreCase = true) })
                    socket.getOutputStream().write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\n\r\n".toByteArray())
                    assertTrue(idle.await(5, TimeUnit.SECONDS))
                    warmup.cancel()
                    val request = Request.Builder().url(endpoint).header("Authorization", "Token test").build()
                    val ws = client.newWebSocket(request, object : WebSocketListener() {})
                    try {
                        val upgrade = headers()
                        assertEquals("GET /ws/live HTTP/1.1", upgrade.first())
                        assertTrue("Authorization: Token test" in upgrade)
                        assertTrue(upgrade.any { it.equals("Upgrade: websocket", ignoreCase = true) })
                    } finally {
                        ws.cancel()
                    }
                }
            }
        } finally {
            client.connectionPool.evictAll()
            client.dispatcher.executorService.shutdown()
        }
    }

    @Test fun startupBufferCoversBoundedHandshakeWithoutUnboundedRam() {
        assertTrue(SpeakTransportBudget.CONNECT_TIMEOUT_MS >= 16_000L + 12_000L)
        assertTrue(SpeakTransportBudget.MIC_BUFFER_FRAMES * SpeakTransportBudget.FRAME_DURATION_MS >
            SpeakTransportBudget.CONNECT_TIMEOUT_MS)
        assertEquals(320, SpeakTransportBudget.FRAME_SAMPLES)
        assertEquals(992_000, SpeakTransportBudget.MIC_BUFFER_FRAMES * SpeakTransportBudget.FRAME_SAMPLES * 2)
    }

    @Test fun playbackBurstRetainsLongRepliesWithinHardByteCap() {
        val budget = SpeakPcmQueueBudget()
        // Thirty seconds of 20ms packets, over 46x the old 32-packet queue.
        repeat(1_500) { assertTrue(budget.reserve(960)) }
        assertEquals(1_440_000, budget.pendingBytes)
        assertTrue(budget.hasPending)
        repeat(1_500) { budget.release(960) }
        assertFalse(budget.hasPending)
        assertEquals(0, budget.pendingBytes)
        assertTrue(SpeakTransportBudget.PLAYBACK_PACKET_CAPACITY >= 1_500)
    }

    @Test fun playbackBudgetRejectsOverflowAndReusesReleasedSpace() {
        val budget = SpeakPcmQueueBudget(1_920)
        assertFalse(budget.reserve(0))
        assertFalse(budget.reserve(3))
        assertTrue(budget.reserve(960))
        assertTrue(budget.reserve(960))
        assertFalse(budget.reserve(2))
        assertEquals(1_920, budget.pendingBytes)
        budget.release(960)
        assertTrue(budget.reserve(480))
        assertEquals(1_440, budget.pendingBytes)
        budget.release(960)
        budget.release(480)
        assertEquals(0, budget.pendingBytes)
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
