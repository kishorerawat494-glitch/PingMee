package com.pingmee.app.feature.voice;


import com.pingmee.app.feature.auth.AuthGateway;
import android.media.*;
import android.media.audiofx.AcousticEchoCanceler;
import android.os.SystemClock;
import android.util.Base64;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import javax.net.ssl.SSLParameters;
import org.java_websocket.client.WebSocketClient;
import org.java_websocket.handshake.ServerHandshake;
import org.json.*;

public final class LiveVoice implements Runnable {
    public interface Listener { void event(String state,String role,String value); }
    private final AuthGateway auth;
    private final String mode,target,owner,style;
    private final float rate;
    private final LiveTokenRequest tokenRequest=new LiveTokenRequest();
    private final java.util.concurrent.atomic.AtomicReference<LiveVoiceState.Error> terminalError=new java.util.concurrent.atomic.AtomicReference<>();
    private volatile Thread captureThread;
    private final Listener listener;
    private final java.util.function.BooleanSupplier consent;
    private volatile boolean stopped, ready, remoteClosed;
    private volatile boolean inputSent;
    private volatile AudioRecord mic;
    private volatile AudioTrack speaker;
    private volatile WebSocketClient ws;
    private final CountDownLatch setupReady=new CountDownLatch(1);
    private final ArrayBlockingQueue<byte[]> play=new ArrayBlockingQueue<>(24);
    private final byte[] interrupt=new byte[0];
    private final VoiceToolLedger ledger=new VoiceToolLedger(256);
    private final java.time.ZoneId deviceZone=java.time.ZoneId.systemDefault();
    private final StructuredVoiceActions actions;
    private final LiveVoiceState events;
    private final String thinking;
    private final StringBuilder heard=new StringBuilder();
    private java.time.ZonedDateTime heardAt;
    private final java.util.concurrent.atomic.AtomicLong utteranceEpoch=new java.util.concurrent.atomic.AtomicLong();
    private final java.util.concurrent.ExecutorService tools=java.util.concurrent.Executors.newSingleThreadExecutor();
    private final java.util.concurrent.atomic.AtomicBoolean toolBusy=new java.util.concurrent.atomic.AtomicBoolean();
    private long lastAmplitude;
    private volatile long lastSpeechAt, firstSpeechAt;
    private static final long SPEECH_END_SILENCE_MS=550;
    private boolean transcriptFinished;
    private final java.util.concurrent.atomic.AtomicBoolean reviewPending=new java.util.concurrent.atomic.AtomicBoolean();


