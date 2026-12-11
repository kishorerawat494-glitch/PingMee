package com.pingmee.app.feature.voice;

import android.content.Context;
import android.media.AudioAttributes;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import java.util.Locale;
import java.util.function.BooleanSupplier;

/** Speaks trusted app copy with installed voices, without recording or caching audio. */
final class ReminderReplySpeech implements AutoCloseable {
    private static final long INIT_TIMEOUT_MS=6_000, REPLY_TIMEOUT_MS=30_000, ECHO_TAIL_MS=250;
    private final Context app;
    private final float rate;
    private final String style;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final ReminderReplyQueue<Reply> queue=new ReminderReplyQueue<>();
    private boolean closed, initialized, available;
    private long suppressUntil;
    private TextToSpeech engine;
    private Runnable watchdog;
    private record Reply(String text, Locale locale) {}

    ReminderReplySpeech(Context context,float rate,String style){
        app=context.getApplicationContext();this.rate=rate;this.style=style;
    }

    synchronized boolean suppressInput(){
        return !closed&&(queue.busy()||SystemClock.elapsedRealtime()<suppressUntil);
    }

    synchronized void say(String phrase,Locale locale){
        if(closed||phrase==null||phrase.isBlank()||(initialized&&!available))return;
        if(queue.offer(new Reply(phrase,locale)))main.post(this::pump);
    }

    /** A network disconnect must not cut an already-queued local confirmation. */
    void drainIfAllowed(BooleanSupplier allowed)throws InterruptedException{
        long deadline=SystemClock.elapsedRealtime()+REPLY_TIMEOUT_MS+INIT_TIMEOUT_MS;
        while(allowed.getAsBoolean()){
            synchronized(this){
                long remaining=deadline-SystemClock.elapsedRealtime();
                if(closed||!queue.busy()||remaining<=0)return;
                wait(Math.min(remaining,200));
            }
        }
    }

    void prepare(){main.post(this::initializeIfNeeded);}

    private synchronized void initializeIfNeeded(){
        if(closed||initialized||engine!=null)return;
        try{
            engine=new TextToSpeech(app,status->main.post(()->initialize(status)));
            main.postDelayed(()->initialize(TextToSpeech.ERROR),INIT_TIMEOUT_MS);
        }catch(RuntimeException unavailable){initialize(TextToSpeech.ERROR);}
    }

    private synchronized void pump(){
        if(closed||!queue.busy())return;
        if(!initialized){initializeIfNeeded();return;}
        if(!available){queue.clear();notifyAll();return;}
        var entry=queue.startNext();
        if(entry==null)return;
        try{
            var r=entry.value();
            if(!SoftSpeech.selectVoice(engine,r.locale(),"",style)
                    ||engine.speak(r.text(),TextToSpeech.QUEUE_ADD,SoftSpeech.configure(engine,rate,true),
                        Long.toString(entry.id()))!=TextToSpeech.SUCCESS){
                finish(entry.id());return;
            }
            watchdog=()->{
                synchronized(this){
                    if(closed||!queue.finish(entry.id()))return;
                    watchdog=null;
                    try{engine.stop();}catch(RuntimeException ignored){}
                    finishCycle();
                }
            };
            main.postDelayed(watchdog,REPLY_TIMEOUT_MS);
        }catch(RuntimeException unavailable){finish(entry.id());}
    }

    private synchronized void initialize(int status){
        if(closed||initialized)return;
        initialized=true;available=status==TextToSpeech.SUCCESS&&engine!=null;
        if(available)try{
            engine.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build());
            available=engine.setOnUtteranceProgressListener(new UtteranceProgressListener(){
                @Override public void onStart(String id){}
                @Override public void onDone(String id){postFinish(id);}
                @Override public void onError(String id){postFinish(id);}
                @Override public void onStop(String id,boolean interrupted){postFinish(id);}
            })==TextToSpeech.SUCCESS;
        }catch(RuntimeException unavailable){available=false;}
        pump();
    }

    private void postFinish(String id){
        try{long seq=Long.parseLong(id);main.post(()->finish(seq));}
        catch(NumberFormatException ignored){}
    }
    private synchronized void finish(long seq){
        if(closed||!queue.finish(seq))return;
        if(watchdog!=null){main.removeCallbacks(watchdog);watchdog=null;}
        finishCycle();
    }
    private void finishCycle(){
        suppressUntil=SystemClock.elapsedRealtime()+ECHO_TAIL_MS;
        notifyAll();
        main.post(this::pump);
    }

    @Override public synchronized void close(){
        if(closed)return;
        closed=true;queue.clear();suppressUntil=0;notifyAll();
        main.removeCallbacksAndMessages(null);
        main.post(()->{
            var t=engine;engine=null;
            if(t!=null){try{t.stop();}catch(RuntimeException ignored){}
                try{t.shutdown();}catch(RuntimeException ignored){}}
        });
    }
}
