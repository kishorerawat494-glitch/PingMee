package com.pingmee.app.feature.voice;

import android.os.Bundle;
import android.speech.tts.TextToSpeech;
import android.speech.tts.Voice;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Locale;
import java.util.Set;

/** A calmer speech profile for the assistant, using installed device voices only. */
public final class SoftSpeech {
    private SoftSpeech() {}

    public static boolean selectVoice(TextToSpeech tts, Locale locale, String preferred) {
        return selectVoice(tts,locale,preferred,"Auto");
    }
    public static boolean selectVoice(TextToSpeech tts, Locale locale, String preferred, String style) {
        Set<Voice> voices = tts.getVoices();
        if (voices == null || locale == null) return false;

        ArrayList<Voice> eligible = new ArrayList<>();
        for (Voice voice : voices) {
            if (!voice.isNetworkConnectionRequired()
                    && locale.getLanguage().equals(voice.getLocale().getLanguage())
                    && (voice.getFeatures() == null || !voice.getFeatures().contains(
                            TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED))) {
                eligible.add(voice);
            }
        }

        // Never silently substitute a cloud voice or a different language. Preserve
        // the chosen voice when it supports this language; then prefer the accent.
        eligible.sort(Comparator
                .comparingInt((Voice voice) -> VoicePreferenceRules.matchesStyle(voice.getName(),style) ? 0 : 1)
                .thenComparingInt(voice -> voice.getName().equals(preferred) ? 0 : 1)
                .thenComparingInt(voice -> localeRank(locale, voice.getLocale()))
                .thenComparing(Comparator.comparingInt(Voice::getQuality).reversed())
                .thenComparingInt(Voice::getLatency)
                .thenComparing(Voice::getName));

        for (Voice voice : eligible) {
            try { if (tts.setVoice(voice) == TextToSpeech.SUCCESS) return true; }
            catch (RuntimeException unavailable) { /* Try the next installed same-language voice. */ }
        }
        return false;
    }

    private static int localeRank(Locale preferred, Locale candidate) {
        if (preferred.equals(candidate)) return 0;
        String script = preferred.getScript();
        if (!script.isEmpty() && !candidate.getScript().isEmpty()
                && !script.equals(candidate.getScript())) return 3;
        if (!preferred.getCountry().isEmpty()
                && preferred.getCountry().equals(candidate.getCountry())) return 1;
        return 2;
    }

    public static Bundle configure(TextToSpeech tts, double preferredRate, boolean assistantReply) {
        float rate=VoicePreferenceRules.rate(preferredRate);
        tts.setSpeechRate(assistantReply?Math.max(0.75f,rate*0.97f):rate);
        tts.setPitch(1f);
        if (!assistantReply) return null;

        Bundle params = new Bundle();
        params.putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 0.92f);
        return params;
    }
}
