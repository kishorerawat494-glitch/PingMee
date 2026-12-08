package com.pingmee.app.feature.reminder.alarm;


import com.pingmee.app.R;
import com.pingmee.app.feature.home.MainActivity;
import com.pingmee.app.feature.reminder.data.NativeCopy;
import com.pingmee.app.feature.reminder.data.PlanRules;
import com.pingmee.app.feature.reminder.data.ReminderStore;
import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;

public final class AlertEngine {
    public static final String FIRE="com.pingmee.app.FIRE", DONE="com.pingmee.app.DONE", SNOOZE="com.pingmee.app.SNOOZE";
    public static final String OPEN="com.pingmee.app.OPEN_REMINDER";
    public static final String CHANNEL="reminder-alerts-v1";
    public static final long SNOOZE_MS=600_000L;
    public static void channel(Context c) {
        NotificationChannel ch=new NotificationChannel(CHANNEL,NativeCopy.text(c,"Reminder alerts"),NotificationManager.IMPORTANCE_HIGH);
        ch.setDescription("Scheduled reminders you create in PingMee");
        ch.setLockscreenVisibility(Notification.VISIBILITY_PRIVATE);
        c.getSystemService(NotificationManager.class).createNotificationChannel(ch);
    }
    public static boolean allowed(Context c) {
        channel(c);
        NotificationManager m=c.getSystemService(NotificationManager.class);
        NotificationChannel ch=m.getNotificationChannel(CHANNEL);
        return permission(c) && ch!=null && ch.getImportance()!=NotificationManager.IMPORTANCE_NONE;
    }
    private static boolean permission(Context c){
        return (Build.VERSION.SDK_INT<33 || c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)==PackageManager.PERMISSION_GRANTED)
            && c.getSystemService(NotificationManager.class).areNotificationsEnabled();
    }
    public static boolean allowedFor(Context c,ReminderStore.Reminder r){
        return AlarmMode.applies(c,r)?permission(c)&&AlarmMode.channelEnabled(c,r):allowed(c);
    }
    public static boolean exact(Context c) {
        return Build.VERSION.SDK_INT<31 || c.getSystemService(AlarmManager.class).canScheduleExactAlarms();
    }
    public static PendingIntent intent(Context c,String action,long id,int rev,int flags) {
        Intent i=new Intent(c,ReminderReceiver.class).setAction(action)
            .setData(Uri.parse("remindai://reminder/"+AlarmDeliveryPolicy.target(id,rev,DONE.equals(action)||SNOOZE.equals(action))))
            .putExtra("id",id).putExtra("rev",rev);
        return PendingIntent.getBroadcast(c,0,i,PendingIntent.FLAG_IMMUTABLE | flags);
    }
    private static SharedPreferences savedSchedules(Context c){
        return c.getSharedPreferences("reminder-scheduling",Context.MODE_PRIVATE);
    }
    public static String lastSchedule(Context c,ReminderStore.Reminder r){
        String value=savedSchedules(c).getString(Long.toString(r.id()),"");
        String rev=r.rev()+":";
        return value.startsWith(rev)?value.substring(rev.length()):"";
    }
    private static String recorded(Context c,ReminderStore.Reminder r,long when,String status){
        if(!status.equals(lastSchedule(c,r))){
            savedSchedules(c).edit().putString(Long.toString(r.id()),r.rev()+":"+status).apply();
        }
        AlertDiagnostics.record(c,"alarm-clock".equals(status)?"clock":status,when);
        return status;
    }
    public static String schedule(Context c,ReminderStore.Reminder r) {
        return r==null?"failed":scheduleAt(c,r,r.due());
    }
    public static String scheduleAt(Context c,ReminderStore.Reminder r,long when) {
        if(r==null)return "failed";
        try {
            if(!allowedFor(c,r))return recorded(c,r,when,"blocked");
            AlarmManager a=c.getSystemService(AlarmManager.class);
            PendingIntent pi=intent(c,FIRE,r.id(),r.rev(),PendingIntent.FLAG_UPDATE_CURRENT);
            long now=System.currentTimeMillis(), at=Math.max(now+250L,when);
            if(exact(c)){
                if(when>now && AlarmMode.applies(c,r)){
                    try {
                        a.setAlarmClock(new AlarmManager.AlarmClockInfo(at,openReminder(c,r.id())),pi);
                        android.util.Log.d("PingMeeAlerts","Queued alarm-clock reminder");
                        return recorded(c,r,when,"alarm-clock");
                    } catch(SecurityException ignored) { /* Permission or policy changed; try the next available route. */ }
                }
                try {
                    a.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,at,pi);
                    android.util.Log.d("PingMeeAlerts","Queued exact reminder");
                    return recorded(c,r,when,"exact");
                } catch(SecurityException ignored) { /* Permission or policy changed; use the inexact fallback. */ }
            }
            a.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,at,pi);
            android.util.Log.d("PingMeeAlerts","Queued inexact reminder");
            return recorded(c,r,when,"inexact");
        } catch (RuntimeException ex) {
            return recorded(c,r,when,"failed");
        }
    }
    private static PendingIntent openReminder(Context c,long id){
        return PendingIntent.getActivity(c,0,new Intent(c,MainActivity.class)
            .setAction(OPEN).setData(Uri.parse("remindai://reminder/"+id)),
            PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
    }
    public static void clear(Context c,long id) {
        savedSchedules(c).edit().remove(Long.toString(id)).apply();
        AlarmMode.stop(c,id);
        PendingIntent i=intent(c,FIRE,id,0,PendingIntent.FLAG_NO_CREATE);
        if(i!=null){c.getSystemService(AlarmManager.class).cancel(i);i.cancel();}
        c.getSystemService(NotificationManager.class).cancel("reminder-"+id,1);
    }
    public static void reconcile(Context c,ReminderStore db) {
        long now=System.currentTimeMillis();
        for(ReminderStore.Reminder r:db.all()){
            AlarmMode.rearm(c,r,now);
            if(r.state().equals("notified")&&!r.repeat.equals("Once")){
                long next=nextAfter(r,r.due());
                if(next<now-300_000L)advance(c,db,r);
                else scheduleAt(c,r,next);
                continue;
            }
            if(!r.state().equals("pending"))continue;
            if(r.due()<now-300_000L){
                AlertDiagnostics.record(c,"missed",r.due());
                clear(c,r.id());
                if(r.repeat.equals("Once"))db.transition(r,"missed");else advance(c,db,r);
            } else schedule(c,r);
        }
    }
    public static long nextAfter(ReminderStore.Reminder r,long after){
        return r.eventType.isEmpty()?PlanRules.next(r.anchor,r.repeat,r.zone,after):PlanRules.eventAlert(r.anchor,r.advanceDays,r.zone,after,true);
    }
    public static boolean skipToRepeat(Context c,ReminderStore db,ReminderStore.Reminder r,long when){
        if(!db.setNext(r,r.title(),when,r.repeat,r.anchor,r.zone,r.priority))return false;
        clear(c,r.id());schedule(c,db.get(r.id()));return true;
    }
    public static boolean advance(Context c,ReminderStore db,ReminderStore.Reminder r) {
        boolean ok;
        if(r.repeat.equals("Once"))ok=db.transition(r,"done");
        else {
            long next=nextAfter(r,Math.max(r.due(),System.currentTimeMillis()));
            ok=db.setNext(r,r.title(),next,r.repeat,r.anchor,r.zone,r.priority);
        }
        if(ok){clear(c,r.id());if(!r.repeat.equals("Once"))schedule(c,db.get(r.id()));}
        return ok;
    }
    public static String presentation(Context c,ReminderStore.Reminder r) {
        if(!AlarmMode.applies(c,r))return AlarmDeliveryPolicy.STANDARD;
        NotificationChannel channel=c.getSystemService(NotificationManager.class)
            .getNotificationChannel(AlarmMode.channelId(c,r));
        return AlarmDeliveryPolicy.presentation(true,AlarmMode.fullScreenAllowed(c),
            channel!=null&&channel.getImportance()>=NotificationManager.IMPORTANCE_HIGH);
    }
    public static void notify(Context c,ReminderStore.Reminder r) {
        boolean alarm=AlarmMode.applies(c,r);
        String toneChannel=alarm?AlarmMode.channelId(c,r):CHANNEL;
        if(alarm)AlarmMode.markDelivered(c,r);
        PendingIntent open=alarm?AlarmMode.prompt(c,r):openReminder(c,r.id());
        Notification publicView=new Notification.Builder(c,toneChannel)
            .setSmallIcon(R.drawable.ic_notification).setContentTitle(NativeCopy.text(c,"PingMee reminder")).build();
        var schedule=ReminderAlertText.format(r.due(),java.time.ZoneId.systemDefault(),
            java.util.Locale.forLanguageTag(NativeCopy.language(c)),android.text.format.DateFormat.is24HourFormat(c));
        String dateLabel=NativeCopy.text(c,"Date"), timeLabel=NativeCopy.text(c,"Time");
        Notification.Builder builder=new Notification.Builder(c,toneChannel)
            .setColor(0xff7041d3)
            .setSmallIcon(R.drawable.ic_notification)
             .setContentTitle(r.title())
            .setSubText(NativeCopy.text(c,r.eventType.isEmpty()?"Reminder":"Event"))
            .setContentText(schedule.collapsed(dateLabel,timeLabel))
            .setStyle(new Notification.BigTextStyle().bigText(schedule.expanded(dateLabel,timeLabel)))
            .setWhen(r.due()).setShowWhen(true).setContentIntent(open)
            .setVisibility(Notification.VISIBILITY_PRIVATE).setPublicVersion(publicView)
            .setCategory(alarm?Notification.CATEGORY_ALARM:Notification.CATEGORY_REMINDER)
            .setAutoCancel(!alarm).setOngoing(alarm);
        boolean fullScreen=AlarmDeliveryPolicy.FULL_SCREEN.equals(presentation(c,r));
        if(fullScreen)builder.setFullScreenIntent(open,true);
        if(r.eventType.isEmpty())builder.addAction(new Notification.Action.Builder(0,NativeCopy.text(c,"Snooze 10 min"),intent(c,SNOOZE,r.id(),r.rev(),PendingIntent.FLAG_UPDATE_CURRENT)).build())
            .addAction(new Notification.Action.Builder(0,NativeCopy.text(c,"Done"),intent(c,DONE,r.id(),r.rev(),PendingIntent.FLAG_UPDATE_CURRENT)).build());
        NotificationManager manager=c.getSystemService(NotificationManager.class);
        try{manager.notify("reminder-"+r.id(),1,builder.build());}
        catch(SecurityException ex){
            // Access may change between the permission check and notification delivery.
            if(!fullScreen)throw ex;
            manager.notify("reminder-"+r.id(),1,builder.setFullScreenIntent(null,false).build());
        }
        AlertDiagnostics.record(c,"posted",r.due());
        DueReminderScreen.delivered(c,r);
    }
}
