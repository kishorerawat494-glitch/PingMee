package com.pingmee.app.feature.voice;

import org.junit.Test;
import static org.junit.Assert.*;

public class VoicePlaybackBufferTest {
    @Test public void waitsForJitterHeadroomAndPreservesOrder() {
        VoicePlaybackBuffer b = new VoicePlaybackBuffer();
        byte[] first = new byte[2_880], second = new byte[2_880];
        assertTrue(b.offer(first, 100));
        assertNull(b.poll(140));
        assertTrue(b.offer(second, 150));
        assertSame(first, b.poll(150).bytes());
        assertSame(second, b.poll(151).bytes());
    }

    @Test public void shortTurnPlaysWithoutWaitingForAnotherReply() {
        VoicePlaybackBuffer b = new VoicePlaybackBuffer();
        assertTrue(b.offer(new byte[240], 100));
        b.endTurn();
        assertTrue(b.offer(new byte[240], 101));
        assertEquals(VoicePlaybackBuffer.Kind.AUDIO, b.poll(102).kind());
        assertEquals(VoicePlaybackBuffer.Kind.END_TURN, b.poll(102).kind());
        assertNull(b.poll(102));
        assertEquals(VoicePlaybackBuffer.Kind.AUDIO, b.poll(281).kind());
    }

    @Test public void turnBoundarySurvivesPreviouslyDequeuedAudio() {
        VoicePlaybackBuffer b = new VoicePlaybackBuffer();
        assertTrue(b.offer(new byte[VoicePlaybackBuffer.PRIME_BYTES], 100));
        assertEquals(VoicePlaybackBuffer.Kind.AUDIO, b.poll(100).kind());
        b.endTurn();
        assertEquals(VoicePlaybackBuffer.Kind.END_TURN, b.poll(101).kind());
    }

    @Test public void interruptionInvalidatesCurrentPacketAndWipesPendingBytes() {
        VoicePlaybackBuffer b = new VoicePlaybackBuffer();
        assertTrue(b.offer(new byte[VoicePlaybackBuffer.PRIME_BYTES], 1));
        var active = b.poll(1);
        byte[] queued = {9, 9};
        assertTrue(b.offer(queued, 2));
        b.interrupt();
        assertFalse(b.isCurrent(active));
        assertArrayEquals(new byte[2], queued);
        assertEquals(VoicePlaybackBuffer.Kind.FLUSH, b.poll(2).kind());
    }

    @Test public void underflowReprimesAndQueueRejectsMalformedOrOversizeFrames() {
        VoicePlaybackBuffer b = new VoicePlaybackBuffer();
        assertFalse(b.offer(new byte[3], 1));
        assertFalse(b.offer(new byte[384_002], 1));
        assertTrue(b.offer(new byte[VoicePlaybackBuffer.PRIME_BYTES], 100));
        assertNotNull(b.poll(100));
        b.reprime();
        assertTrue(b.offer(new byte[160], 110));
        assertNull(b.poll(111));
        assertNotNull(b.poll(290));
    }

    @Test public void consecutiveInterruptsFlushBeforeNextTurnWithoutLeakingStalePcm() {
        VoicePlaybackBuffer b = new VoicePlaybackBuffer();
        byte[] stale = {1, 2};
        b.offer(stale, 10);
        b.endTurn();
        b.interrupt();
        var firstFlush = b.poll(11);
        assertEquals(VoicePlaybackBuffer.Kind.FLUSH, firstFlush.kind());
        b.interrupt();
        byte[] next = {3, 4};
        b.offer(next, 12);
        b.endTurn();

        assertArrayEquals(new byte[2], stale);
        assertFalse(b.isCurrent(firstFlush));
        assertEquals(VoicePlaybackBuffer.Kind.FLUSH, b.poll(12).kind());
        var current = b.poll(12);
        assertTrue(b.isCurrent(current));
        assertSame(next, current.bytes());
        assertEquals(VoicePlaybackBuffer.Kind.END_TURN, b.poll(12).kind());
        assertNull(b.poll(12));
    }