    public LiveVoice(AuthGateway auth,String kind,String target,String owner,String style,double rate,
          java.util.function.BooleanSupplier consent,Listener listener,StructuredVoiceActions actions,LiveVoiceState events,String thinking){
        this.actions=actions;this.events=events;this.thinking=thinking;
        this.auth=auth;this.owner=owner;this.style=VoicePreferenceRules.style(style);this.rate=VoicePreferenceRules.rate(rate);
        this.mode=switch(kind){case "interpret" -> "translate";case "reminder" -> "reminder";case "talk" -> "live";default -> throw new IllegalArgumentException("Invalid Live mode");};
        if("reminder".equals(mode)&&(actions==null||events==null))throw new IllegalArgumentException("Structured reminder handler required");
        this.target=target;this.listener=listener;this.consent=consent;
    }
    private boolean allowed(){return !stopped&&VoiceRecoveryRules.canContinue(consent.getAsBoolean(),owner,auth==null?"":auth.familyOwner());
    }
    public void stop(){
        synchronized(this){if(stopped)return;stopped=true;}
        utteranceEpoch.incrementAndGet();tools.shutdownNow();setupReady.countDown();
        Thread worker=captureThread;if(worker!=null&&worker!=Thread.currentThread())worker.interrupt();
        tokenRequest.cancel();closeMicrophone();
        try{WebSocketClient socket=ws;if(socket!=null)socket.close();}catch(RuntimeException ignored){}
        try{AudioTrack a=speaker;if(a!=null){a.pause();a.flush();}}catch(RuntimeException ignored){}
    }
    private void closeMicrophone(){try{AudioRecord a=mic;if(a!=null)a.stop();}catch(RuntimeException ignored){}}
    private void emit(String state,String role,String value){
        if(stopped)return;
        listener.event(state,role,value);
        if(events==null)return;
        switch(state){
            case "listening" -> events.stage(LiveVoiceState.Stage.LISTENING,value);
            case "text" -> events.transcript("input".equals(role),value);
            case "planning" -> events.stage(LiveVoiceState.Stage.PLANNING,value);
            case "idle" -> events.stage(LiveVoiceState.Stage.IDLE,value);
            case "interrupted" -> events.stage(LiveVoiceState.Stage.INTERRUPTED,value);
        }
    }
    private void resetUtterance(){heard.setLength(0);heardAt=null;transcriptFinished=false;}
    private boolean structured(){return actions!=null&&events!=null&&"reminder".equals(mode);}
    private void sendStructured(String id,String name,JSONObject result){
        if(!allowed()||ws==null||!ws.isOpen())return;
        try{
            JSONObject reply=new JSONObject().put("id",id).put("name",name).put("response",result);
            ws.send(new JSONObject().put("toolResponse",new JSONObject().put("functionResponses",new JSONArray().put(reply))).toString());
        }catch(JSONException|RuntimeException failed){endWith(LiveVoiceState.Error.PROTOCOL);}
    }
    private static JSONObject outcome(String status) throws JSONException{return new JSONObject().put("status",status);}
    private void structuredTool(JSONObject call)throws JSONException{
        String name=call.optString("name"),id=call.optString("id");
        JSONObject args=call.optJSONObject("args");
        if(!java.util.Set.of("create_tasks","ask_clarification","update_or_cancel_task").contains(name)||
            !ready||!inputSent||id.isBlank()||id.length()>256||args==null){
            endWith(LiveVoiceState.Error.PROTOCOL);return;
        }
        VoiceToolLedger.Decision decision=ledger.record(id);
        if(decision!=VoiceToolLedger.Decision.NEW){sendStructured(id,name,outcome(decision==VoiceToolLedger.Decision.DUPLICATE?"duplicate":"rejected"));return;}
        if(reviewPending.get()||!toolBusy.compareAndSet(false,true)){sendStructured(id,name,outcome("busy"));return;}
        long quietFor=SystemClock.elapsedRealtime()-lastSpeechAt;
        boolean complete=transcriptFinished||firstSpeechAt>0&&lastSpeechAt-firstSpeechAt>=150&&quietFor>=SPEECH_END_SILENCE_MS;
        final String evidence=complete?heard.toString():"";
        final java.time.ZonedDateTime received=heardAt;
        if(!"ask_clarification".equals(name))resetUtterance();
        final long epoch=utteranceEpoch.get();
        try{tools.execute(()->{
            java.util.function.BooleanSupplier active=()->allowed()&&!remoteClosed&&epoch==utteranceEpoch.get();
            try{
                if(!active.getAsBoolean())return;
                switch(name){
                    case "ask_clarification" -> {
                        var question=StructuredVoicePlan.clarification(args);
                        if(!active.getAsBoolean())return;
                        events.clarification(question);
                        sendStructured(id,name,outcome("awaiting_user"));
                    }
                    case "create_tasks" -> {
                        var drafts=StructuredVoicePlan.tasks(args,deviceZone,java.time.Instant.now());
                        if(!active.getAsBoolean())return;
                        if(received==null||!StructuredVoicePlan.grounded(drafts,evidence,received)){
                            reviewPending.set(true);events.reviewCreate(drafts,actions,active,()->reviewPending.set(false));
                            sendStructured(id,name,outcome("needs_review"));return;
                        }
                        var saved=actions.save(drafts,active);
                        if(!allowed())return;
                        events.created(saved,actions);
                        JSONArray rows=new JSONArray();
                        for(var t:saved)rows.put(new JSONObject().put("title",t.title()).put("due_date",t.date())
                            .put("due_time",t.time()).put("timezone",t.timezone()).put("alarm",t.alarmStatus()));
                        sendStructured(id,name,outcome("saved").put("count",saved.size()).put("tasks",rows));
                    }
                    case "update_or_cancel_task" -> {
                        var change=actions.preview(StructuredVoicePlan.change(args),active);
                        if(!active.getAsBoolean())return;
                        if(change==null){sendStructured(id,name,outcome("clarify_target"));return;}
                        reviewPending.set(true);events.reviewChange(change,actions,active,()->reviewPending.set(false));
                        sendStructured(id,name,outcome("needs_review"));
                    }
                }
            }catch(IllegalArgumentException | java.time.DateTimeException rejected){
                try{if(active.getAsBoolean())sendStructured(id,name,outcome("rejected"));}catch(JSONException malformed){endWith(LiveVoiceState.Error.PROTOCOL);}
            }catch(Exception failure){
                if(active.getAsBoolean())endWith(LiveVoiceState.Error.SERVICE_UNAVAILABLE);
            }finally{toolBusy.set(false);}
        });}catch(java.util.concurrent.RejectedExecutionException cancelled){
            toolBusy.set(false);
            if(!stopped)endWith(LiveVoiceState.Error.SERVICE_UNAVAILABLE);
        }
    }

