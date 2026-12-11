package com.pingmee.app.feature.reminder.alarm;

import com.pingmee.app.R;
import com.pingmee.app.feature.reminder.data.NativeCopy;
import com.pingmee.app.feature.reminder.data.ReminderStore;

import android.app.KeyguardManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.net.Uri;

public final class AlarmVoice {
    static final AudioAttributes AUDIO = new AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build();
    static final String CHANNEL = "alarm-voice-dynamic-v2";
    static final String PLAYBACK_CHANNEL = "alarm-voice-playback-v2";
    private AlarmVoice() {}

    static LocaleVoice localeVoice(Context c, ReminderStore.Reminder r) {
        String tag = r.language == null || r.language.isBlank() ? NativeCopy.language(c) : r.language;
        return new LocaleVoice(tag, AlarmVoicePolicy.packagedLanguage(tag));
    }
    record LocaleVoice(String tag, String packagedLanguage) {}

    private static String clip(Context c, String lang) {
        if (lang.isEmpty()) return "";
        String name = "pingmee_voice_" + lang;
        return c.getResources().getIdentifier(name, "raw", c.getPackageName()) != 0 ? name : "";
    }

    public static boolean available(Context c){return !clip(c,AlarmVoicePolicy.packagedLanguage(NativeCopy.language(c))).isEmpty();}

    private static Uri sound(Context c,String clip){
        return clip.isEmpty()?null:Uri.parse("android.resource://"+c.getPackageName()+"/raw/"+clip);
    }

    static Uri packaged(Context c, ReminderStore.Reminder r, boolean maySpeakType) {
        String generic = clip(c, localeVoice(c,r).packagedLanguage());
        if (!generic.isEmpty() && maySpeakType && AlarmCopyRules.medicine(r.title())) {
            String contextual = generic.replace("pingmee_voice_", "pingmee_medicine_");
            if (c.getResources().getIdentifier(contextual, "raw", c.getPackageName()) != 0)
                return sound(c,contextual);
        }
        return sound(c,generic);
    }

    static boolean locked(Context c) {
        KeyguardManager keyguard = c.getSystemService(KeyguardManager.class);
        return keyguard == null || keyguard.isKeyguardLocked() || keyguard.isDeviceLocked();
    }

    static boolean audible(Context c) {
        try {
            AudioManager audio = c.getSystemService(AudioManager.class);
            NotificationManager manager = c.getSystemService(NotificationManager.class);
            if (audio == null || manager == null || !manager.areNotificationsEnabled()) return false;
            int mode=audio.getMode(), filter=manager.getCurrentInterruptionFilter();
            boolean dnd = filter != NotificationManager.INTERRUPTION_FILTER_ALL
                && filter != NotificationManager.INTERRUPTION_FILTER_ALARMS;
            if(filter==NotificationManager.INTERRUPTION_FILTER_PRIORITY)try{
                var policy=android.os.Build.VERSION.SDK_INT>=30?manager.getConsolidatedNotificationPolicy():manager.getNotificationPolicy();
                dnd=policy==null||(policy.priorityCategories&NotificationManager.Policy.PRIORITY_CATEGORY_ALARMS)==0;
            }catch(SecurityException ignored){/* Do not bypass DND if the applicable settings are unknown. */}
            NotificationChannel channel=manager.getNotificationChannel(CHANNEL);
            return AlarmVoicePolicy.canSound(mode == AudioManager.MODE_IN_CALL || mode == AudioManager.MODE_IN_COMMUNICATION,
                audio.getRingerMode() != AudioManager.RINGER_MODE_NORMAL,
                dnd,
                audio.getStreamVolume(AudioManager.STREAM_ALARM) > 0 && channel != null
                    && channel.getImportance() >= NotificationManager.IMPORTANCE_DEFAULT);
        } catch (RuntimeException ex) {
            return false;
        }
    }

    static boolean audible(Context c, ReminderStore.Reminder r) {
        if(!audible(c))return false;
        String lang=localeVoice(c,r).packagedLanguage();
        if(lang.isEmpty())return true;
        var notices=c.getSystemService(NotificationManager.class);
        String prefix=AlarmCopyRules.medicine(r.title())&&(!locked(c)||r.alarm.spokenType())?"pingmee_medicine_":"pingmee_voice_";
        NotificationChannel previous=notices.getNotificationChannel("alarm-voice-"+prefix+lang+"-v1");
        // Do not turn an explicitly disabled/muted legacy spoken channel into a sounding alarm.
        return previous==null||(previous.getImportance()>=NotificationManager.IMPORTANCE_DEFAULT&&previous.getSound()!=null);
    }

    public static String channel(Context c, ReminderStore.Reminder reminder) {
        createChannel(c, CHANNEL, NotificationManager.IMPORTANCE_HIGH);
        return CHANNEL;
    }

    static void createChannel(Context c, String id, int importance) {
        createChannel(c,id,importance,c.getString(R.string.pm_alarm_mode));
    }

    static void createChannel(Context c, String id, int importance, String label) {
        NotificationManager manager = c.getSystemService(NotificationManager.class);
        if (manager.getNotificationChannel(id) != null) return;
        NotificationChannel channel = new NotificationChannel(id,label,importance);
        // A foreground service owns the short TTS/clip/chime. The notification is visual-only.
        channel.setSound(null,null);
        channel.enableVibration(false);
        channel.setLockscreenVisibility(Notification.VISIBILITY_PRIVATE);
        manager.createNotificationChannel(channel);
    }

    /** Only called for a live occurrence, never for a boot or reconciliation pass. */
    static boolean start(Context c, ReminderStore.Reminder r) {
        if (!audible(c,r)) return true;
        try {
            c.startForegroundService(new Intent(c,AlarmVoiceService.class)
                .putExtra("id",r.id()).putExtra("rev",r.rev()).putExtra("binding",AlertEngine.accountBinding(c)));
            return true;
        } catch (RuntimeException unavailable) {
            return false;
        }
    }

    static void stop(long id) { AlarmVoiceService.cancel(id); }

    public static MediaPlayer preview(Context c){
        String clip=clip(c,AlarmVoicePolicy.packagedLanguage(NativeCopy.language(c)));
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
