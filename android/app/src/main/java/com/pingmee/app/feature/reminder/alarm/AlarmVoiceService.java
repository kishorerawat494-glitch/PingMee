package com.pingmee.app.feature.reminder.alarm;

import android.app.Notification;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.RingtoneManager;
import android.media.ToneGenerator;
import android.net.Uri;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;

import com.pingmee.app.R;
import com.pingmee.app.feature.reminder.data.ReminderStore;
import com.pingmee.app.feature.family.alarm.FamilyAlarmReceiver;
import com.pingmee.app.feature.auth.AuthGateway;
import com.pingmee.app.feature.voice.SoftSpeech;

import java.util.ArrayDeque;
import java.util.Locale;

/** Short user-scheduled audio only, owned by a single foreground playback service. */
public final class AlarmVoiceService extends Service {
    private record Occurrence(long id, int revision, String binding, Uri family) {}
    private static final int SERVICE_NOTIFICATION = 23147;
    private static final long TTS_READY_TIMEOUT = 4_000L;
    private static final long AUDIO_TIMEOUT = 25_000L;
    private static final long PRIVACY_INTERVAL = 500L;
    private static volatile AlarmVoiceService active;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ArrayDeque<Occurrence> pending = new ArrayDeque<>();
    private Occurrence playing;
    private long ticket;
    private int lastStartId;
    private boolean foreground, speakingPrivate;
    private TextToSpeech tts;
    private MediaPlayer player;
    private ToneGenerator tone;
    private AudioFocusRequest focus;
    private SharedPreferences account;
    private final BroadcastReceiver screenOff=new BroadcastReceiver(){
        @Override public void onReceive(Context context,Intent intent){
            if(speakingPrivate&&playing!=null)finish(ticket);
        }
    };
    private final SharedPreferences.OnSharedPreferenceChangeListener ownerChanged=(p,key)->{
        if ("profile-binding".equals(key)) main.post(()->{
            pending.clear();
            if (playing != null) finish(ticket);
        });
    };

    static void cancel(long id) {
        AlarmVoiceService s=active;
        if (s == null) return;
        Runnable cancel=()->{
            s.pending.removeIf(item->item.id()==id);
            if(s.playing!=null&&s.playing.id()==id)s.finish(s.ticket);
        };
        if (Looper.myLooper()==Looper.getMainLooper()) cancel.run(); else s.main.postAtFrontOfQueue(cancel);
    }

    public static void startFamily(Context c,Uri target){
        if(!AlarmVoice.audible(c)||FamilyAlarmReceiver.spokenFor(c,target)==null)return;
        try{
            c.startForegroundService(new Intent(c,AlarmVoiceService.class).setData(target)
                .putExtra("binding",AuthGateway.deliveryBinding(c)));
        }catch(RuntimeException denied){
            if(AlarmVoice.audible(c))FamilyAlarmReceiver.spokenFallback(c,target);
        }
    }

    public static void cancelFamily(Uri target){
        AlarmVoiceService s=active;
        if(s==null||target==null)return;
        // Receiver uses its own lock; never acquire it while cancelling the playback queue.
        s.main.postAtFrontOfQueue(()->{
            s.pending.removeIf(item->target.equals(item.family()));
            if(s.playing!=null&&target.equals(s.playing.family()))s.finish(s.ticket);
        });
    }

