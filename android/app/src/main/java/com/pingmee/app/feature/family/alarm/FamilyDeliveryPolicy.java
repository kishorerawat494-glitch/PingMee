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
    /** Clock changes must not rearm an occurrence already delivered. */
    public static boolean shouldDeliver(long now,long due,boolean delivered){
        return due>0&&!delivered&&now>=due;
    }
    public static long snoozeAt(long now){return Math.addExact(now,600_000L);}
    public static boolean signal(Map<String,String> data){
        return data!=null&&"family_sync".equals(data.get("type"));
    }
}
