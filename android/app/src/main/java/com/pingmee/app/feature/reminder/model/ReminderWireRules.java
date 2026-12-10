package com.pingmee.app.feature.reminder.model;

import java.time.DateTimeException;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;

/** Protocol values and explicit read-only compatibility for stored Build 105 records. */
public final class ReminderWireRules {
    public static final List<String> PRIORITIES=java.util.Collections.unmodifiableList(java.util.Arrays.asList("Low","Normal","High","Urgent"));
    private static final Set<String> ZONES=ZoneId.getAvailableZoneIds();
    private ReminderWireRules(){}

    public static ZoneId zoneOrNull(String raw){
        return raw!=null&&!raw.trim().isEmpty()&&ZONES.contains(raw)?ZoneId.of(raw):null;
    }
    public static ZoneId storedZone(String raw){
        ZoneId zone=zoneOrNull(raw);
        return zone==null?ZoneId.systemDefault():zone;
    }
    public static Instant instantOrNull(String raw){
        if(raw==null||raw.trim().isEmpty())return null;
        try{return Instant.parse(raw);}catch(DateTimeException invalid){return null;}
    }
    public static boolean isPriority(String raw){return raw!=null&&PRIORITIES.contains(raw);}
    public static String storedPriority(String raw){
        if("Important".equals(raw))return "High";
        return isPriority(raw)?raw:"Normal";
    }
}