    @Test public void diagnosticsCountUnderrunsSeparatelyFromInterruptsAndWrites() {
        VoiceAudioMetrics metrics = new VoiceAudioMetrics();
        metrics.observeAudioTrack(2, 2);
        metrics.observeAudioTrack(5, 8);
        metrics.recordBufferReprime();
        metrics.recordServerInterrupted();
        metrics.recordServerInterrupted();
        metrics.recordShortWrite();
        assertEquals("audioTrackUnderrunDelta=3 bufferReprimeCount=1 serverInterruptedCount=2"
                + " shortWriteCount=1 routedDeviceType=bluetooth", metrics.debugLine());
    }

    @Test public void diagnosticsDoNotInferRouteOrSpuriousUnderrunsAcrossTrackReplacement() {
        VoiceAudioMetrics metrics = new VoiceAudioMetrics();
        assertTrue(metrics.debugLine().endsWith("routedDeviceType=unknown"));
        metrics.observeAudioTrack(10, 1);
        metrics.observeAudioTrack(11, 1);
        assertTrue(metrics.debugLine().endsWith("routedDeviceType=earpiece"));
        metrics.audioTrackReleased();
        assertTrue(metrics.debugLine().endsWith("routedDeviceType=unknown"));
        metrics.observeAudioTrack(0, 9999);
        metrics.observeAudioTrack(-1, 9999);
        metrics.observeAudioTrack(2, 9999);
        assertEquals("audioTrackUnderrunDelta=3 bufferReprimeCount=0 serverInterruptedCount=0"
                + " shortWriteCount=0 routedDeviceType=unknown", metrics.debugLine());
    }
    @Test public void reviewReceiptCannotClaimCommit() throws Exception {
        var review=VoiceToolReceipt.needsReview("update_or_cancel_task");
        assertEquals("needs_review",review.getString("status"));
        assertFalse(review.getBoolean("committed"));
        assertFalse(review.has("count"));
    }

    @Test public void committedReceiptSeparatesStorageFromAlarmAndRejectsZero() throws Exception {
        var receipt=VoiceToolReceipt.committed("create_tasks",1)
            .put("tasks",new org.json.JSONArray().put(new org.json.JSONObject().put("alarm","inexact")));
        assertEquals("committed",receipt.getString("status"));
        assertTrue(receipt.getBoolean("committed"));
        assertEquals("create_tasks",receipt.getString("operation"));
        assertEquals("inexact",receipt.getJSONArray("tasks").getJSONObject(0).getString("alarm"));
        assertThrows(IllegalArgumentException.class,()->VoiceToolReceipt.committed("create_tasks",0));
    }

    @Test public void alarmDeliveryIsSeparateFromCommit() {
        assertEquals("exact_scheduled",VoiceToolReceipt.alarmDelivery("exact",true));
        assertEquals("exact_scheduled",VoiceToolReceipt.alarmDelivery("alarm-clock",true));
        assertEquals("inexact_fallback_permission_missing",VoiceToolReceipt.alarmDelivery("inexact",false));
        assertEquals("inexact_fallback",VoiceToolReceipt.alarmDelivery("inexact",true));
        for(String status:java.util.List.of("blocked","failed","unverified")){
            assertEquals("schedule_pending",VoiceToolReceipt.alarmDelivery(status,true));
        }
    }

    @Test public void aMixedBatchNeverClaimsExactDeliveryForEveryTask() {
        assertEquals("schedule_pending",VoiceToolReceipt.batchDelivery(java.util.List.of("exact_scheduled","schedule_pending")));
        assertEquals("inexact_fallback_permission_missing",VoiceToolReceipt.batchDelivery(java.util.List.of("exact_scheduled","inexact_fallback_permission_missing")));
        assertEquals("exact_scheduled",VoiceToolReceipt.batchDelivery(java.util.List.of("exact_scheduled","exact_scheduled")));
    }
}
