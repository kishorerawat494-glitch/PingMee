package com.pingmee.app.ui.screens

import com.pingmee.app.R
import com.pingmee.app.feature.voice.LiveVoiceState
import com.pingmee.app.ui.NativeRoot
import org.junit.Assert.assertEquals
import org.junit.Test

class SpeakStatusTest {
    @Test fun statusOnlyInvitesSpeechOnceInputIsReady() {
        val waiting = NativeRoot.Voice(canListen = false)
        assertEquals(R.string.pm_connecting, speakStatusResource(waiting))
        assertEquals(R.string.pm_speak_now, speakStatusResource(waiting.copy(capture = LiveVoiceState.Capture.READY)))
        assertEquals(R.string.pm_speak_signal_detected, speakStatusResource(waiting.copy(capture = LiveVoiceState.Capture.DETECTED)))
    }

    @Test fun processingAndPausedMicCannotBeConfusedWithListening() {
        val waiting = NativeRoot.Voice(canListen = false, capture = LiveVoiceState.Capture.DETECTED)
        assertEquals(R.string.pm_checking_reminder, speakStatusResource(waiting.copy(checking = true)))
        assertEquals(R.string.pm_speak_signal_detected, speakStatusResource(waiting.copy(serverChecking = true)))
        assertEquals(R.string.pm_checking_reminder, speakStatusResource(waiting.copy(serverChecking = true, capture = LiveVoiceState.Capture.READY)))
        assertEquals(R.string.pm_speak_mic_paused, speakStatusResource(waiting.copy(capture = LiveVoiceState.Capture.PAUSED)))
    }
}
