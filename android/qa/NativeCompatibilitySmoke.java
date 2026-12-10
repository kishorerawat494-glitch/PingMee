package com.pingmee.app.feature.reminder.model;
import com.pingmee.app.feature.reminder.data.PlanRules;
import com.pingmee.app.ui.LocaleRules;
import java.time.*;
import java.util.List;

public final class NativeCompatibilitySmoke {
    private static int checks;
    private static void assertThat(boolean value){if(!value)throw new AssertionError("Compatibility assertion "+(checks+1));checks++;}
    public static void main(String[] args){
        assertThat(ReminderWireRules.storedZone("").equals(ZoneId.systemDefault()));
        assertThat(ReminderWireRules.storedZone(null).equals(ZoneId.systemDefault()));
        assertThat(ReminderWireRules.storedZone("Invalid/Old").equals(ZoneId.systemDefault()));
        assertThat(ReminderWireRules.storedZone("Asia/Kolkata").equals(ZoneId.of("Asia/Kolkata")));
        assertThat(ReminderWireRules.zoneOrNull("Invalid/Old")==null);
        assertThat(ReminderWireRules.zoneOrNull("+05:30")==null);
        assertThat(ReminderWireRules.instantOrNull("not-an-instant")==null);
        assertThat(ReminderWireRules.instantOrNull("2026-12-10T08:00:00Z").equals(Instant.parse("2026-12-10T08:00:00Z")));
        long now=Instant.parse("2026-12-10T08:00:00Z").toEpochMilli();
        assertThat(PlanRules.next(now,"Daily","Unavailable/Legacy",now)>now);
        assertThat(ReminderWireRules.PRIORITIES.equals(List.of("Low","Normal","High","Urgent")));
        assertThat(ReminderWireRules.storedPriority("Important").equals("High"));
        assertThat(!ReminderWireRules.isPriority("Important"));
        assertThat(!ReminderWireRules.isPriority(null));
        assertThat(LocaleRules.primaryLanguage("hi-IN").equals("hi"));
        assertThat(LocaleRules.primaryLanguage("pt-BR,en-US").equals("pt"));
        assertThat(LocaleRules.primaryLanguage("in").equals("id"));
        assertThat(LocaleRules.primaryLanguage("").isEmpty());
        assertThat(LocaleRules.primaryLanguage(null).isEmpty());
        System.out.println("PASS "+checks+" stored-zone, strict parsing, priority and regional-language assertions");
    }
}
