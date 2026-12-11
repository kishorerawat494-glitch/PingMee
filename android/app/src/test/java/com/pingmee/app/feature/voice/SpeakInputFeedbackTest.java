package com.pingmee.app.feature.voice;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class SpeakInputFeedbackTest {
    @Test public void silenceIsReadyAndARecentSignalIsHeldAcrossShortPauses() {
        var feedback = new SpeakInputFeedback();
        assertEquals(LiveVoiceState.Capture.READY, feedback.sample(0.001f, 0));
        assertEquals(LiveVoiceState.Capture.DETECTED, feedback.sample(0.020f, 100));
        assertEquals(LiveVoiceState.Capture.DETECTED, feedback.sample(0f, 600));
        assertEquals(LiveVoiceState.Capture.READY, feedback.sample(0f, 800));
    }

    @Test public void gatedInputDropsThePreviousSignalAndResumesWithFreshAudio() {
        var feedback = new SpeakInputFeedback();
        assertEquals(LiveVoiceState.Capture.DETECTED, feedback.sample(0.020f, 100));
        assertEquals(LiveVoiceState.Capture.PAUSED, feedback.pause());
        assertEquals(LiveVoiceState.Capture.READY, feedback.sample(0f, 200));
        assertEquals(LiveVoiceState.Capture.DETECTED, feedback.sample(0.030f, 300));
    }

    @Test public void invalidAmplitudeCannotTriggerDetection() {
        var feedback = new SpeakInputFeedback();
        assertEquals(LiveVoiceState.Capture.READY, feedback.sample(Float.NaN, 1));
        assertEquals(LiveVoiceState.Capture.READY, feedback.sample(Float.POSITIVE_INFINITY, 2));
    }
}
