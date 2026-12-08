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
        Set<Voice> voices = tts.getVoices();
        if (voices == null) return false;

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
                .comparingInt((Voice voice) -> voice.getName().equals(preferred) ? 0 : 1)
                .thenComparingInt(voice -> localeRank(locale, voice.getLocale()))
                .thenComparing(Comparator.comparingInt(Voice::getQuality).reversed())
                .thenComparingInt(Voice::getLatency)
                .thenComparing(Voice::getName));

        for (Voice voice : eligible) {
            if (tts.setVoice(voice) == TextToSpeech.SUCCESS) return true;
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
        double rate = Double.isFinite(preferredRate) ? preferredRate : 0.95;
        tts.setSpeechRate((float) Math.max(0.75, Math.min(1.25, rate)));
        tts.setPitch(assistantReply ? 0.96f : 1f);
        if (!assistantReply) return null;

        Bundle params = new Bundle();
        params.putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 0.82f);
        return params;
    }
}