    @Override public void onCreate() {
        super.onCreate();
        active=this;
        account=getSharedPreferences("remindai-account",MODE_PRIVATE);
        account.registerOnSharedPreferenceChangeListener(ownerChanged);
        IntentFilter filter=new IntentFilter(Intent.ACTION_SCREEN_OFF);
        if(android.os.Build.VERSION.SDK_INT>=33)registerReceiver(screenOff,filter,Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(screenOff,filter);
    }

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public int onStartCommand(Intent intent,int flags,int startId) {
        lastStartId=startId;
        Occurrence key=intent==null?null:new Occurrence(intent.getLongExtra("id",-1),intent.getIntExtra("rev",-1),intent.getStringExtra("binding"),intent.getData());
        if(!foreground)try{
            AlarmVoice.createChannel(this,AlarmVoice.PLAYBACK_CHANNEL,android.app.NotificationManager.IMPORTANCE_LOW);
            Notification alert=new Notification.Builder(this,AlarmVoice.PLAYBACK_CHANNEL)
                .setSmallIcon(R.drawable.ic_notification).setContentTitle(getString(R.string.pm_alarm_mode))
                .setVisibility(Notification.VISIBILITY_PRIVATE).setShowWhen(false).setOngoing(true).build();
            if(android.os.Build.VERSION.SDK_INT>=android.os.Build.VERSION_CODES.Q){
                startForeground(SERVICE_NOTIFICATION,alert,android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
            }else{
                startForeground(SERVICE_NOTIFICATION,alert);
            }
            foreground=true;
        }catch(RuntimeException unavailable){
            ReminderStore.Reminder reminder=row(key);
            if(reminder!=null&&AlarmVoice.audible(this,reminder))AlertEngine.voiceChimeFallback(this,reminder);
            else if(key!=null&&key.family()!=null&&familyRow(key)!=null&&AlarmVoice.audible(this))
                FamilyAlarmReceiver.spokenFallback(this,key.family());
            stopSelfResult(startId);
            return START_NOT_STICKY;
        }
        if(key!=null&&(key.id()>0||key.family()!=null)&&!key.equals(playing)&&!pending.contains(key))pending.addLast(key);
        if(playing==null)next();
        return START_NOT_STICKY;
    }

    private ReminderStore.Reminder row(Occurrence key) {
        if(key==null||key.family()!=null||key.binding()==null||!key.binding().equals(AlertEngine.accountBinding(this)))return null;
        try(ReminderStore db=new ReminderStore(this)){
            var r=db.get(key.id());
            if(r==null||r.rev()!=key.revision()||!"notified".equals(r.state())||
                !r.owner.equals(db.currentOwner())||!AlarmMode.applies(this,r)||!r.alarm.voice())return null;
            return key.binding().equals(AlertEngine.accountBinding(this))?r:null;
        }catch(RuntimeException revoked){return null;}
    }

    private FamilyAlarmReceiver.SpokenFamily familyRow(Occurrence key){
        if(key==null||key.family()==null||key.binding()==null||!key.binding().equals(AuthGateway.deliveryBinding(this)))return null;
        return FamilyAlarmReceiver.spokenFor(this,key.family());
    }
    private boolean allowedNow() {
        if(playing!=null&&playing.family()!=null)return familyRow(playing)!=null&&AlarmVoice.audible(this);
        var r=row(playing);
        return r!=null&&AlarmVoice.audible(this,r);
    }

    private boolean holds(long token) {return playing!=null&&token==ticket;}

    private void next() {
        if(playing!=null)return;
        for(Occurrence candidate; (candidate=pending.pollFirst())!=null;){
            var r=row(candidate);
            var family=familyRow(candidate);
            if(r==null&&family==null||r!=null&&!AlarmVoice.audible(this,r)||family!=null&&!AlarmVoice.audible(this))continue;
            playing=candidate;
            long token=++ticket;
            if(!requestFocus(token)){
                playing=null;
                continue; // OS denied audio access; keep visual-only notification.
            }
            guard(token);
            if(!holds(token))return;
            if(family!=null){
                if(AlarmVoice.locked(this))chime(token);else speech(token,family.language(),family.text());
            }else choose(token,r);
            return;
        }
        stopSelfResult(lastStartId);
    }

    private boolean requestFocus(long token) {
        AudioManager audio=getSystemService(AudioManager.class);
        if(audio==null)return false;
        try {
            focus=new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(AlarmVoice.AUDIO)
                .setOnAudioFocusChangeListener(change->{if(change<0&&holds(token))finish(token);},main)
                .setWillPauseWhenDucked(true).build();
            if(audio.requestAudioFocus(focus)==AudioManager.AUDIOFOCUS_REQUEST_GRANTED)return true;
        }catch(RuntimeException ignored){}
        focus=null;
        return false;
    }

    private void guard(long token) {
        main.postDelayed(()->{
            if(!holds(token))return;
            if(!allowedNow())finish(token);
            // Pause audio completely if a screen with private text relocks; no replay of private speech.
            else if(speakingPrivate&&AlarmVoice.locked(this))finish(token);
            else guard(token);
        },PRIVACY_INTERVAL);
    }

    private void choose(long token,ReminderStore.Reminder r) {
        boolean locked=AlarmVoice.locked(this);
        var packaged=AlarmVoice.packaged(this,r,!locked||r.alarm.spokenType());
        switch(AlarmVoicePolicy.first(AlarmVoice.audible(this,r),locked,r.alarm.spokenType(),
                r.announcementText!=null&&!r.announcementText.isBlank(),packaged!=null)){
            case TEXT_TO_SPEECH -> speech(token,AlarmVoice.localeVoice(this,r).tag(),r.announcementText);
            case PACKAGED -> clip(token,packaged,false);
            case CHIME -> chime(token);
            case VISUAL -> finish(token);
        }
    }

    private void speech(long token,String language,String announcement) {
        try {
            tts=new TextToSpeech(this,status->main.post(()->ready(token,language,announcement,status)));
            TextToSpeech engine=tts;
            main.postDelayed(()->{
                if(holds(token)&&tts==engine&&!speakingPrivate)fallback(token);
            },TTS_READY_TIMEOUT);
        }catch(RuntimeException unavailable){fallback(token);}
    }

    private void ready(long token,String language,String announcement,int status) {
        if(!holds(token)||tts==null)return;
        if(!allowedNow()){finish(token);return;}
        if(AlarmVoice.locked(this)){fallback(token);return;}
        try {
            Locale locale=Locale.forLanguageTag(language);
            if(status!=TextToSpeech.SUCCESS||!SoftSpeech.selectVoice(tts,locale,"")){fallback(token);return;}
            if(tts.setAudioAttributes(AlarmVoice.AUDIO)!=TextToSpeech.SUCCESS){fallback(token);return;}
            tts.setOnUtteranceProgressListener(new UtteranceProgressListener(){
                @Override public void onStart(String id) {}
                @Override public void onDone(String id) {main.post(()->{if(tts!=null)finish(token);});}
                @Override public void onError(String id) {main.post(()->{if(tts!=null)fallback(token);});}
            });
            speakingPrivate=true;
            if(tts.speak(announcement,TextToSpeech.QUEUE_FLUSH,null,Long.toString(token))!=TextToSpeech.SUCCESS){
                fallback(token);return;
            }
            main.postDelayed(()->{if(holds(token)&&tts!=null)fallback(token);},AUDIO_TIMEOUT);
        }catch(RuntimeException unavailable){fallback(token);}
    }

    private void fallback(long token) {
        if(!holds(token))return;
        releaseAudio();
        if(playing!=null&&playing.family()!=null){if(allowedNow())chime(token);else finish(token);return;}
        var r=row(playing);
        if(r==null||!AlarmVoice.audible(this,r)){finish(token);return;}
        boolean locked=AlarmVoice.locked(this);
        Uri packaged=locked&&!r.alarm.spokenType()?null:AlarmVoice.packaged(this,r,!locked||r.alarm.spokenType());
        if(AlarmVoicePolicy.fallback(packaged!=null)==AlarmVoicePolicy.Step.PACKAGED)clip(token,packaged,false);
        else chime(token);
    }

    private void chime(long token) {
        if(!holds(token))return;
        Uri alarm=RingtoneManager.getActualDefaultRingtoneUri(this,RingtoneManager.TYPE_ALARM);
        if(alarm==null)alarm=RingtoneManager.getActualDefaultRingtoneUri(this,RingtoneManager.TYPE_NOTIFICATION);
        if(alarm!=null)clip(token,alarm,true);else tone(token);
    }

    private void clip(long token,Uri uri,boolean isChime) {
        if(!holds(token))return;
        if(!allowedNow()){finish(token);return;}
        try {
            MediaPlayer media=new MediaPlayer();
            player=media;
            media.setAudioAttributes(isChime?new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build():AlarmVoice.AUDIO);
            media.setDataSource(this,uri);
            media.setOnPreparedListener(p->{
                if(!holds(token)||player!=p)return;
                if(!allowedNow()){finish(token);return;}
                try {p.start();}catch(RuntimeException failed){clipFailed(token,isChime);}
            });
            media.setOnCompletionListener(p->{if(player==p)finish(token);});
            media.setOnErrorListener((p,what,extra)->{
                if(player==p)clipFailed(token,isChime);
                return true;
            });
            media.prepareAsync();
            main.postDelayed(()->{if(holds(token)&&player==media)clipFailed(token,isChime);},AUDIO_TIMEOUT);
        }catch(Exception unavailable){clipFailed(token,isChime);}
    }

    private void clipFailed(long token,boolean isChime) {
        if(!holds(token))return;
        releaseAudio();
        if(isChime)tone(token);else chime(token);
    }

    private void tone(long token) {
        var r=row(playing);
        if(!holds(token)||!allowedNow()){finish(token);return;}
        try{
            tone=new ToneGenerator(AudioManager.STREAM_ALARM,70);
            if(!tone.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD,1200))audioFallback(r);
            main.postDelayed(()->finish(token),1300);
        }catch(RuntimeException unavailable){
            audioFallback(r);finish(token);
        }
    }

    private void audioFallback(ReminderStore.Reminder r){
        if(r!=null)AlertEngine.voiceChimeFallback(this,r);
        else if(playing!=null&&playing.family()!=null&&allowedNow())FamilyAlarmReceiver.spokenFallback(this,playing.family());
    }

    private void releaseAudio() {
        speakingPrivate=false;
        TextToSpeech speech=tts;tts=null;
        if(speech!=null){try{speech.stop();}catch(RuntimeException ignored){}try{speech.shutdown();}catch(RuntimeException ignored){}}
        MediaPlayer media=player;player=null;
        if(media!=null)try{media.release();}catch(RuntimeException ignored){}
        ToneGenerator old=tone;tone=null;
        if(old!=null){try{old.stopTone();}catch(RuntimeException ignored){}try{old.release();}catch(RuntimeException ignored){}}
    }

    private void releaseFocus() {
        AudioFocusRequest request=focus;focus=null;
        AudioManager audio=getSystemService(AudioManager.class);
        if(request!=null&&audio!=null)try{audio.abandonAudioFocusRequest(request);}catch(RuntimeException ignored){}
    }

    private void finish(long token) {
        if(!holds(token))return;
        playing=null;
        releaseAudio();
        releaseFocus();
        main.post(this::next);
    }

    @Override public void onDestroy() {
        if(active==this)active=null;
        if(account!=null)account.unregisterOnSharedPreferenceChangeListener(ownerChanged);
        try{unregisterReceiver(screenOff);}catch(IllegalArgumentException ignored){}
        playing=null;pending.clear();
        main.removeCallbacksAndMessages(null);
        releaseAudio();releaseFocus();
        if(foreground)stopForeground(STOP_FOREGROUND_REMOVE);
        super.onDestroy();
    }
}
