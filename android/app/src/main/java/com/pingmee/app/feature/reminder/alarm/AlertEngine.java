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
    private static final Object SCHEDULE_LOCK=new Object();
    private static boolean firstResume=true;
    private static final String MISSED_CHANNEL="missed-reminders-v1";
    private static final String MISSED_TAG="missed-reminders";
    private static final int MISSED_ID=2;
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
        if(DONE.equals(action)){
            com.pingmee.app.feature.auth.AuthGateway auth=new com.pingmee.app.feature.auth.AuthGateway(c);
            try{String binding=auth.sessionBinding();i.putExtra("ws08_binding",binding);i.setData(i.getData().buildUpon().appendPath(binding).build());}finally{auth.close();}
        }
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
        if(r==null||r.owner.isEmpty())return "failed";
        synchronized(SCHEDULE_LOCK){
            try(ReminderStore db=new ReminderStore(c)){
                var active=db.get(r.id());
                if(active==null||active.rev()!=r.rev()||!active.owner.equals(r.owner)
                    ||active.due()!=r.due()||!active.state().equals(r.state())
                    ||(!"pending".equals(r.state())&&!("notified".equals(r.state())&&!"Once".equals(r.repeat))))return "failed";
                // A provisional row tracks the stable PendingIntent ID even if the process
                // dies during registration; only an OS success converts it to a receipt.
                String binding=accountBinding(c);
                if(!db.beginAlarmSchedule(r,when)||!binding.equals(accountBinding(c)))return "failed";
                if(!allowedFor(c,r))return recorded(c,r,when,"blocked");
                AlarmManager a=c.getSystemService(AlarmManager.class);
                PendingIntent pi=intent(c,FIRE,r.id(),r.rev(),PendingIntent.FLAG_UPDATE_CURRENT);
                long now=System.currentTimeMillis(), at=Math.max(now+250L,when);
                var mode=AlarmSchedulePolicy.register(exact(c),when>now&&AlarmMode.applies(c,r),new AlarmSchedulePolicy.Registration(){
                    public void clock(){a.setAlarmClock(new AlarmManager.AlarmClockInfo(at,openReminder(c,r.id())),pi);}
                    public void exact(){a.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,at,pi);}
                    public void inexact(){a.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,at,pi);}
                });
                if(!binding.equals(accountBinding(c))||!db.confirmAlarmSchedule(r,when,mode.receipt)){
                    cancelScheduled(c,r.id()); // A stale registration must not survive until receiver validation.
                    return recorded(c,r,when,"failed");
                }
                return recorded(c,r,when,mode.receipt);
            }catch(RuntimeException failed){return recorded(c,r,when,"failed");}
        }
    }
    static String accountBinding(Context c){
        return com.pingmee.app.feature.auth.AuthGateway.deliveryBinding(c);
    }
    static void registerFollowup(Context c,ReminderStore.Reminder r,Runnable register){
        synchronized(SCHEDULE_LOCK){
            String binding=accountBinding(c);
            if(!activeReminder(c,r)||!binding.equals(accountBinding(c)))return;
            register.run();
            if(!binding.equals(accountBinding(c))||!activeReminder(c,r))AlarmMode.suspend(c,r.id());
        }
    }
    private static PendingIntent openReminder(Context c,long id){
        return PendingIntent.getActivity(c,0,new Intent(c,MainActivity.class)
            .setAction(OPEN).setData(Uri.parse("remindai://reminder/"+id)),
            PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
    }
    public static void clear(Context c,long id) {
        synchronized(SCHEDULE_LOCK){
            try(ReminderStore db=new ReminderStore(c)){
                db.invalidateAlarmSchedule(id);
                savedSchedules(c).edit().remove(Long.toString(id)).apply();
                AlarmMode.stop(c,id);
                cancelScheduled(c,id);
                c.getSystemService(NotificationManager.class).cancel("reminder-"+id,1);
                db.forgetAlarmSchedule(id);
            }
        }
    }
    private static void cancelScheduled(Context c,long id){
        PendingIntent i=intent(c,FIRE,id,0,PendingIntent.FLAG_NO_CREATE);
        if(i!=null){c.getSystemService(AlarmManager.class).cancel(i);i.cancel();}
    }
    private static boolean activeReminder(Context c,ReminderStore.Reminder r){
        if(r==null||r.owner.isEmpty())return false;
        try(ReminderStore db=new ReminderStore(c)){
            ReminderStore.Reminder active=db.get(r.id());
            return active!=null&&r.rev()==active.rev()&&r.due()==active.due()&&r.owner.equals(active.owner)&&r.owner.equals(db.currentOwner());
        }catch(RuntimeException ex){return false;}
    }
    /** Cancel foreign OS deliveries, without changing stored reminder or alarm preferences. */
    public static void suspendInactive(Context c,ReminderStore db){
        String owner=db.currentOwner(),binding=accountBinding(c);
        java.util.Set<Long> known=db.knownAlarmScheduleIds();
        for(String key:savedSchedules(c).getAll().keySet())try{known.add(Long.parseLong(key));}catch(NumberFormatException ignored){}
        for(String key:c.getSharedPreferences("alarm-mode",Context.MODE_PRIVATE).getAll().keySet()){
            if(key.startsWith("rev:")||key.startsWith("next:"))try{known.add(Long.parseLong(key.substring(key.indexOf(':')+1)));}catch(NumberFormatException ignored){}
        }
        NotificationManager nm=c.getSystemService(NotificationManager.class);
        synchronized(SCHEDULE_LOCK){
            var summary=c.getSharedPreferences("missed-notification",Context.MODE_PRIVATE);
            if(!owner.equals(summary.getString("owner",""))){
                nm.cancel(MISSED_TAG,MISSED_ID);
                summary.edit().remove("owner").apply();
            }
        }
        for(android.service.notification.StatusBarNotification n:nm.getActiveNotifications()){
            String tag=n.getTag();if(tag!=null&&tag.startsWith("reminder-"))try{known.add(Long.parseLong(tag.substring(9)));}catch(NumberFormatException ignored){}
        }
        for(long id:known){
            synchronized(SCHEDULE_LOCK){
                if(!owner.equals(db.currentOwner())||!binding.equals(accountBinding(c)))return;
                if(db.get(id)!=null)continue;
                if(!owner.equals(db.currentOwner())||!binding.equals(accountBinding(c)))return;
                db.invalidateAlarmSchedule(id);
                AlarmMode.suspend(c,id);
                cancelScheduled(c,id);
                nm.cancel("reminder-"+id,1);
                db.forgetAlarmSchedule(id);
            }
        }
    }
    /** OS reboot, clock changes and permission changes can invalidate a previously confirmed registration. */
    public static void reconcileAfterSystemEvent(Context c,ReminderStore db){
        synchronized(SCHEDULE_LOCK){db.invalidateAllAlarmSchedules();}
        reconcile(c,db,true);
    }
    /** First foreground entry also covers a prior force-stop or process restart. */
    public static void reconcileOnAppResume(Context c,ReminderStore db){
        boolean recovered;
        synchronized(SCHEDULE_LOCK){
            recovered=firstResume;
            if(recovered){db.invalidateAllAlarmSchedules();firstResume=false;}
        }
        reconcile(c,db,recovered);
    }
    private static void recoverSchedule(Context c,ReminderStore db,ReminderStore.Reminder r,long occurrence){
        synchronized(SCHEDULE_LOCK){
            var receipt=db.alarmScheduleReceipt(r);
            if(receipt!=null&&allowedFor(c,r)&&AlarmSchedulePolicy.confirmMatches(
                r.owner,r.rev(),occurrence,exact(c),receipt.owner(),receipt.revision(),receipt.occurrenceDue(),receipt.mode()))return;
            scheduleAt(c,r,occurrence);
        }
    }
    public static void reconcile(Context c,ReminderStore db) { reconcile(c,db,false); }
    private static void reconcile(Context c,ReminderStore db,boolean systemEvent) {
        suspendInactive(c,db);
        String owner=db.currentOwner();
        int missed=0;
        long now=System.currentTimeMillis();
        for(ReminderStore.Reminder r:db.all()){
            AlarmMode.rearm(c,r,now);
            if(r.state().equals("notified")&&!r.repeat.equals("Once")){
                long next=nextAfter(r,r.due());
                if(AlarmVoicePolicy.missed(next,now,systemEvent)) {
                    if(advance(c,db,r))missed++;
                } else recoverSchedule(c,db,r,next);
                continue;
            }
            if(!r.state().equals("pending"))continue;
            if(AlarmVoicePolicy.missed(r.due(),now,systemEvent)){
                AlertDiagnostics.record(c,"missed",r.due());
                // Only cancel this occurrence after its database compare-and-set wins.
                if(r.repeat.equals("Once")){
                    if(db.transition(r,"missed")){
                        missed++;
                        applyCommittedAlarmChange(c,db,r,r.rev(),r.due(),"missed",false);
                    }
                }else if(advance(c,db,r))missed++;
            } else recoverSchedule(c,db,r,r.due());
        }
        if(missed>0)postMissedSummary(c,db,owner,missed);
    }

    private static void postMissedSummary(Context c,ReminderStore db,String owner,int count) {
        synchronized(SCHEDULE_LOCK) {
            if(owner.isEmpty()||!owner.equals(db.currentOwner())||!permission(c))return;
            String label=c.getString(R.string.pm_missed_reminders);
            AlarmVoice.createChannel(c,MISSED_CHANNEL,NotificationManager.IMPORTANCE_LOW,label);
            NotificationManager manager=c.getSystemService(NotificationManager.class);
            PendingIntent open=PendingIntent.getActivity(c,MISSED_ID,new Intent(c,MainActivity.class)
                .setAction(Intent.ACTION_MAIN),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
            try {
                var summary=c.getSharedPreferences("missed-notification",Context.MODE_PRIVATE);
                if(owner.equals(summary.getString("owner","")))for(var notice:manager.getActiveNotifications()){
                    if(notice.getId()==MISSED_ID&&MISSED_TAG.equals(notice.getTag())){
                        count=Math.min(9999,count+Math.max(0,notice.getNotification().number));
                        break;
                    }
                }
                manager.notify(MISSED_TAG,MISSED_ID,new Notification.Builder(c,MISSED_CHANNEL)
                    .setSmallIcon(R.drawable.ic_notification).setContentTitle(label).setNumber(count)
                    .setContentText(java.text.NumberFormat.getIntegerInstance(
                        c.getResources().getConfiguration().getLocales().get(0)).format(count))
                    .setContentIntent(open).setAutoCancel(true).setVisibility(Notification.VISIBILITY_PRIVATE)
                    .setOnlyAlertOnce(true).build());
                if(owner.equals(db.currentOwner()))summary.edit().putString("owner",owner).apply();
                else manager.cancel(MISSED_TAG,MISSED_ID);
            }catch(SecurityException ignored){/* The OS revoked notification permission during reconciliation. */}
        }
    }
    public static long nextAfter(ReminderStore.Reminder r,long after){
        return r.eventType.isEmpty()?PlanRules.next(r.anchor,r.repeat,r.zone,after):PlanRules.eventAlert(r.anchor,r.advanceDays,r.zone,after,true);
    }
    // Notification access can disappear after the receiver's permission check.
    // Keep recurring reminders alive instead of leaving them permanently missed.
    public static void deliveryFailed(Context c,ReminderStore db,ReminderStore.Reminder occurrence){
        ReminderStore.Reminder current=db.get(occurrence.id());
        if(current==null||current.rev()!=occurrence.rev()||!"notified".equals(current.state()))return;
        AlertDiagnostics.record(c,"blocked",current.due());
        if("Once".equals(current.repeat)){
            if(db.transition(current,"missed"))applyCommittedAlarmChange(c,db,current,current.rev(),current.due(),"missed",false);
        }else advance(c,db,current);
    }
    public static boolean skipToRepeat(Context c,ReminderStore db,ReminderStore.Reminder r,long when){
        if(!db.setNext(r,r.title(),when,r.repeat,r.anchor,r.zone,r.priority))return false;
        applyCommittedAlarmChange(c,db,r,r.rev()+1,when,"pending",true);return true;
    }
    public static boolean advance(Context c,ReminderStore db,ReminderStore.Reminder r) {
        boolean once=r.repeat.equals("Once");
        long next=once?r.due():nextAfter(r,Math.max(r.due(),System.currentTimeMillis()));
        boolean ok=once?db.transition(r,"done"):db.setNext(r,r.title(),next,r.repeat,r.anchor,r.zone,r.priority);
        if(ok)applyCommittedAlarmChange(c,db,r,once?r.rev():r.rev()+1,next,once?"done":"pending",!once);
        return ok;
    }

    // Cleanup for a completed CAS must not cancel a later edit already registered under the same ID.
    static void applyCommittedAlarmChange(Context c,ReminderStore db,ReminderStore.Reminder previous,
                                          int revision,long due,String state,boolean scheduleNext){
        synchronized(SCHEDULE_LOCK){
            var current=db.get(previous.id());
            if(current==null||!AlarmSchedulePolicy.sameOccurrence(previous.owner,revision,due,state,
                current.owner,current.rev(),current.due(),current.state()))return;
            clear(c,current.id());
            if(scheduleNext)schedule(c,current);
        }
    }
    public static String presentation(Context c,ReminderStore.Reminder r) {
        if(!AlarmMode.applies(c,r))return AlarmDeliveryPolicy.STANDARD;
        NotificationChannel channel=c.getSystemService(NotificationManager.class)
            .getNotificationChannel(AlarmMode.channelId(c,r));
        return AlarmDeliveryPolicy.presentation(true,r.alarm.fullScreen()&&AlarmMode.fullScreenAllowed(c),
            channel!=null&&channel.getImportance()>=NotificationManager.IMPORTANCE_HIGH);
    }
    public static void notify(Context c,ReminderStore.Reminder r) {
        post(c,r,true);
    }
    /** Returns whether this delivery requested the exclusive full-screen slot. */
    static boolean post(Context c,ReminderStore.Reminder r,boolean fullScreenSlot) {
        if(!activeReminder(c,r))return false;
        try(ReminderStore db=new ReminderStore(c)){var active=db.get(r.id());if(active==null||active.rev()!=r.rev()||!"notified".equals(active.state()))return false;r=active;}catch(RuntimeException ex){return false;}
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
        boolean fullScreen=fullScreenSlot&&AlarmDeliveryPolicy.FULL_SCREEN.equals(presentation(c,r));
        if(fullScreen)builder.setFullScreenIntent(open,true);
        if(r.eventType.isEmpty())builder.addAction(new Notification.Action.Builder(0,NativeCopy.text(c,"Snooze 10 min"),intent(c,SNOOZE,r.id(),r.rev(),PendingIntent.FLAG_UPDATE_CURRENT)).build());
        if(r.eventType.isEmpty()||!"Once".equals(r.repeat))builder.addAction(new Notification.Action.Builder(0,NativeCopy.text(c,"Done"),intent(c,DONE,r.id(),r.rev(),PendingIntent.FLAG_UPDATE_CURRENT)).build());
        PendingIntent viewNote=LinkedNoteActivity.action(c,r);
        if(viewNote!=null)builder.addAction(new Notification.Action.Builder(0,com.pingmee.app.ui.AppLocale.context(c).getString(R.string.pm_view_notes),viewNote).build());
        NotificationManager manager=c.getSystemService(NotificationManager.class);
        if(!activeReminder(c,r)){AlarmMode.suspend(c,r.id());return false;}
        try{manager.notify("reminder-"+r.id(),1,builder.build());}
        catch(SecurityException ex){
            // Access may change between the permission check and notification delivery.
            if(!fullScreen)throw ex;
            manager.notify("reminder-"+r.id(),1,builder.setFullScreenIntent(null,false).build());
            fullScreen=false;
        }
        if(!activeReminder(c,r)){manager.cancel("reminder-"+r.id(),1);AlarmMode.suspend(c,r.id());return false;}
        AlertDiagnostics.record(c,"posted",r.due());
        DueReminderScreen.delivered(c,r);
        if(alarm&&r.alarm.voice()&&!AlarmVoice.start(c,r))voiceChimeFallback(c,r);
        return fullScreen;
    }

    /** On devices disallowing a background media service, preserve the existing visual alarm and
        post its normal channel chime, provided its occurrence and audible settings still permit it. */
    static void voiceChimeFallback(Context c,ReminderStore.Reminder r) {
        synchronized(SCHEDULE_LOCK) {
            if(!AlarmVoice.audible(c,r)||!activeReminder(c,r))return;
            try(ReminderStore db=new ReminderStore(c)) {
                var active=db.get(r.id());
                if(active==null||active.rev()!=r.rev()||!"notified".equals(active.state())||!active.alarm.voice())return;
                NotificationManager manager=c.getSystemService(NotificationManager.class);
                String tag="reminder-"+r.id();
                for(var notice:manager.getActiveNotifications()) {
                    if(notice.getId()!=1||!tag.equals(notice.getTag()))continue;
                    // Retain visibility/public version and actions. Never open a second full-screen alarm.
                    AlarmMode.channel(c);
                    var notification=Notification.Builder.recoverBuilder(c,notice.getNotification())
                        .setChannelId(AlarmMode.CHANNEL).setFullScreenIntent(null,false).setOnlyAlertOnce(false).build();
                    manager.cancel(tag,1);
                    manager.notify(tag,1,notification);
                    if(!activeReminder(c,r))manager.cancel(tag,1);
                    return;
                }
            }catch(RuntimeException ignored){/* The app's audible channel or notification access changed. */}
        }
    }
}