    private void endWith(LiveVoiceState.Error error){terminalError.compareAndSet(null,error);ended();}
    private void ended(){remoteClosed=true;setupReady.countDown();closeMicrophone();}
    private void receive(String message){
        if(stopped)return;
        if(message.length()>1_000_000){endWith(LiveVoiceState.Error.PROTOCOL);return;}
        if(!allowed()){ended();return;}
        try{
            JSONObject frame=new JSONObject(message);
            if(frame.has("setupComplete")){ready=true;setupReady.countDown();return;}
            if(frame.has("goAway")){ended();return;}
            if(frame.has("toolCallCancellation")){utteranceEpoch.incrementAndGet();resetUtterance();}
            JSONObject toolCall=frame.optJSONObject("toolCall");
            if(toolCall!=null){
                JSONArray calls=toolCall.optJSONArray("functionCalls");
                if(!structured()||calls==null||calls.length()<1||calls.length()>3){endWith(LiveVoiceState.Error.PROTOCOL);return;}
                for(int i=0;i<calls.length();i++)structuredTool(calls.getJSONObject(i));
                return;
            }
            JSONObject content=frame.optJSONObject("serverContent");if(content==null||!ready||!inputSent)return;
            JSONObject in=content.optJSONObject("inputTranscription"),out=content.optJSONObject("outputTranscription");
            if(in!=null&&!in.optString("text").isEmpty()){
                String text=in.optString("text");
                if(structured()){
                    if(transcriptFinished)resetUtterance();
                    if(heardAt==null)heardAt=java.time.ZonedDateTime.now(deviceZone);
                    if(heard.length()+text.length()<=2400)heard.append(text);
                    else {heard.setLength(0);heard.append("?");}
                }
                emit("text","input",text);
            }
            if(structured()&&in!=null&&in.optBoolean("finished"))transcriptFinished=true;
            if(out!=null&&!out.optString("text").isEmpty())emit("text","output",out.optString("text"));
            if(content.optBoolean("interrupted")){
                utteranceEpoch.incrementAndGet();resetUtterance();
                byte[] dropped;while((dropped=play.poll())!=null)Arrays.fill(dropped,(byte)0);
                play.offer(interrupt);emit("interrupted","","");
            }
            String interaction=content.optString("interactionStatus");
            if(interaction.isEmpty())interaction=content.optString("interaction_status");
            if("IN_PROGRESS".equals(interaction))emit("planning","","");
            if("IDLE".equals(interaction)||interaction.isEmpty()&&content.optBoolean("turnComplete")){
                resetUtterance();emit("idle","","");
            }
            JSONObject turn=content.optJSONObject("modelTurn");
            JSONArray parts=turn==null?null:turn.optJSONArray("parts");
            for(int i=0;parts!=null&&i<parts.length();i++){
                JSONObject data=parts.getJSONObject(i).optJSONObject("inlineData");
                if(data==null||!data.optString("mimeType").startsWith("audio/pcm"))continue;
                String base64=data.optString("data");
                if(!base64.isEmpty()){
                    byte[] audio=Base64.decode(base64,Base64.DEFAULT);
                    if(!play.offer(audio)){Arrays.fill(audio,(byte)0);endWith(LiveVoiceState.Error.AUDIO_UNAVAILABLE);return;}
                }
            }
        }catch(JSONException|IllegalArgumentException malformed){endWith(LiveVoiceState.Error.PROTOCOL);}
    }
    private WebSocketClient startSocket(GeminiSession session)throws Exception{
        URI url=URI.create(GeminiSession.WS+"?access_token="+URLEncoder.encode(session.token,"UTF-8"));
        final String setup=new JSONObject().put("setup",session.setup).toString();
        return new WebSocketClient(url){
            @Override protected void onSetSSLParameters(SSLParameters parameters){parameters.setEndpointIdentificationAlgorithm("HTTPS");}
            @Override public void onOpen(ServerHandshake h){if(!allowed())close();else try{send(setup);}catch(RuntimeException failed){endWith(LiveVoiceState.Error.NETWORK);}}
            @Override public void onMessage(String text){receive(text);}
            @Override public void onMessage(ByteBuffer b){if(b.remaining()<=1_000_000)receive(StandardCharsets.UTF_8.decode(b).toString());else endWith(LiveVoiceState.Error.PROTOCOL);}
            @Override public void onClose(int code,String reason,boolean remote){ended();}
            @Override public void onError(Exception e){endWith(LiveVoiceState.Error.NETWORK);}
        };
    }
    private Thread playAudio(){
        Thread t=new Thread(()->{
            try{
                while(!stopped&&!remoteClosed){
                    byte[] audio=play.poll(100,TimeUnit.MILLISECONDS);
                    if(audio==null)continue;
                    if(!allowed()){Arrays.fill(audio,(byte)0);ended();break;}
                    AudioTrack track=speaker;if(track==null){Arrays.fill(audio,(byte)0);break;}
                    if(audio==interrupt){track.pause();track.flush();if(!stopped)track.play();continue;}
                    try{
                       for(int offset=0;allowed()&&!remoteClosed&&offset<audio.length&&!play.contains(interrupt);){
                         int written=track.write(audio,offset,audio.length-offset,AudioTrack.WRITE_NON_BLOCKING);
                         if(written<0)throw new IllegalStateException();
                         if(written==0)Thread.sleep(10);else offset+=written;
                       }
                    }finally{Arrays.fill(audio,(byte)0);}
                }
            }catch(InterruptedException cancelled){Thread.currentThread().interrupt();}catch(RuntimeException failed){endWith(LiveVoiceState.Error.AUDIO_UNAVAILABLE);}
        },"PingMee Live playback");
        t.start();return t;
    }
    @Override public void run(){
        AcousticEchoCanceler echo=null;Thread player=null;byte[] buffer=new byte[3200];
        captureThread=Thread.currentThread();
        boolean reachedEnd=false;
        try{
            if(!allowed())throw new GeminiSession.Failure(LiveVoiceState.Error.CONSENT_REQUIRED);
            if(events!=null)events.stage(LiveVoiceState.Stage.CONNECTING,"");
            GeminiSession session=GeminiSession.open(auth,mode,target,owner,style,structured()?deviceZone:null,thinking,tokenRequest);
            if(!allowed())throw new GeminiSession.Failure(LiveVoiceState.Error.CONSENT_REQUIRED);
            ws=startSocket(session);
            if(stopped){ws.close();return;}
            ws.connect();
            if(!setupReady.await(12,TimeUnit.SECONDS)||!ready||remoteClosed){if(!stopped)throw new GeminiSession.Failure(LiveVoiceState.Error.NETWORK);return;}
            if(!allowed())throw new GeminiSession.Failure(LiveVoiceState.Error.CONSENT_REQUIRED);
            final int in=AudioRecord.getMinBufferSize(16000,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT);
            final int out=AudioTrack.getMinBufferSize(24000,AudioFormat.CHANNEL_OUT_MONO,AudioFormat.ENCODING_PCM_16BIT);
            if(in<=0||out<=0)throw new GeminiSession.Failure(LiveVoiceState.Error.AUDIO_UNAVAILABLE);
            mic=new AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION,16000,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT,Math.max(in,9600));
            if(AcousticEchoCanceler.isAvailable())try{echo=AcousticEchoCanceler.create(mic.getAudioSessionId());if(echo!=null)echo.setEnabled(true);}catch(RuntimeException ignored){}
            speaker=new AudioTrack.Builder().setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
              .setAudioFormat(new AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(24000).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
              .setBufferSizeInBytes(Math.max(out,9600)).setTransferMode(AudioTrack.MODE_STREAM).build();
            if(stopped)return;if(remoteClosed)throw new GeminiSession.Failure(LiveVoiceState.Error.NETWORK);
            if(!allowed())throw new GeminiSession.Failure(LiveVoiceState.Error.CONSENT_REQUIRED);
            if(mic.getState()!=AudioRecord.STATE_INITIALIZED||speaker.getState()!=AudioTrack.STATE_INITIALIZED)throw new GeminiSession.Failure(LiveVoiceState.Error.AUDIO_UNAVAILABLE);
            // Device playback speed only; no unsupported provider rate field or extra API request.
            try{speaker.setPlaybackParams(speaker.getPlaybackParams().setSpeed(rate).setPitch(1.0f));}catch(RuntimeException unsupported){/* Default playback rate. */}
            if(!allowed())throw new GeminiSession.Failure(LiveVoiceState.Error.CONSENT_REQUIRED);
            speaker.play();player=playAudio();
            if(!allowed())throw new GeminiSession.Failure(LiveVoiceState.Error.CONSENT_REQUIRED);
            mic.startRecording();
            if(stopped)return;if(remoteClosed)throw new GeminiSession.Failure(LiveVoiceState.Error.NETWORK);
            if(mic.getRecordingState()!=AudioRecord.RECORDSTATE_RECORDING)throw new GeminiSession.Failure(LiveVoiceState.Error.AUDIO_UNAVAILABLE);
            emit("listening","","");
            long deadline=SystemClock.elapsedRealtime()+9*60*1000L;
            while(allowed()&&!remoteClosed&&SystemClock.elapsedRealtime()<deadline){
                int n=mic.read(buffer,0,buffer.length,AudioRecord.READ_BLOCKING);
                if(stopped||remoteClosed)break;if(n<=0)throw new GeminiSession.Failure(LiveVoiceState.Error.AUDIO_UNAVAILABLE);
                if(reviewPending.get())continue; // Never transmit mic input behind a native approval dialog.
                if(events!=null){
                    long sampleAt=SystemClock.elapsedRealtime();
                    double squared=0;int samples=n/2;
                    for(int i=0;i+1<n;i+=2){short pcm=(short)((buffer[i]&255)|buffer[i+1]<<8);double x=pcm/32768.0;squared+=x*x;}
                    if(samples>0){
                        float amplitude=(float)Math.sqrt(squared/samples);
                        if(amplitude>=0.014f){
                            if(lastSpeechAt==0||sampleAt-lastSpeechAt>=SPEECH_END_SILENCE_MS){
                                firstSpeechAt=sampleAt;
                                if(lastSpeechAt>0)utteranceEpoch.incrementAndGet();
                            }
                            lastSpeechAt=sampleAt;
                        }
                        if(sampleAt-lastAmplitude>=60){lastAmplitude=sampleAt;events.amplitude(amplitude);}
                    }
                }
                String data=Base64.encodeToString(buffer,0,n,Base64.NO_WRAP);
                synchronized(auth){
                    GeminiSession.requireOwner(auth,owner);
                    if(!allowed()||remoteClosed)break;
                    inputSent=true;
                    ws.send(new JSONObject().put("realtimeInput",new JSONObject().put("audio",new JSONObject()
                        .put("data",data).put("mimeType","audio/pcm;rate=16000"))).toString());
                }
            }
            if(!allowed()&&!stopped)terminalError.compareAndSet(null,LiveVoiceState.Error.CONSENT_REQUIRED);
            else if(remoteClosed)terminalError.compareAndSet(null,LiveVoiceState.Error.NETWORK);
            reachedEnd=true;
        }catch(GeminiSession.Failure e){
            terminalError.compareAndSet(null,e.error);
        }catch(InterruptedException cancelled){
            Thread.currentThread().interrupt();
            terminalError.compareAndSet(null,LiveVoiceState.Error.NETWORK);
        }catch(IOException failed){
            terminalError.compareAndSet(null,LiveVoiceState.Error.NETWORK);
        }catch(Exception failed){
            terminalError.compareAndSet(null,LiveVoiceState.Error.AUDIO_UNAVAILABLE);
        }finally{
            LiveVoiceState.Error error=terminalError.get();
            boolean notify=!stopped&&(error!=null||reachedEnd);
            stop();captureThread=null;Arrays.fill(buffer,(byte)0);
            if(player!=null){player.interrupt();try{player.join(500);}catch(InterruptedException ignored){}}
            for(byte[] b:play)Arrays.fill(b,(byte)0);play.clear();
            if(echo!=null)echo.release();
            AudioRecord a=mic;mic=null;if(a!=null)a.release();
            AudioTrack b=speaker;speaker=null;if(b!=null)b.release();
            if(notify){
                if(events!=null){
                    if(error!=null)events.error(error);
                    else events.stage(LiveVoiceState.Stage.ENDED,"");
                }
                listener.event(error==null?"done":"error","","");
            }
        }
    }
}
