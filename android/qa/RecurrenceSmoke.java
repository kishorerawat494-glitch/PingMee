package com.pingmee.app.feature.reminder.alarm;
import java.time.*;
import com.pingmee.app.feature.reminder.data.PlanRules;
public final class RecurrenceSmoke {
 static int count;
 static long at(String t,String zone){return LocalDateTime.parse(t).atZone(ZoneId.of(zone)).toInstant().toEpochMilli();}
 static void check(boolean v,String label){count++;if(!v)throw new AssertionError(label);}
 static void next(String zone,String anchor,String repeat,String after,String expected){check(PlanRules.next(at(anchor,zone),repeat,zone,at(after,zone))==at(expected,zone),repeat+" "+after);}
 public static void main(String[] args){
  String i="Asia/Kolkata",n="America/New_York";
  next(i,"2026-12-08T08:00","Daily","2026-12-08T08:00","2026-12-09T08:00");
  next(i,"2026-12-08T08:00","Daily","2026-12-08T08:10","2026-12-09T08:00");
  next(i,"2026-12-08T08:00","Daily","2026-12-16T10:00","2026-12-17T08:00");
  next(i,"2026-12-08T08:00","Weekly","2026-12-23T08:00","2026-12-29T08:00");
  next(i,"2026-01-31T08:00","Monthly","2026-01-31T08:00","2026-02-28T08:00");
  next(i,"2026-01-31T08:00","Monthly","2026-02-28T08:00","2026-03-31T08:00");
  next(i,"2024-02-29T08:00","Yearly","2027-03-01T08:00","2028-02-29T08:00");
  next(n,"2026-03-07T08:00","Daily","2026-03-07T08:00","2026-03-08T08:00");
  next(n,"2026-03-07T02:30","Daily","2026-03-07T02:30","2026-03-08T03:30");
  next(n,"2026-10-31T08:00","Daily","2026-10-31T08:00","2026-11-01T08:00");
  check(PlanRules.eventAlert(at("2026-12-07T10:00",i),3,i,at("2026-12-06T09:30",i),true)==at("2027-12-04T10:00",i),"annual lead");
  check(PlanRules.eventAlert(at("2027-01-01T09:00",i),7,i,at("2026-12-01T09:00",i),false)==at("2026-12-25T09:00",i),"one-off lead across year");
  check(PlanRules.eventAlert(at("2024-02-29T09:00",i),1,i,at("2027-02-26T09:00",i),true)==at("2027-02-27T09:00",i),"leap-day annual lead");
  check(PlanRules.eventAlert(at("2026-03-09T09:00",n),3,n,at("2026-02-28T09:00",n),false)==at("2026-03-06T09:00",n),"lead follows local time across DST");
  check(PlanRules.sameWallTime(at("2026-12-08T09:00",i),i,LocalDateTime.parse("2026-12-08T09:00")),"retain existing event zone");
  check(PlanRules.next(1,"Once",i,1)==-1,"once");
  for(int mask=0;mask<8;mask++){
   boolean alarm=(mask&1)!=0,permission=(mask&2)!=0,high=(mask&4)!=0;
   check(AlarmDeliveryPolicy.presentation(alarm,permission,high).equals(!alarm?"standard":!permission?"full-screen-permission":high?"full-screen":"alarm-channel-low"),"presentation "+mask);
  }
  check(!AlarmDeliveryPolicy.target(1,2,true).equals(AlarmDeliveryPolicy.target(1,3,true)),"stale action identity");
  System.out.println("PASS: "+count+" recurrence / presentation assertions");
 }
}
