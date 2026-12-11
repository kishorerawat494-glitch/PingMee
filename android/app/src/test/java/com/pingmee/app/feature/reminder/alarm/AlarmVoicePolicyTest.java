package com.pingmee.app.feature.reminder.alarm;

import org.junit.Test;
import static org.junit.Assert.*;

public final class AlarmVoicePolicyTest {
    @Test public void callsSilentOrVibrateDndAndDisabledAudioAreVisualOnly() {
        assertTrue(AlarmVoicePolicy.canSound(false,false,false,true));
        assertFalse(AlarmVoicePolicy.canSound(true,false,false,true));
        assertFalse(AlarmVoicePolicy.canSound(false,true,false,true));
        assertFalse(AlarmVoicePolicy.canSound(false,false,true,true));
        assertFalse(AlarmVoicePolicy.canSound(false,false,false,false));
        assertEquals(AlarmVoicePolicy.Step.VISUAL,AlarmVoicePolicy.first(false,false,true,true,true));
    }

    @Test public void ttsUsesUnlockedNativeAnnouncementThenSameLanguageClipThenChime() {
        assertEquals(AlarmVoicePolicy.Step.TEXT_TO_SPEECH,AlarmVoicePolicy.first(true,false,false,true,false));
        assertEquals(AlarmVoicePolicy.Step.PACKAGED,AlarmVoicePolicy.fallback(true));
        assertEquals(AlarmVoicePolicy.Step.CHIME,AlarmVoicePolicy.fallback(false));
        assertEquals("hi",AlarmVoicePolicy.packagedLanguage("hi-IN"));
        assertEquals("ru",AlarmVoicePolicy.packagedLanguage("ru-RU"));
        assertEquals("en",AlarmVoicePolicy.packagedLanguage("en-IN"));
        for(String tag:new String[]{"ta-IN","te-IN","mr-IN","bn-IN","gu-IN","kn-IN","ml-IN","pa-IN","es-MX","ja-JP"})
            assertEquals("",AlarmVoicePolicy.packagedLanguage(tag));
    }

    @Test public void lockedTypePreferenceDoesNotAllowPrivateAnnouncement() {
        assertEquals(AlarmVoicePolicy.Step.CHIME,AlarmVoicePolicy.first(true,true,false,true,true));
        assertEquals(AlarmVoicePolicy.Step.PACKAGED,AlarmVoicePolicy.first(true,true,true,true,true));
        assertEquals(AlarmVoicePolicy.Step.CHIME,AlarmVoicePolicy.first(true,true,true,true,false));
    }

    @Test public void reconciliationNeverReplaysStaleOccurrencesButKeepsFutureOnes() {
        assertTrue(AlarmVoicePolicy.missed(9999,10000,true));
        assertTrue(AlarmVoicePolicy.missed(8999,319000,false));
        assertFalse(AlarmVoicePolicy.missed(10000,10000,true));
        assertFalse(AlarmVoicePolicy.missed(10001,10000,false));
    }
}
