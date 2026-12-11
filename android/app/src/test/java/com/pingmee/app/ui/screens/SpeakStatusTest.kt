package com.pingmee.app.ui.screens

import com.pingmee.app.R
import com.pingmee.app.feature.voice.LiveVoiceState
import com.pingmee.app.ui.NativeRoot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeakStatusTest {
    @Test fun statusOnlyInvitesSpeechOnceInputIsReady() {
        val waiting = NativeRoot.Voice(canListen = false)
        assertEquals(R.string.pm_connecting, speakStatusResource(waiting))
        assertEquals(R.string.pm_speak_now, speakStatusResource(waiting.copy(capture = LiveVoiceState.Capture.READY)))
        assertEquals(R.string.pm_speak_listening, speakStatusResource(waiting.copy(capture = LiveVoiceState.Capture.DETECTED)))
    }

    @Test fun listeningPersistsThroughSilenceButNotAfterDisconnect() {
        val quiet = NativeRoot.Voice(canListen = false, capture = LiveVoiceState.Capture.READY, hasMicSignal = true)
        assertEquals(R.string.pm_speak_listening, speakStatusResource(quiet))
        assertEquals(R.string.pm_connecting, speakStatusResource(quiet.copy(capture = LiveVoiceState.Capture.OFF)))
    }

    @Test fun waveformOnlyMovesForMeasuredLevelWhenListening() {
        assertEquals(0f, speakWaveformLevel(0f, true), 0f)
        assertEquals(0f, speakWaveformLevel(.013f, true), 0f)
        assertEquals(0f, speakWaveformLevel(.8f, false), 0f)
        assertEquals(0f, speakWaveformLevel(Float.NaN, true), 0f)
        assertTrue(speakWaveformLevel(.014f, true) > 0f)
        assertTrue(speakWaveformLevel(.08f, true) > speakWaveformLevel(.03f, true))
        assertEquals(1f, speakWaveformLevel(1f, true), 0f)
    }

    @Test fun processingAndPausedMicCannotBeConfusedWithListening() {
        val waiting = NativeRoot.Voice(canListen = false, capture = LiveVoiceState.Capture.DETECTED)
        assertEquals(R.string.pm_checking_reminder, speakStatusResource(waiting.copy(checking = true)))
        assertEquals(R.string.pm_speak_listening, speakStatusResource(waiting.copy(serverChecking = true)))
        assertEquals(R.string.pm_checking_reminder, speakStatusResource(waiting.copy(serverChecking = true, capture = LiveVoiceState.Capture.READY)))
        assertEquals(R.string.pm_speak_mic_paused, speakStatusResource(waiting.copy(capture = LiveVoiceState.Capture.PAUSED)))
    }
}
