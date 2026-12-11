package com.pingmee.app.feature.voice;

import com.pingmee.app.feature.reminder.model.ReminderWireRules.Announcement;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import java.time.ZonedDateTime;
import java.util.List;
import static org.junit.Assert.*;

public final class MultilingualAnnouncementTest {
    private static final ZonedDateTime NOW=ZonedDateTime.parse("2026-12-11T08:00+05:30[Asia/Kolkata]");
    @Test public void scriptMatchesLanguageAndKeepsLatinForeignNames() {
        for(String[] pair : List.of(
            new String[]{"hi-IN","Asha, दवा लेने का समय हो गया है।"},new String[]{"mr-IN","चहा घेण्याची वेळ झाली."},
            new String[]{"ta-IN","தேநீர் குடிக்கும் நேரம்."},new String[]{"te-IN","మందు తీసుకునే సమయం."},
            new String[]{"bn-IN","ওষুধ খাওয়ার সময় হয়েছে।"},new String[]{"gu-IN","દવા લેવાનો સમય છે."},
            new String[]{"kn-IN","ಔಷಧಿ ತೆಗೆದುಕೊಳ್ಳುವ ಸಮಯ."},new String[]{"ml-IN","മരുന്ന് കഴിക്കേണ്ട സമയം."},
            new String[]{"pa-IN","ਦਵਾਈ ਲੈਣ ਦਾ ਸਮਾਂ ਹੈ।"},new String[]{"es-ES","Es hora de llamar a mamá."},
            new String[]{"ja-JP","お茶を飲む時間です。"},new String[]{"ar","حان وقت الدواء."})){
            assertEquals(pair[1],new Announcement(pair[0],pair[1]).text());
        }
        assertThrows(IllegalArgumentException.class,()->new Announcement("hi-IN","Dawa lene ka samay"));
        assertThrows(IllegalArgumentException.class,()->new Announcement("ta-IN","দুধ খাও"));
        assertThrows(IllegalArgumentException.class,()->new Announcement("und","Hello"));
        assertThrows(IllegalArgumentException.class,()->new Announcement("es","a".repeat(241)));
        assertThrows(IllegalArgumentException.class,()->new Announcement("es","Hora\nTé"));
    }

    private static JSONObject task(String title,String lang,String text,String hour) throws Exception {
        return new JSONObject().put("tasks",new JSONArray().put(new JSONObject()
            .put("title",title).put("due_date","2026-12-11").put("due_time",hour).put("timezone","Asia/Kolkata")
            .put("repeat_rule","Once").put("priority","Normal").put("category","Personal")
            .put("language",lang).put("notes","").put("announcement_text",text)));
    }

    @Test public void regionalTitleAndClockCanBeGroundedWithoutGuessingPastOrAmbiguousTime() throws Exception {
        var args=task("தேநீர் குடி","ta-IN","தேநீர் குடிக்கும் நேரம்.","19:30");
        var found=StructuredVoicePlan.tasksForVoice(args,NOW.getZone(),NOW.toInstant(),"நினைவூட்டு: தேநீர் குடி; 2026-12-11 19:30",NOW);
        StructuredVoicePlan.requireAnnouncements(found);
        assertTrue(StructuredVoicePlan.grounded(found,"நினைவூட்டு: தேநீர் குடி; 2026-12-11 19:30",NOW));
        assertFalse(StructuredVoicePlan.grounded(found,"நினைவூட்டு: தேநீர் குடி; 2026-12-11 18:30",NOW));
        var es=StructuredVoicePlan.tasks(task("llamar a mamá","es-ES","Es hora de llamar a mamá.","19:30"),NOW.getZone(),NOW.toInstant());
        assertTrue(StructuredVoicePlan.grounded(es,"Recuérdame llamar a mamá a las 19:30",NOW));
        assertFalse(StructuredVoicePlan.grounded(es,"Recuérdame llamar a mamá a las 07:30",NOW));
    }

    @Test public void updatesRequireBothFieldsAndOnlyAcceptThemForUpdates() throws Exception {
        var changed=new JSONObject().put("action","update").put("target_query","tea")
            .put("updated_language","ja-JP").put("updated_announcement_text","お茶を飲む時間です。");
        assertEquals("ja-JP",StructuredVoicePlan.change(changed).updatedAnnouncement().language());
        changed.put("action","cancel");
        assertThrows(IllegalArgumentException.class,()->StructuredVoicePlan.change(changed));
        changed.put("action","update").remove("updated_language");
        assertThrows(Exception.class,()->StructuredVoicePlan.change(changed));
    }
}
