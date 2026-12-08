package com.pingmee.app.ui;

import android.app.NotificationManager;
import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.SoundPool;
import android.os.Build;
import android.os.SystemClock;
import android.view.HapticFeedbackConstants;
import android.view.View;

public final class UiFeedback {
    private final Context context;
    private SoundPool sounds;
    private int sample, stream;
    private boolean ready;
    private long lastAudio = -1000;
    public UiFeedback(Context context){this.context=context;}
    public void prepare(){
        if(sounds!=null)return;
        SoundPool pool=null;
        try(AssetFileDescriptor file=context.getAssets().openFd("ui-chime.wav")){
            pool=new SoundPool.Builder().setMaxStreams(1).setAudioAttributes(
                new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build();
            sounds=pool;
            pool.setOnLoadCompleteListener((me,id,error)->{if(sounds==me&&id==sample)ready=error==0;});
            sample=pool.load(file,1);
        }catch(java.io.IOException|RuntimeException ignored){
            if(pool!=null)pool.release();
            sounds=null;sample=0;ready=false;
        }
    }
    public void mic(View target){target.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);}
    public void confirm(View target,boolean audible){
        target.performHapticFeedback(Build.VERSION.SDK_INT>=30?HapticFeedbackConstants.CONFIRM:HapticFeedbackConstants.CLOCK_TICK);
        if(!audible||!ready||sounds==null)return;
        try{
            AudioManager audio=context.getSystemService(AudioManager.class);
            NotificationManager notifications=context.getSystemService(NotificationManager.class);
            if(audio==null||notifications==null||audio.getRingerMode()!=AudioManager.RINGER_MODE_NORMAL
                ||audio.getStreamVolume(AudioManager.STREAM_MUSIC)==0
                ||notifications.getCurrentInterruptionFilter()!=NotificationManager.INTERRUPTION_FILTER_ALL)return;
            long now=SystemClock.elapsedRealtime();
            if(now-lastAudio<300)return;
            lastAudio=now;stream=sounds.play(sample,.42f,.42f,1,0,1f);
        }catch(RuntimeException ignored){}
    }
    public void stop(){if(sounds!=null&&stream!=0){sounds.stop(stream);stream=0;}}
    public void close(){if(sounds!=null){sounds.release();sounds=null;}ready=false;}
}
