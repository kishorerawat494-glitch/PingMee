package com.pingmee.app.feature.reminder.data;

import java.time.*;
import java.util.List;
import static com.pingmee.app.feature.reminder.data.Ws08SchedulePolicy.*;

public final class NativeReschedulePolicySmoke {
    static final String Z="Asia/Kolkata";
    static int passed;
    static long at(String local,String zone){return LocalDateTime.parse(local).atZone(ZoneId.of(zone)).toInstant().toEpochMilli();}
    static long at(String local){return at(local,Z);}
    static void check(boolean ok){if(!ok)throw new AssertionError("reschedule "+(passed+1));passed++;}
    static Row row(long id,String date,String repeat,String state,String kind,int lead){
        return new Row(id,at(date),at(date),repeat,Z,state,kind,lead);
    }
    static boolean allowed(String when,String repeat,List<Row> busy){
        return available(9,at(when),at(when),repeat,Z,busy,at("2026-12-10T08:00"));
    }
    public static void main(String[] args){
        Row appointment=row(1,"2026-12-11T09:00","Once","pending","",0);
        check(!allowed("2026-12-11T08:45","Once",List.of(appointment)));
        check(allowed("2026-12-11T08:30","Once",List.of(appointment)));
        check(allowed("2026-12-11T09:30","Once",List.of(appointment)));
        check(!allowed("2026-12-11T09:00","Once",List.of(appointment)));
        check(!allowed("2026-12-10T08:00","Once",List.of()));
        check(allowed("2026-12-11T09:00","Once",List.of(row(1,"2026-12-11T09:00","Once","done","",0))));
        check(!allowed("2026-12-11T09:00","Once",List.of(row(1,"2026-12-10T09:00","Daily","pending","",0))));
        check(!allowed("2026-12-11T09:00","Weekly",List.of(row(1,"2026-12-18T09:00","Once","pending","",0))));
        check(!allowed("2026-12-11T09:00","Once",List.of(row(1,"2026-12-10T09:00","Once","pending","Birthday",1))));
        check(allowed("2026-12-11T09:00","Once",List.of(row(9,"2026-12-11T09:00","Once","pending","",0))));
        String n="America/New_York";
        long fold=at("2026-11-01T01:30",n);
        check(!available(9,fold,fold,"Once",n,List.of(),at("2026-10-31T12:00",n)));
        long valid=at("2026-11-01T08:00",n);
        check(available(9,valid,valid,"Once",n,List.of(),at("2026-10-31T12:00",n)));
        System.out.println("PASS: "+passed+" scheduling gate assertions");
    }
}
