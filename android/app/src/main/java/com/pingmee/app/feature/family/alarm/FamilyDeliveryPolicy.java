package com.pingmee.app.feature.family.alarm;

import java.util.Map;

/** Pure validation used by both Firebase and offline alarm delivery. */
public final class FamilyDeliveryPolicy {
    private FamilyDeliveryPolicy() {}
    public static boolean key(String key){return key!=null&&key.matches("[0-9a-f]{64}");}
    public static boolean owned(String current,String cached){
        return current!=null&&current.matches("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")&&current.equals(cached);
    }
    public static boolean registration(String id){return id!=null&&id.matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");}
    /** A cached alarm belongs to this exact account and scheduled occurrence. */
    public static boolean sameOccurrence(String owner,String cachedOwner,long due,long cachedDue){
        return due>0&&due==cachedDue&&owned(owner,cachedOwner);
    }
    /** A stale snapshot must never move an existing registration backwards. */
    public static boolean acceptsRevision(String cachedId,long cachedRevision,long cachedDue,
                                          String incomingId,long incomingRevision,long incomingDue){
        return cachedRevision<1 || (registration(cachedId)&&cachedId.equals(incomingId)
            && incomingRevision>=cachedRevision && (incomingRevision>cachedRevision||incomingDue==cachedDue));
    }
    /** Clock changes must not rearm an occurrence already delivered. */
    public static boolean shouldDeliver(long now,long due,boolean delivered){
        return due>0&&!delivered&&now>=due;
    }
    public static long snoozeAt(long now){return Math.addExact(now,600_000L);}
    /** Only canonical relationship values from the corresponding authenticated direction are accepted. */
    public static String relation(String value){
        String normalized=value==null?"":value.trim().toLowerCase(java.util.Locale.ROOT);
        return switch(normalized){
            case "father","mother","son","daughter","brother","sister","spouse","parent","child","sibling" -> normalized;
            case "husband","wife" -> "spouse";
            default -> "";
        };
    }
    /** Exact echo distinguishes a matching replay from a no-op for a stale or cancelled task. */
    public static boolean matchingAck(boolean ok,Object applied,Object revision,String delivery,String scheduleMode,
        long requestedRevision,String requestedDelivery,String requestedScheduleMode){
        return ok && applied instanceof Boolean && (revision instanceof Long || revision instanceof Integer)
            && ((Number)revision).longValue()==requestedRevision && requestedDelivery.equals(delivery)
            && (requestedScheduleMode==null?scheduleMode==null||scheduleMode.isEmpty():requestedScheduleMode.equals(scheduleMode));
    }
    public static boolean signal(Map<String,String> data){
        return data!=null&&"family_sync".equals(data.get("type"));
    }
}
