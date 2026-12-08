package com.pingmee.app.feature.reminder.alarm;


import com.pingmee.app.feature.reminder.data.NativeCopy;
import com.pingmee.app.feature.reminder.data.ReminderStore;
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
    private static SharedPreferences prefs(Context c){return c.getSharedPreferences("alarm-mode",Context.MODE_PRIVATE);}
    private static String mode(long id){return "mode:"+id;}
    private static String voice(long id){return "voice:"+id;}
    public static boolean voiceEnabled(Context c,long id){return prefs(c).getBoolean(voice(id),false);}
    public static void selectVoice(Context c,long id,boolean voiceOnly){prefs(c).edit().putBoolean(voice(id),voiceOnly).apply();}
    private static String spokenType(long id){return "spoken-type:"+id;}
    public static boolean speakTypeWhenLocked(Context c,long id){return prefs(c).getBoolean(spokenType(id),false);}
    public static void selectSpokenType(Context c,long id,boolean enabled){prefs(c).edit().putBoolean(spokenType(id),enabled).apply();}
    private static String revision(long id){return "rev:"+id;}
    private static String next(long id){return "next:"+id;}
    public static boolean enabled(Context c,long id){return prefs(c).getBoolean(mode(id),false);}
    public static boolean applies(Context c,ReminderStore.Reminder r){return r!=null&&r.eventType.isEmpty()&&enabled(c,r.id());}
    public static void select(Context c,long id,boolean enabled){
        if(enabled)prefs(c).edit().putBoolean(mode(id),true).apply();
        else {stop(c,id);prefs(c).edit().remove(mode(id)).remove(voice(id)).remove(spokenType(id)).apply();}
    }
    public static boolean awaiting(Context c,ReminderStore.Reminder r){
        return applies(c,r)&&"notified".equals(r.state())&&prefs(c).getInt(revision(r.id()),0)==r.rev();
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
        if(voiceEnabled(c,r.id()))return AlarmVoice.channel(c,r);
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
        prefs(c).edit().putInt(revision(r.id()),r.rev()).putLong(next(r.id()),at).commit();
        try{arm(c,r,at);}catch(RuntimeException ignored){}
    }
    public static void rearm(Context c,ReminderStore.Reminder r,long now){
        if(!awaiting(c,r))return;
        long when=prefs(c).getLong(next(r.id()),0L);
        if(when>0)try{arm(c,r,Math.max(now+250L,when));}catch(RuntimeException ignored){}
    }
    public static boolean isEarly(Context c,ReminderStore.Reminder r,long now){
        return now+1000L<prefs(c).getLong(next(r.id()),0L);
    }
    private static void arm(Context c,ReminderStore.Reminder r,long when){
        if(!AlertEngine.allowedFor(c,r))return;
        AlarmManager manager=c.getSystemService(AlarmManager.class);
        PendingIntent pending=AlertEngine.intent(c,REMIND_AGAIN,r.id(),r.rev(),PendingIntent.FLAG_UPDATE_CURRENT);
        if(AlertEngine.exact(c)){
            try{manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,when,pending);return;}
            catch(SecurityException ignored){}
        }
        manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,when,pending);
    }
    public static void stop(Context c,long id){
        prefs(c).edit().remove(revision(id)).remove(next(id)).commit();
        PendingIntent pending=AlertEngine.intent(c,REMIND_AGAIN,id,0,PendingIntent.FLAG_NO_CREATE);
        if(pending!=null){c.getSystemService(AlarmManager.class).cancel(pending);pending.cancel();}
    }
}
