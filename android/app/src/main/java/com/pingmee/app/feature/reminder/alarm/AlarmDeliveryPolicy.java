package com.pingmee.app.feature.reminder.alarm;

/** Decisions shared between the due notification and save feedback. No Android dependencies. */
final class AlarmDeliveryPolicy {
    static final String FULL_SCREEN = "full-screen";
    static final String PERMISSION_REQUIRED = "full-screen-permission";
    static final String CHANNEL_TOO_QUIET = "alarm-channel-low";
    static final String STANDARD = "standard";

    private AlarmDeliveryPolicy() {}

    static String presentation(boolean alarm, boolean permission, boolean highImportance) {
        if (!alarm) return STANDARD;
        if (!permission) return PERMISSION_REQUIRED;
        return highImportance ? FULL_SCREEN : CHANNEL_TOO_QUIET;
    }

    // Fail closed when lock state is unavailable. A dedicated alarm window may
    // stay visible across a relock, so its content is always private.
    static boolean redactTitle(boolean privateWindow, boolean keyguardAvailable,
                               boolean keyguardLocked, boolean deviceLocked) {
        return privateWindow || !keyguardAvailable || keyguardLocked || deviceLocked;
    }

    // User actions must remain attached to the occurrence that offered them.
    // Scheduler PendingIntents deliberately keep a stable identity for cancel/re-arm.
    static String target(long id, int revision, boolean userAction) {
        return userAction ? id + "/" + revision : Long.toString(id);
    }
}
