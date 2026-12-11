package com.pingmee.app.feature.voice;

/** Smooths on-device input level for feedback; contains no audio or transcript. */
final class SpeakInputFeedback {
    static final float SIGNAL_FLOOR = 0.014f;
    private static final long HOLD_MS = 700;
    private long lastSignalAt = Long.MIN_VALUE;

    LiveVoiceState.Capture sample(float level, long now) {
        if (Float.isFinite(level) && level >= SIGNAL_FLOOR) lastSignalAt = now;
        return lastSignalAt != Long.MIN_VALUE && now >= lastSignalAt && now - lastSignalAt < HOLD_MS
                ? LiveVoiceState.Capture.DETECTED : LiveVoiceState.Capture.READY;
    }

    LiveVoiceState.Capture pause() {
        lastSignalAt = Long.MIN_VALUE;
        return LiveVoiceState.Capture.PAUSED;
    }
}
