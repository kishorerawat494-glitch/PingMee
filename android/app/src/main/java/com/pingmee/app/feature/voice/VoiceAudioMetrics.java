package com.pingmee.app.feature.voice;

/** Thread-safe, in-memory diagnostics for one Speak session. No audio or device identifiers. */
final class VoiceAudioMetrics {
    private long audioTrackUnderrunDelta;
    private long bufferReprimeCount;
    private long serverInterruptedCount;
    private long shortWriteCount;
    private int lastUnderrunCount = -1;
    private String routedDeviceType = "unknown";

    /** Sample a single AudioTrack's cumulative count and its current AudioDeviceInfo type. */
    synchronized void observeAudioTrack(int underrunCount, int deviceType) {
        if (underrunCount >= 0) {
            if (lastUnderrunCount >= 0 && underrunCount >= lastUnderrunCount) {
                audioTrackUnderrunDelta += (long) underrunCount - lastUnderrunCount;
            }
            lastUnderrunCount = underrunCount;
        }
        routedDeviceType = routeCategory(deviceType);
    }

    synchronized void audioTrackReleased() {
        lastUnderrunCount = -1;
        routedDeviceType = "unknown";
    }

    synchronized void recordBufferReprime() { bufferReprimeCount++; }
    synchronized void recordServerInterrupted() { serverInterruptedCount++; }
    synchronized void recordShortWrite() { shortWriteCount++; }

    synchronized String debugLine() {
        return "audioTrackUnderrunDelta=" + audioTrackUnderrunDelta
                + " bufferReprimeCount=" + bufferReprimeCount
                + " serverInterruptedCount=" + serverInterruptedCount
                + " shortWriteCount=" + shortWriteCount
                + " routedDeviceType=" + routedDeviceType;
    }

    private static String routeCategory(int deviceType) {
        // AudioDeviceInfo.TYPE_* values. Keep only coarse route categories in diagnostics.
        return switch (deviceType) {
            case 1 -> "earpiece"; // BUILTIN_EARPIECE
            case 2, 24 -> "speaker"; // BUILTIN_SPEAKER, BUILTIN_SPEAKER_SAFE
            case 7, 8, 26, 27, 30 -> "bluetooth"; // SCO, A2DP, BLE_HEADSET, BLE_SPEAKER, BLE_BROADCAST
            case 3, 4, 22 -> "wired"; // WIRED_HEADSET, WIRED_HEADPHONES, USB_HEADSET
            default -> "unknown";
        };
    }
}
