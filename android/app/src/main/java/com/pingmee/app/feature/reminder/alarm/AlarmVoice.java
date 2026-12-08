package com.pingmee.app.feature.reminder.alarm;


import com.pingmee.app.feature.reminder.data.NativeCopy;
import com.pingmee.app.feature.reminder.data.ReminderStore;
import android.app.KeyguardManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.net.Uri;

public final class AlarmVoice {
    private static final AudioAttributes AUDIO=new AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ALARM)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build();

    private static String clip(Context c){
        String lang=NativeCopy.language(c);
        if(!"en".equals(lang)&&!"hi".equals(lang)&&!"ru".equals(lang))return "";
        String name="pingmee_voice_"+lang;
        return c.getResources().getIdentifier(name,"raw",c.getPackageName())!=0?name:"";
    }
    public static boolean available(Context c){return !clip(c).isEmpty();}
    private static Uri sound(Context c,String clip){
        return clip.isEmpty()?null:Uri.parse("android.resource://"+c.getPackageName()+"/raw/"+clip);
    }
    public static String channel(Context c,ReminderStore.Reminder reminder){
        String clip=clip(c);
        KeyguardManager keyguard=c.getSystemService(KeyguardManager.class);
        if(!clip.isEmpty() && AlarmCopyRules.medicine(reminder.title())
            && (AlarmMode.speakTypeWhenLocked(c,reminder.id()) || (keyguard!=null&&!keyguard.isKeyguardLocked()&&!keyguard.isDeviceLocked()))){
            String contextual=clip.replace("pingmee_voice_","pingmee_medicine_");
            if(c.getResources().getIdentifier(contextual,"raw",c.getPackageName())!=0)clip=contextual;
        }
        // One immutable channel per clip; a language switch never rewrites a channel's sound.
        String id="alarm-voice-"+(clip.isEmpty()?"vibration":clip)+"-v1";
        NotificationManager manager=c.getSystemService(NotificationManager.class);
        if(manager.getNotificationChannel(id)==null){
            NotificationChannel channel=new NotificationChannel(id,AlertDiagnostics.copy(c,"Alarm voice","अलार्म की आवाज़","Голос будильника"),NotificationManager.IMPORTANCE_HIGH);
            channel.setDescription(AlertDiagnostics.copy(c,"Spoken alarm alerts without a ringtone","बिना रिंगटोन के बोले जाने वाले अलर्ट","Голосовые напоминания без мелодии"));
            channel.setSound(sound(c,clip),AUDIO);
            channel.enableVibration(true);
            channel.setLockscreenVisibility(Notification.VISIBILITY_PRIVATE);
            manager.createNotificationChannel(channel);
        }
        return id;
    }
    public static MediaPlayer preview(Context c){
        String clip=clip(c);
        if(clip.isEmpty())return null;
        MediaPlayer player=new MediaPlayer();
        try {
            player.setAudioAttributes(AUDIO);
            String single=clip.replace("pingmee_voice_","pingmee_preview_");
            player.setDataSource(c,sound(c,single));
            player.setOnPreparedListener(MediaPlayer::start);
            player.setOnCompletionListener(MediaPlayer::reset);
            player.setOnErrorListener((p,what,extra)->{ p.reset();return true; });
            player.prepareAsync();
            return player;
        }catch(Exception ex){player.release();return null;}
    }
}
