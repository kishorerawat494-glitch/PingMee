package com.remindai.mvp;

import java.time.*;

public class RulesSmoke {
    private static void check(boolean v,String name){if(!v)throw new AssertionError(name);}
    private static long ms(String value,ZoneId zone){return LocalDateTime.parse(value).atZone(zone).toInstant().toEpochMilli();}
    public static void main(String[] args){
        ZoneId ist=ZoneId.of("Asia/Kolkata");
        ZonedDateTime now=LocalDateTime.parse("2026-12-06T09:30").atZone(ist);
        var clear=SmartPlanner.analyse("Bhai kal shaam 8 baje Maa ko call karna hai",now);
        check(clear.direct&&clear.title.equals("Maa ko call")&&clear.time.equals(LocalTime.of(20,0)),"Hinglish reminder");
        var ambiguous=SmartPlanner.analyse("Kal 8 baje Maa ko call karna hai",now);
        check(ambiguous.kind.equals("clarify")&&ambiguous.direct&&ambiguous.choices.get(1).equals(LocalTime.of(20,0)),"AM/PM on clear request");
        var tentative=SmartPlanner.analyse("Maybe tomorrow at 8 call Maa?",now);
        check(tentative.kind.equals("clarify")&&!tentative.direct,"Tentative reminder does not auto-save");
        var multiline=SmartPlanner.analyse("Remind me tomorrow at 8 pm\ncall Maa",now);
        check(!multiline.direct,"Multiline request requires review");
        check(SmartPlanner.analyse("Plan my exam revision",now).steps.size()==4,"Offline study checklist");
        check(SmartPlanner.analyse("Plan my software migration",now).kind.equals("message"),"No filler checklist for unsupported topic");
        long anniversary=ms("2026-12-07T10:00",ist);
        check(PlanRules.eventAlert(anniversary,3,ist.getId(),now.toInstant().toEpochMilli(),true)==ms("2027-12-04T10:00",ist),"Annual lead time rolls forward");
        check(PlanRules.eventAlert(anniversary,3,ist.getId(),now.toInstant().toEpochMilli(),false)==ms("2026-12-04T10:00",ist),"One-off alert stays in the past");
        long monthly=ms("2026-01-31T08:00",ist),feb=ms("2026-02-28T08:00",ist);
        check(PlanRules.sameWallTime(feb,ist.getId(),LocalDateTime.parse("2026-02-28T08:00")),"Unchanged displayed schedule");
        check(PlanRules.next(monthly,"Monthly",ist.getId(),feb)==ms("2026-03-31T08:00",ist),"Monthly anchor stays on 31st");
        check(PlanRules.eventAlert(ms("2024-02-29T09:00",ist),0,ist.getId(),ms("2026-02-01T09:00",ist),true)==ms("2026-02-28T09:00",ist),"Leap year event clamp");
        System.out.println("Native planner and calendar rules passed.");
    }
}
