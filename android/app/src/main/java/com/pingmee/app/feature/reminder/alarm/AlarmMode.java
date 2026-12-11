package com.pingmee.app.feature.reminder.alarm;


import com.pingmee.app.feature.reminder.data.NativeCopy;
import com.pingmee.app.feature.reminder.data.ReminderStore;
import com.pingmee.app.feature.reminder.data.PersonalAlarmMetadata;
import android.app.*;
import android.content.*;
import android.media.AudioAttributes;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;

public final class AlarmMode {
    public static final String REMIND_AGAIN="com.pingmee.app.ALARM_FOLLOWUP";
    public static final String CHANNEL="selected-alarms-v1";
    public static final long INTERVAL=300_000L;
    private static PersonalAlarmMetadata meta(Context c,long id){
        try(ReminderStore db=new ReminderStore(c)){var r=db.get(id);return r==null?PersonalAlarmMetadata.defaults():r.alarm;}catch(RuntimeException ex){return PersonalAlarmMetadata.defaults();}
    }
    public static boolean voiceEnabled(Context c,long id){return meta(c,id).voice();}
    public static void selectVoice(Context c,long id,boolean voiceOnly){
        try(ReminderStore db=new ReminderStore(c)){db.updateAlarm(id,a->new PersonalAlarmMetadata(a.alarm(),a.alarm()&&voiceOnly,a.spokenType(),a.fullScreen(),a.followupAt(),a.snoozedUntil()));}
    }
    public static boolean speakTypeWhenLocked(Context c,long id){return meta(c,id).spokenType();}
    public static void selectSpokenType(Context c,long id,boolean enabled){
        try(ReminderStore db=new ReminderStore(c)){db.updateAlarm(id,a->new PersonalAlarmMetadata(a.alarm(),a.voice(),a.alarm()&&enabled,a.fullScreen(),a.followupAt(),a.snoozedUntil()));}
    }
    public static boolean enabled(Context c,long id){return meta(c,id).alarm();}
    public static boolean applies(Context c,ReminderStore.Reminder r){return r!=null&&r.eventType.isEmpty()&&r.alarm.alarm();}
    public static void select(Context c,long id,boolean enabled){
        try(ReminderStore db=new ReminderStore(c)){db.updateAlarm(id,a->new PersonalAlarmMetadata(enabled,enabled&&a.voice(),enabled&&a.spokenType(),a.fullScreen(),enabled?a.followupAt():0,a.snoozedUntil()));}
        if(!enabled)suspend(c,id);
    }
    public static boolean awaiting(Context c,ReminderStore.Reminder r){
        return applies(c,r)&&r.alarm.shouldRearm(r.state(),System.currentTimeMillis());
    }
    public static void channel(Context c){
        NotificationChannel ch=new NotificationChannel(CHANNEL,NativeCopy.text(c,"Alarm mode"),NotificationManager.IMPORTANCE_HIGH);
        ch.setDescription("Alarms for reminders set to Alarm mode");
        ch.setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
            new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build());
        ch.enableVibration(true);ch.setLockscreenVisibility(Notification.VISIBILITY_PRIVATE);
        c.getSystemService(NotificationManager.class).createNotificationChannel(ch);
    }
    public static String channelId(Context c,ReminderStore.Reminder r){
        if(r.alarm.voice())return AlarmVoice.channel(c,r);
        channel(c);return CHANNEL;
    }
    public static boolean channelEnabled(Context c,ReminderStore.Reminder r){
        NotificationChannel ch=c.getSystemService(NotificationManager.class).getNotificationChannel(channelId(c,r));
        return ch!=null&&ch.getImportance()!=NotificationManager.IMPORTANCE_NONE;
    }
    public static boolean fullScreenAllowed(Context c){
        return Build.VERSION.SDK_INT<34 || c.getSystemService(NotificationManager.class).canUseFullScreenIntent();
    }
    public static PendingIntent prompt(Context c,ReminderStore.Reminder r){
        Intent i=new Intent(c,AlarmReminderActivity.class).setData(Uri.parse("remindai://alarm/"+AlarmDeliveryPolicy.target(r.id(),r.rev(),true)))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra("id",r.id()).putExtra("rev",r.rev());
        return PendingIntent.getActivity(c,0,i,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
    }
    public static void markDelivered(Context c,ReminderStore.Reminder r){
        if(!applies(c,r))return;
        long at=System.currentTimeMillis()+INTERVAL;
        try(ReminderStore db=new ReminderStore(c)){
            var active=db.get(r.id());if(active==null||active.rev()!=r.rev()||!active.owner.equals(r.owner)||!"notified".equals(active.state()))return;
            if(!db.updateAlarm(r.id(),a->new PersonalAlarmMetadata(a.alarm(),a.voice(),a.spokenType(),a.fullScreen(),at,0)))return;
            var latest=db.get(r.id());if(latest!=null&&latest.rev()==r.rev()&&latest.owner.equals(r.owner))arm(c,latest,at);
        }catch(RuntimeException ignored){}
    }
    public static void rearm(Context c,ReminderStore.Reminder r,long now){
        if(!awaiting(c,r))return;
        // Re-arm only a notified occurrence owned by the active account; late follow-ups may fire promptly.
        long when=r.alarm.followupAt();if(when>now)try{arm(c,r,Math.max(now+250L,when));}catch(RuntimeException ignored){}
    }
    public static boolean isEarly(Context c,ReminderStore.Reminder r,long now){return now+1000L<r.alarm.followupAt();}
    private static void arm(Context c,ReminderStore.Reminder r,long when){
        if(!AlertEngine.allowedFor(c,r))return;
        AlertEngine.registerFollowup(c,r,()->{
        AlarmManager manager=c.getSystemService(AlarmManager.class);
        PendingIntent pending=AlertEngine.intent(c,REMIND_AGAIN,r.id(),r.rev(),PendingIntent.FLAG_UPDATE_CURRENT);
        if(AlertEngine.exact(c)){
            try{manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,when,pending);return;}
            catch(SecurityException ignored){}
        }
        manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,when,pending);
        });
    }
    public static void stop(Context c,long id){
        // Follow-up and snooze state is updated transactionally by ReminderStore, not by OS cancellation.
        suspend(c,id);
    }
    /** Cancel OS delivery without erasing this reminder’s saved follow-up state. */
    public static void suspend(Context c,long id){
        AlarmVoice.stop(id);
        PendingIntent pending=AlertEngine.intent(c,REMIND_AGAIN,id,0,PendingIntent.FLAG_NO_CREATE);
        if(pending!=null){c.getSystemService(AlarmManager.class).cancel(pending);pending.cancel();}
    }
}
