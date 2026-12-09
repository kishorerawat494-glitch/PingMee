package com.pingmee.app.feature.reminder.data;
import java.time.*;
import java.util.*;
/** Native final overlap gate, using the same recurrence rules as AlertEngine. */
public final class Ws08SchedulePolicy {
    private static final long MIN=60_000L, SPAN=30*MIN, WINDOW=14*24*60*MIN;
    public static final class Row {
        public final long id,due,anchor;public final String repeat,zone,state,eventType;public final int advanceDays;
        public Row(long id,long due,long anchor,String repeat,String zone,String state,String eventType,int advanceDays){this.id=id;this.due=due;this.anchor=anchor;this.repeat=repeat;this.zone=zone;this.state=state;this.eventType=eventType;this.advanceDays=advanceDays;}
    }
    static List<Long> occurrences(Row r,long from,long to){
        List<Long> out=new ArrayList<>();boolean event=!r.eventType.isEmpty();if(!event&&"done".equals(r.state))return out;
        long first=event?Instant.ofEpochMilli(r.due).atZone(ZoneId.of(r.zone)).plusDays(r.advanceDays).toInstant().toEpochMilli():r.due;
        if("Once".equals(r.repeat)){if(first>=from&&first<=to)out.add(first);return out;}
        if(first>to)return out;long at=first;
        if(at<from)at=PlanRules.next(r.anchor,r.repeat,r.zone,from-1);
        for(int n=0;n<400&&at<=to&&at>=from;n++){out.add(at);long next=PlanRules.next(r.anchor,r.repeat,r.zone,at);if(next<=at)throw new IllegalArgumentException("Non advancing recurrence");at=next;}
        return out;
    }
    public static boolean available(long id,long proposed,long anchor,String repeat,String zone,List<Row> rows,long now){
        if(proposed<=now||proposed>Long.MAX_VALUE-WINDOW-SPAN)return false;
        try{
            ZonedDateTime local=Instant.ofEpochMilli(proposed).atZone(ZoneId.of(zone));if(local.getZone().getRules().getValidOffsets(local.toLocalDateTime()).size()!=1)return false;
            long end=proposed+WINDOW;List<Long> moves=occurrences(new Row(id,proposed,anchor,repeat,zone,"pending","",0),proposed,end);
            for(Row r:rows){if(r.id==id)continue;List<Long> busy=occurrences(r,proposed-SPAN,end+SPAN);for(long a:moves)for(long b:busy)if(a<b+SPAN&&b<a+SPAN)return false;}
            return !moves.isEmpty();
        }catch(RuntimeException e){return false;}
    }
}
