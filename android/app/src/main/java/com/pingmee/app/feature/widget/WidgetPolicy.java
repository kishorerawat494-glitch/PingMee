package com.pingmee.app.feature.widget;
public final class WidgetPolicy {
    public static final long TTL=15*60*1000L;
    private WidgetPolicy(){}
    public static boolean freshElapsed(long now,long created){return created>=0&&now>=created&&now-created<TTL;}
    public static boolean sameBoot(String current,String stored){return current!=null&&!current.isEmpty()&&current.equals(stored);}
    public static boolean tokenMatches(String requested,String stored){return requested!=null&&!requested.isEmpty()&&requested.equals(stored);}
    public static boolean visible(String current,String stored,boolean privateMode,long now,long created){
        return current!=null&&!current.isEmpty()&&!"guest".equals(current)&&!"preview".equals(current)&&current.equals(stored)&&!privateMode&&created>0&&now>=created&&now-created<TTL;
    }
    public static boolean mayPublish(String current,String sourceOwner,boolean privacy,boolean ownershipVerified){return ownershipVerified&&!privacy&&current!=null&&!current.isEmpty()&&!"guest".equals(current)&&!"preview".equals(current)&&current.equals(sourceOwner);}
    public static boolean navigationAllowed(String owner,String requested){return owner!=null&&!owner.isEmpty()&&!"guest".equals(owner)&&!"preview".equals(owner)&&("Tasks".equals(requested)||"Today".equals(requested)||"QuickAdd".equals(requested));}
    public static final class Row {
        public final String owner;public final long due;public final boolean done,event;
        public Row(String owner,long due,boolean done,boolean event){this.owner=owner;this.due=due;this.done=done;this.event=event;}
    }
    public static int[] counts(String owner,java.util.Collection<Row> rows,long now,java.time.ZoneId zone){
        if(owner==null||owner.isEmpty()||rows==null)return null;
        java.time.LocalDate today=java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalDate();int upcoming=0,todayCount=0;
        for(Row r:rows){if(r==null||!owner.equals(r.owner)||r.due<=0)return null;if(r.done)continue;if(r.due>=now)upcoming++;if(!r.event&&today.equals(java.time.Instant.ofEpochMilli(r.due).atZone(zone).toLocalDate()))todayCount++;}
        return new int[]{upcoming,todayCount};
    }
    public static String countText(boolean visible,int count){return visible?Integer.toString(Math.max(0,count)):"Open PingMee";}
}
