package com.pingmee.app.feature.voice;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import java.time.*;
import static org.junit.Assert.*;

public final class StructuredVoicePlanClockTest {
    private static final ZoneId INDIA=ZoneId.of("Asia/Kolkata");
    private static final ZonedDateTime NOW=ZonedDateTime.of(2026,12,11,8,0,0,0,INDIA);
    private static JSONObject draft(String zone,String day,String clock,String title) throws org.json.JSONException {
        return new JSONObject().put("tasks",new JSONArray().put(new JSONObject()
            .put("title",title).put("due_date",day).put("due_time",clock).put("timezone",zone)
            .put("repeat_rule","Once").put("priority","Normal").put("category","Personal")
            .put("language","hi").put("notes","")));
    }

    @Test public void hindiGenericAlarmUsesNextDayWhenTodayHasPassed() throws Exception {
        String speech="दो एएम का अलार्म सेटअप करो।";
        var result=StructuredVoicePlan.tasksForVoice(draft(INDIA.getId(),"2026-12-11","02:00","अलार्म"),
            INDIA,NOW.toInstant(),speech,NOW);
        assertEquals(LocalDate.of(2026,12,12),result.get(0).date());
        assertEquals(LocalTime.of(2,0),result.get(0).time());
        assertTrue(StructuredVoicePlan.grounded(result,speech,NOW));
    }

    @Test public void stillUpcomingClockUsesTodayInsteadOfStaleModelProposal() throws Exception {
        String speech="Remind me to call Mum at 2 PM";
        var result=StructuredVoicePlan.tasksForVoice(draft(INDIA.getId(),"2026-12-12","14:00","Call Mum"),
            INDIA,NOW.toInstant(),speech,NOW);
        assertEquals(NOW.toLocalDate(),result.get(0).date());
        assertTrue(StructuredVoicePlan.grounded(result,speech,NOW));
    }

    @Test public void explicitTodayNeverRollsForward() throws Exception {
        String speech="Remind me to call Mum today at 2 AM";
        assertThrows(IllegalArgumentException.class,()->StructuredVoicePlan.tasksForVoice(
            draft(INDIA.getId(),"2026-12-11","02:00","Call Mum"),INDIA,NOW.toInstant(),speech,NOW));
        var next=StructuredVoicePlan.tasksForVoice(draft(INDIA.getId(),"2026-12-12","02:00","Call Mum"),
            INDIA,NOW.toInstant(),speech,NOW);
        assertFalse(StructuredVoicePlan.grounded(next,speech,NOW));
    }

    @Test public void ambiguityAndWeekdayCannotBeSilentlyTreatedAsUndated() throws Exception {
        var next=StructuredVoicePlan.tasks(draft(INDIA.getId(),"2026-12-12","02:00","Call Mum"),
            INDIA,NOW.toInstant());
        for(String speech:new String[]{"Remind me to call Mum at 2","Remind me to call Mum at 2 AM Monday",
            "Maybe remind me to call Mum at 2 AM","Remind me not to call Mum at 2 AM"})
            assertFalse(speech,StructuredVoicePlan.grounded(next,speech,NOW));
    }

    @Test public void daylightSavingGapIsNotAutomaticallyMovedToAnotherDay() throws Exception {
        ZoneId zone=ZoneId.of("America/New_York");
        var now=ZonedDateTime.of(2026,3,8,0,30,0,0,zone);
        String speech="Set an alarm for 2:30 AM";
        var result=StructuredVoicePlan.tasksForVoice(draft(zone.getId(),"2026-03-09","02:30","Alarm"),
            zone,now.toInstant(),speech,now);
        assertFalse(StructuredVoicePlan.grounded(result,speech,now));
        assertThrows(IllegalArgumentException.class,()-> StructuredVoicePlan.tasksForVoice(
            draft(zone.getId(),"2026-03-08","02:30","Alarm"),zone,now.toInstant(),speech,now));
    }

    @Test public void actualToolTimeMustStillMatchTheSpokenClock() throws Exception {
        String speech="Remind me to call Mum at 2 AM";
        var result=StructuredVoicePlan.tasksForVoice(draft(INDIA.getId(),"2026-12-12","03:00","Call Mum"),
            INDIA,NOW.toInstant(),speech,NOW);
        assertFalse(StructuredVoicePlan.grounded(result,speech,NOW));
    }

    @Test public void hindiAlarmNormalizesOnlyTheSpokenClockDigits() throws Exception {
        for(String speech : new String[]{"२:३० एएम का अलार्म सेटअप करो।","٢:٣٠ एएम का अलार्म सेटअप करो।"}){
            var result=StructuredVoicePlan.tasksForVoice(draft(INDIA.getId(),"2026-12-11","02:30","अलार्म"),
                INDIA,NOW.toInstant(),speech,NOW);
            assertEquals(LocalDate.of(2026,12,12),result.get(0).date());
            assertTrue(StructuredVoicePlan.grounded(result,speech,NOW));
        }
    }
}
