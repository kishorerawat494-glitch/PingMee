package com.pingmee.app.feature.reminder.alarm;

import java.util.Locale;
import java.util.Set;

/** Android-independent policy shared by the alarm notification and playback paths. */
final class AlarmVoicePolicy {
    enum Step { TEXT_TO_SPEECH, PACKAGED, CHIME, VISUAL }
    private static final Set<String> PACKAGED = Set.of("en", "hi", "ru");

    static boolean canSound(boolean inCall, boolean silentOrVibrate, boolean dnd, boolean audioEnabled) {
        return !inCall && !silentOrVibrate && !dnd && audioEnabled;
    }

    static Step first(boolean canSound, boolean locked, boolean speakTypeWhenLocked,
                      boolean hasText, boolean packaged) {
        if (!canSound) return Step.VISUAL;
        // The existing preference is permission to speak the reminder TYPE, never private task text.
        if (locked) return speakTypeWhenLocked && packaged ? Step.PACKAGED : Step.CHIME;
        return hasText ? Step.TEXT_TO_SPEECH : fallback(packaged);
    }

    static Step fallback(boolean packaged) {
        return packaged ? Step.PACKAGED : Step.CHIME;
    }

    static String packagedLanguage(String tag) {
        String language = Locale.forLanguageTag(tag == null ? "" : tag).getLanguage();
        return PACKAGED.contains(language) ? language : "";
    }

    static boolean missed(long due, long now, boolean systemEvent) {
        return due < now && (systemEvent || due < now - 300_000L);
    }
}
