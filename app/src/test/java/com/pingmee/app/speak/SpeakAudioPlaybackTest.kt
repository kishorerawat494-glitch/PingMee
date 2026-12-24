package com.pingmee.app.speak

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeakAudioPlaybackTest {
    @Test fun verifiedAudioBoundaryDropsPreReceiptAndPendingAudio() {
        assertFalse(speakAudioPermitted(false, 0, 12, 11))
        assertFalse(speakAudioPermitted(true, 1, 12, 11))
        assertFalse(speakAudioPermitted(true, 0, 10, 11))
        assertFalse(speakAudioPermitted(true, 0, 11, 11))
        assertTrue(speakAudioPermitted(true, 0, 12, 11))
    }

    @Test fun shortFinalClipCanStartBelowNormalJitterThreshold() {
        assertEquals(3840, speakShortClipThreshold(3840, 4800))
        assertEquals(1200, speakShortClipThreshold(3840, 1200))
        assertEquals(1, speakShortClipThreshold(3840, 0))
    }

    @Test fun pcmOutputLevelIsBoundedAndDoesNotModifySource() {
        val pcm = byteArrayOf(0, 16, 0, -16, 0, 16, 0, -16)
        val original = pcm.copyOf()
        assertTrue(speakPcmOutputLevel(pcm, 0, pcm.size) in 0.9f..1f)
        assertTrue(original.contentEquals(pcm))
        assertEquals(0f, speakPcmOutputLevel(ByteArray(20), 0, 20), 0f)
        assertEquals(0f, speakPcmOutputLevel(byteArrayOf(0, 16, 0, 16), 0, 4), 0f)
        assertEquals(0f, speakPcmOutputLevel(pcm, -2, 4), 0f)
        assertEquals(0f, speakPcmOutputLevel(pcm, 4, 8), 0f)
    }
}
