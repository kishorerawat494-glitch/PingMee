package com.pingmee.app.feature.voice;

import org.json.*;
import java.time.*;
import java.util.*;

public final class StructuredVoicePlanSmoke {
    private static final ZoneId IST=ZoneId.of("Asia/Kolkata");
    private static final Instant NOW=Instant.parse("2026-12-10T06:30:00Z");
    private static int checks;
    private static void check(boolean ok){if(!ok)throw new AssertionError("Check "+(checks+1));checks++;}
    private static void rejects(Runnable r){boolean rejected=false;try{r.run();}catch(IllegalArgumentException|DateTimeException e){rejected=true;}check(rejected);}
    private static JSONObject task(String title,String day,String time,String zone) {
        return new JSONObject().put("title",title).put("due_date",day).put("due_time",time)
            .put("timezone",zone).put("repeat_rule","Once").put("priority","Normal")
            .put("category","Personal").put("language","en-IN").put("notes","");
    }
    private static JSONObject batch(JSONObject... items){return new JSONObject().put("tasks",new JSONArray(Arrays.asList(items)));}
    public static void main(String[] a){
        var medicine=task("take medicine","2026-12-11","08:00",IST.getId());
        var call=task("call Mom","2026-12-11","08:00",IST.getId());
        rejects(()->StructuredVoicePlan.tasks(batch(task("legacy","2026-12-11","08:00",IST.getId()).put("priority","Important")),IST,NOW));
        var one=StructuredVoicePlan.tasks(batch(medicine),IST,NOW);
        check(one.get(0).due()==Instant.parse("2026-12-11T02:30:00Z").toEpochMilli());
        var local=NOW.atZone(IST);
        check(StructuredVoicePlan.grounded(one,"Remind me to take medicine tomorrow at 8 am",local));
        check(!StructuredVoicePlan.grounded(one,"Remind me to take medicine tomorrow at 8",local));
        check(!StructuredVoicePlan.grounded(one,"Remind me to take medicine tomorrow at 8 pm",local));
        check(!StructuredVoicePlan.grounded(one,"Remind me to take vitamins tomorrow at 8 am",local));
        check(!StructuredVoicePlan.grounded(one,"Remind me to take medicine tomorrow at 8 am as an example",local));
        check(!StructuredVoicePlan.grounded(one,"Do not remind me to take medicine tomorrow at 8 am",local));
        var two=StructuredVoicePlan.tasks(batch(medicine,call),IST,NOW);
        check(two.size()==2&&two.get(0).due()==two.get(1).due());
        check(StructuredVoicePlan.grounded(two,"Remind me to take medicine tomorrow at 8 am and then call Mom tomorrow at 8 am",local));
        check(!StructuredVoicePlan.grounded(two,"Remind me to take medicine tomorrow at 8 am",local));
        rejects(()->StructuredVoicePlan.tasks(batch(medicine,medicine),IST,NOW));
        rejects(()->StructuredVoicePlan.tasks(batch(medicine,call,medicine,call,medicine,call,medicine),IST,NOW));
        rejects(()->StructuredVoicePlan.tasks(batch(),IST,NOW));
        rejects(()->StructuredVoicePlan.tasks(batch(task("invalid","2026-02-30","08:00",IST.getId())),IST,NOW));
        rejects(()->StructuredVoicePlan.tasks(batch(task("invalid","2026-12-11","99:00",IST.getId())),IST,NOW));
        rejects(()->StructuredVoicePlan.tasks(batch(task("invalid","2026-12-11","08:00","UTC")),IST,NOW));
        rejects(()->StructuredVoicePlan.tasks(batch(task("invalid","2026-12-09","08:00",IST.getId())),IST,NOW));
        rejects(()->StructuredVoicePlan.tasks(batch(task("invalid","2026-12-11","08:00",IST.getId()).put("owner","another")),IST,NOW));
        var ny=ZoneId.of("America/New_York");var before=Instant.parse("2026-01-01T00:00:00Z");
        rejects(()->StructuredVoicePlan.resolve(LocalDate.parse("2026-03-08"),LocalTime.parse("02:30"),ny,before));
        rejects(()->StructuredVoicePlan.resolve(LocalDate.parse("2026-11-01"),LocalTime.parse("01:30"),ny,before));
        var question=StructuredVoicePlan.clarification(new JSONObject("{\"question\":\"Subah ya shaam?\",\"missing_fields\":[\"time\"],\"language\":\"hi-IN\"}"));
        check(question.fields().equals(List.of("time")));
        rejects(()->StructuredVoicePlan.clarification(new JSONObject("{\"question\":\"Password?\",\"missing_fields\":[\"password\"],\"language\":\"en\"}")));
        check("cancel".equals(StructuredVoicePlan.change(new JSONObject("{\"action\":\"cancel\",\"target_query\":\"Lunch\"}")).action()));
        rejects(()->StructuredVoicePlan.change(new JSONObject("{\"action\":\"cancel\",\"target_query\":\"Lunch\",\"updated_title\":\"Dinner\"}")));
        rejects(()->StructuredVoicePlan.change(new JSONObject("{\"action\":\"update\",\"target_query\":\"Lunch\"}")));
        VoiceToolLedger ledger=new VoiceToolLedger(2);
        check(ledger.record("g1")==VoiceToolLedger.Decision.NEW);
        check(ledger.record("g1")==VoiceToolLedger.Decision.DUPLICATE);
        check(ledger.record("g2")==VoiceToolLedger.Decision.NEW);
        check(ledger.record("g3")==VoiceToolLedger.Decision.REJECTED);
        System.out.println("Structured voice fixture passed: "+checks+" assertions");
    }
}
