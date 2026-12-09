package com.pingmee.app.feature.reminder.data;
/** Per-reminder portable preferences, not OS permission/channel settings. */
public record PersonalAlarmMetadata(boolean alarm,boolean voice,boolean spokenType,boolean fullScreen,long followupAt,long snoozedUntil) {
 public static final long MAX_TIME=253402300799999L;
 public static PersonalAlarmMetadata defaults(){return new PersonalAlarmMetadata(false,false,false,true,0,0);}
 public boolean valid(String state,String event,long due){
  return state!=null&&event!=null&&due>=0&&due<=MAX_TIME&&followupAt>=0&&followupAt<=MAX_TIME&&snoozedUntil>=0&&snoozedUntil<=MAX_TIME
   &&(alarm||(!voice&&!spokenType&&followupAt==0))&&(event.isEmpty()||(!alarm&&!voice&&!spokenType&&followupAt==0&&snoozedUntil==0))
   &&(followupAt==0||("notified".equals(state)&&followupAt>=due))&&(snoozedUntil==0||("pending".equals(state)&&snoozedUntil==due));
 }
 public PersonalAlarmMetadata clearTransient(){return new PersonalAlarmMetadata(alarm,voice,spokenType,fullScreen,0,0);}
 public boolean shouldRearm(String state,long now){return alarm&&"notified".equals(state)&&followupAt>0&&now>=0;}
}
