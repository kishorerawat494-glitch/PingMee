package com.pingmee.app.feature.voice;


import com.pingmee.app.feature.auth.AuthGateway;
import com.pingmee.app.BuildConfig;
import com.pingmee.app.R;
import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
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
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import javax.net.ssl.SSLParameters;
import org.java_websocket.client.WebSocketClient;
import org.java_websocket.handshake.ServerHandshake;
import org.json.*;

public final class LiveVoice implements Runnable {
    public interface Listener { void event(String state,String role,String value); }
    private final AuthGateway auth;
    private final Context app;
    private final ReminderReplySpeech replies;
    private final VoiceAudioMetrics metrics=new VoiceAudioMetrics();
    private boolean userSpokeThisTurn;
    private volatile String lastReplyLocale="";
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
    private final VoicePlaybackBuffer play=new VoicePlaybackBuffer();
    private final ProviderTurnAudioGate providerAudio=new ProviderTurnAudioGate();
    private record PendingReply(java.util.List<ReminderReplyCopy.Reply> replies,long deadline) {}
    private final java.util.concurrent.ConcurrentSkipListMap<Long,PendingReply> pendingReplies=new java.util.concurrent.ConcurrentSkipListMap<>();
    private volatile long providerEchoUntil;
    private final Object reviewSignal=new Object();
    private volatile boolean manualClose;
    private static final long PROVIDER_REPLY_TIMEOUT_MS=12_000, OFFLINE_REVIEW_TIMEOUT_MS=120_000;
    private final VoiceToolLedger ledger=new VoiceToolLedger(256);
    private final java.time.ZoneId deviceZone=java.time.ZoneId.systemDefault();
    private final StructuredVoiceActions actions;
    private final LiveVoiceState events;
    private final String thinking;
    private final StringBuilder heard=new StringBuilder();
    private java.time.ZonedDateTime heardAt;
    private record SpeechClock(long capturedAt,java.time.ZonedDateTime local) {}
    private volatile SpeechClock latestSpeechClock;
    private final java.util.concurrent.atomic.AtomicLong utteranceEpoch=new java.util.concurrent.atomic.AtomicLong();
    private final java.util.concurrent.ExecutorService tools=java.util.concurrent.Executors.newSingleThreadExecutor();
    private final java.util.concurrent.atomic.AtomicInteger processingCalls=new java.util.concurrent.atomic.AtomicInteger();
    private long lastAmplitude;
    private final SpeakInputFeedback inputFeedback=new SpeakInputFeedback();
    private volatile long lastSpeechAt, firstSpeechAt;
    private static final long SPEECH_END_SILENCE_MS=550;
    private boolean transcriptFinished;
    private final java.util.concurrent.atomic.AtomicBoolean reviewPending=new java.util.concurrent.atomic.AtomicBoolean();


    public LiveVoice(Context context,AuthGateway auth,String kind,String target,String owner,String style,double rate,
          java.util.function.BooleanSupplier consent,Listener listener,StructuredVoiceActions actions,LiveVoiceState events,String thinking){
        this.actions=actions;this.events=events;this.thinking=thinking;
        this.auth=auth;this.owner=owner;this.style=VoicePreferenceRules.style(style);this.rate=VoicePreferenceRules.rate(rate);
        this.mode=switch(kind){case "interpret" -> "translate";case "reminder" -> "reminder";case "talk" -> "live";default -> throw new IllegalArgumentException("Invalid Live mode");};
        if("reminder".equals(mode)&&(actions==null||events==null))throw new IllegalArgumentException("Structured reminder handler required");
        this.target=target;this.listener=listener;this.consent=consent;
        this.app=context.getApplicationContext();
        this.replies=structured()?new ReminderReplySpeech(app,this.rate,this.style):null;
    }
    private boolean allowed(){return !stopped&&VoiceRecoveryRules.canContinue(consent.getAsBoolean(),owner,auth==null?"":auth.liveSpeakOwner());
    }
    public void stop(){
        synchronized(this){if(stopped)return;stopped=true;}
        utteranceEpoch.incrementAndGet();tools.shutdownNow();setupReady.countDown();
        providerAudio.interrupt(); releaseReview(); pendingReplies.clear();
        Thread worker=captureThread;if(worker!=null&&worker!=Thread.currentThread())worker.interrupt();
        tokenRequest.cancel();closeMicrophone();
        if(replies!=null)replies.close();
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
    private void sendStructured(long turn,String id,String name,JSONObject result){
        synchronized(providerAudio){
            if(!allowed()||remoteClosed||ws==null||!ws.isOpen()||!providerAudio.expects(turn,id,name))return;
            try{
                // A tool response is an existing message, not injected input audio or a new turn.
                // Refresh the local clock for any follow-up without changing the receipt status.
                if(deviceZone.equals(java.time.ZoneId.systemDefault())){
                    var local=java.time.ZonedDateTime.now(deviceZone);
                    result.put("device_clock",new JSONObject().put("current_datetime",local.toOffsetDateTime().toString())
                        .put("timezone",deviceZone.getId()).put("weekday",local.getDayOfWeek().name()));
                }
                JSONObject reply=new JSONObject().put("id",id).put("name",name).put("response",result);
                ws.send(new JSONObject().put("toolResponse",new JSONObject().put("functionResponses",new JSONArray().put(reply))).toString());
                if(!providerAudio.sent(turn,id,name,result.optString("status"),result.optString("alarm_delivery",null)))
                    endWith(LiveVoiceState.Error.PROTOCOL);
            }catch(JSONException|RuntimeException failed){endWith(LiveVoiceState.Error.PROTOCOL);}
        }
    }
    private static JSONObject outcome(String status) throws JSONException{return VoiceToolReceipt.status(status);}
    private void say(ReminderReplyCopy.Reply reply){
        if(replies!=null&&allowed())replies.say(reply.text(),reply.locale());
    }
    private void releaseReview(){
        synchronized(reviewSignal){reviewPending.set(false);reviewSignal.notifyAll();}
    }
    private void waitForOfflineReview() throws InterruptedException {
        long deadline=SystemClock.elapsedRealtime()+OFFLINE_REVIEW_TIMEOUT_MS;
        synchronized(reviewSignal){
            while(allowed()&&reviewPending.get()){
                long remaining=deadline-SystemClock.elapsedRealtime();
                if(remaining<=0)return;
                reviewSignal.wait(Math.min(remaining,250));
            }
        }
    }
    private void expectReply(long turn,ReminderReplyCopy.Reply reply){
        pendingReplies.compute(turn,(key,old)->{
            var collected=new java.util.ArrayList<ReminderReplyCopy.Reply>();
            if(old!=null)collected.addAll(old.replies());
            collected.add(reply);
            return new PendingReply(java.util.List.copyOf(collected),SystemClock.elapsedRealtime()+PROVIDER_REPLY_TIMEOUT_MS);
        });
    }
    private void fallback(long turn){
        PendingReply reply=pendingReplies.remove(turn);
        if(reply!=null)for(var copy:reply.replies())say(copy);
    }
    public void announceApproved(java.util.List<StructuredVoiceActions.Saved> saved,String operation,String language,String alarmStatus,int blocked){
        if(!allowed()||!structured()||!reviewPending.get())return;
        int warning=ReminderReplyCopy.alarmWarning(alarmStatus);
        int label=warning!=0?warning:switch(operation){
            case "create" -> R.string.pm_that_reminder_already_exists;
            case "update" -> R.string.pm_updated;
            case "cancel" -> R.string.pm_reminder_deleted;
            case "complete" -> R.string.pm_done;
            default -> 0;
        };
        ReminderReplyCopy.Reply reply=!saved.isEmpty()?ReminderReplyCopy.committed(app,saved,language):
            label!=0?ReminderReplyCopy.phrase(app,language,label):null;
        // A manual approval is local-only: do not issue another response for the resolved tool call.
        // Tear down the provider output first and speak the trusted result from the offline path.
        if(blocked>0)reply=reply!=null?ReminderReplyCopy.withGuestLimit(app,reply):
            ReminderReplyCopy.phrase(app,language,R.string.pm_guest_speak_blocked);
        if(reply!=null){
            manualClose=true;
            expectReply(Long.MAX_VALUE,reply);
            WebSocketClient socket=ws;
            try{if(socket!=null&&!socket.isClosed())socket.closeConnection(1000,"Local review approved");}
            catch(RuntimeException ignored){}
            ended();
        }
    }
    private void observeAudioTrack(AudioTrack track,int count){
        if(!BuildConfig.DEBUG)return;
        int route=0;
        try{
            AudioDeviceInfo device=track.getRoutedDevice();
            if(device!=null)route=device.getType();
        }catch(RuntimeException unavailable){/* Debug telemetry must not interrupt playback. */}
        metrics.observeAudioTrack(count,route);
    }
    private void debugAudio(String reason){
        if(BuildConfig.DEBUG)android.util.Log.d("PingMeeSpeakQA",
            "playback=provider-pcm event="+reason+" "+metrics.debugLine());
    }
    private void structuredTool(JSONObject call,long turn,String evidence,java.time.ZonedDateTime received,long epoch)throws JSONException{
        String name=call.optString("name"),id=call.optString("id");
        JSONObject args=call.getJSONObject("args");
        VoiceToolLedger.Decision decision=ledger.record(id);
        if(decision!=VoiceToolLedger.Decision.NEW){
            sendStructured(turn,id,name,outcome(decision==VoiceToolLedger.Decision.DUPLICATE?"duplicate":"rejected"));return;
        }
        if(processingCalls.getAndIncrement()==0)events.processingReminder(true);
        try{tools.execute(()->{
            java.util.function.BooleanSupplier active=()->allowed()&&!remoteClosed&&epoch==utteranceEpoch.get()&&
                deviceZone.equals(java.time.ZoneId.systemDefault());
            java.util.function.BooleanSupplier manual=()->allowed()&&reviewPending.get()&&epoch==utteranceEpoch.get()&&
                deviceZone.equals(java.time.ZoneId.systemDefault());
            try{
                if(!active.getAsBoolean()||reviewPending.get()){
                    sendStructured(turn,id,name,outcome("rejected").put("reason",reviewPending.get()?"review_pending":"turn_changed"));
                    return;
                }
                switch(name){
                    case "ask_clarification" -> {
                        var question=StructuredVoicePlan.clarification(args);
                        if(!active.getAsBoolean()){
                            sendStructured(turn,id,name,outcome("rejected").put("reason","turn_changed"));return;
                        }
                        lastReplyLocale=question.language();
                        var reply=ReminderReplyCopy.clarification(app,question);
                        events.clarification(new StructuredVoicePlan.Clarification(reply.text(),question.fields(),question.language()));
                        sendStructured(turn,id,name,outcome("awaiting_user"));
                    }
                    case "create_tasks" -> {
                        if(!deviceZone.equals(java.time.ZoneId.systemDefault()))throw new IllegalArgumentException("Device timezone changed");
                        var drafts=StructuredVoicePlan.tasksForVoice(args,deviceZone,java.time.Instant.now(),evidence,received,"guest".equals(owner));
                        StructuredVoicePlan.requireAnnouncements(drafts);
                        if(!active.getAsBoolean()){
                            sendStructured(turn,id,name,outcome("rejected").put("reason","turn_changed"));return;
                        }
                        lastReplyLocale=drafts.get(0).language();
                        if(received==null||!StructuredVoicePlan.grounded(drafts,evidence,received)){
                            reviewPending.set(true);events.reviewCreate(drafts,actions,manual,this::releaseReview);
                            sendStructured(turn,id,name,VoiceToolReceipt.needsReview(name));return;
                        }
                        var save=actions.saveWithLimit(drafts,active);
                        var saved=save.rows();
                        if(!allowed())return;
                        if(saved.isEmpty()){
                            var result=outcome(save.blocked()>0?"rejected":"duplicate");
                            if(save.blocked()>0){
                                VoiceToolReceipt.guestLimit(result,save.blocked());
                                events.guestLimit(0,save.blocked());
                            }
                            sendStructured(turn,id,name,result);
                            return;
                        }
                        var reply=ReminderReplyCopy.committed(app,saved,lastReplyLocale);
                        if(save.blocked()>0)reply=ReminderReplyCopy.withGuestLimit(app,reply);
                        expectReply(turn,reply);
                        events.created(saved,actions);
                        if(save.blocked()>0)events.guestLimit(saved.size(),save.blocked());
                        JSONArray rows=new JSONArray();
                        for(var t:saved)rows.put(new JSONObject().put("title",t.title()).put("due_date",t.date())
                            .put("due_time",t.time()).put("timezone",t.timezone()).put("alarm",t.alarmStatus()).put("alarm_delivery",t.alarmDelivery()));
                        var result=VoiceToolReceipt.committed(name,saved.size()).put("alarm_delivery",VoiceToolReceipt.batchDelivery(saved.stream().map(StructuredVoiceActions.Saved::alarmDelivery).collect(java.util.stream.Collectors.toList()))).put("tasks",rows);
                        if(save.blocked()>0)VoiceToolReceipt.guestLimit(result,save.blocked());
                        sendStructured(turn,id,name,result);
                    }
                    case "update_or_cancel_task" -> {
                        if("guest".equals(owner)){sendStructured(turn,id,name,outcome("rejected").put("reason","guest_personal_create_only"));return;}
                        var change=actions.preview(StructuredVoicePlan.change(args),active);
                        if(!active.getAsBoolean()){
                            sendStructured(turn,id,name,outcome("rejected").put("reason","turn_changed"));return;
                        }
                        if(change==null){
                            sendStructured(turn,id,name,outcome("rejected").put("reason","ambiguous_target"));
                            var reply=ReminderReplyCopy.phrase(app,lastReplyLocale,R.string.pm_voice_which_reminder);
                            events.clarification(new StructuredVoicePlan.Clarification(reply.text(),java.util.List.of("target"),lastReplyLocale));
                            return;
                        }
                        reviewPending.set(true);events.reviewChange(change,actions,manual,this::releaseReview);
                        sendStructured(turn,id,name,VoiceToolReceipt.needsReview(name));
                    }
                }
            }catch(GeminiSession.Failure failure){
                if(active.getAsBoolean())endWith(failure.error);
            }catch(IllegalArgumentException | java.time.DateTimeException rejected){
                try{if(active.getAsBoolean()){
                    sendStructured(turn,id,name,outcome("rejected"));
                }}catch(JSONException malformed){endWith(LiveVoiceState.Error.PROTOCOL);}
            }catch(Exception failure){
                if(active.getAsBoolean())endWith(LiveVoiceState.Error.SERVICE_UNAVAILABLE);
            }finally{if(processingCalls.decrementAndGet()==0)events.processingReminder(false);}
        });}catch(java.util.concurrent.RejectedExecutionException cancelled){
            if(processingCalls.decrementAndGet()==0)events.processingReminder(false);
            if(!stopped)endWith(LiveVoiceState.Error.SERVICE_UNAVAILABLE);
        }
    }

    private void endWith(LiveVoiceState.Error error){terminalError.compareAndSet(null,error);ended();}
    private void ended(){remoteClosed=true;setupReady.countDown();closeMicrophone();}
    private void receive(String message){
        if(stopped||remoteClosed)return;
        if(message.length()>1_000_000){endWith(LiveVoiceState.Error.PROTOCOL);return;}
        if(!allowed()){ended();return;}
        try{
            JSONObject frame=new JSONObject(message);
            if(frame.has("setupComplete")){ready=true;setupReady.countDown();return;}
            if(frame.has("goAway")){ended();return;}
            if(frame.has("toolCallCancellation")){interruptTurn();return;}
            JSONObject toolCall=frame.optJSONObject("toolCall");
            if(toolCall!=null){
                JSONArray calls=toolCall.optJSONArray("functionCalls");
                if(!structured()||calls==null||calls.length()<1||calls.length()>3||
                    !deviceZone.equals(java.time.ZoneId.systemDefault())||!ready||!inputSent){
                    endWith(LiveVoiceState.Error.PROTOCOL);return;
                }
                var batch=new java.util.ArrayList<ProviderTurnAudioGate.Call>(calls.length());
                boolean mutation=false;
                for(int i=0;i<calls.length();i++){
                    var call=calls.getJSONObject(i);
                    String name=call.optString("name");
                    // Validate the entire frame before enqueuing any potential local mutation.
                    if(call.optJSONObject("args")==null){endWith(LiveVoiceState.Error.PROTOCOL);return;}
                    batch.add(new ProviderTurnAudioGate.Call(call.optString("id"),name));
                    mutation|=!"ask_clarification".equals(name);
                }
                final long turn;
                synchronized(providerAudio){
                    if(!providerAudio.register(batch)){endWith(LiveVoiceState.Error.PROTOCOL);return;}
                    turn=providerAudio.generation();
                }
                long quietFor=SystemClock.elapsedRealtime()-lastSpeechAt;
                boolean complete=transcriptFinished||firstSpeechAt>0&&lastSpeechAt-firstSpeechAt>=150&&quietFor>=SPEECH_END_SILENCE_MS;
                final String evidence=complete?heard.toString():"";
                final java.time.ZonedDateTime received=heardAt;
                final long epoch=utteranceEpoch.get();
                if(mutation)resetUtterance();
                // Blocking frames can include more than one call. The worker serializes operations,
                // while audio remains unreadable until every matching response is queued to the socket.
                for(int i=0;i<calls.length();i++)structuredTool(calls.getJSONObject(i),turn,evidence,received,epoch);
                return;
            }
            JSONObject content=frame.optJSONObject("serverContent");if(content==null||!ready||!inputSent)return;
            JSONObject in=content.optJSONObject("inputTranscription"),out=content.optJSONObject("outputTranscription");
            if(in!=null&&!in.optString("text").isEmpty()){
                String text=in.optString("text");
                if(structured()){
                    userSpokeThisTurn=true;
                    if(transcriptFinished)resetUtterance();
                    if(heardAt==null){
                        var captured=latestSpeechClock;
                        long age=captured==null?-1:SystemClock.elapsedRealtime()-captured.capturedAt();
                        heardAt=age>=0&&age<=5_000?captured.local():java.time.ZonedDateTime.now(deviceZone);
                    }
                    if(heard.length()+text.length()<=2400)heard.append(text);
                    else {heard.setLength(0);heard.append("?");}
                }
                if(!structured())emit("text","input",text);
            }
            if(structured()&&in!=null&&in.optBoolean("finished"))transcriptFinished=true;
            if(!structured()&&out!=null&&!out.optString("text").isEmpty())emit("text","output",out.optString("text"));
            if(content.optBoolean("interrupted")){
                if(BuildConfig.DEBUG){metrics.recordServerInterrupted();debugAudio("server-interrupted");}
                interruptTurn();
                if(structured()&&content.optBoolean("turnComplete"))providerAudio.complete(false);
                return;
            }
            String interaction=content.optString("interactionStatus");
            if(interaction.isEmpty())interaction=content.optString("interaction_status");
            // Provider IN_PROGRESS can cover listening too. Show "checking" only
            // with evidence of a finished input, not while the person is speaking.
            if("IN_PROGRESS".equals(interaction)&&(!structured()||transcriptFinished||
                    userSpokeThisTurn&&lastSpeechAt>0&&SystemClock.elapsedRealtime()-lastSpeechAt>=SPEECH_END_SILENCE_MS))
                emit("planning","","");
            if("IDLE".equals(interaction)||interaction.isEmpty()&&content.optBoolean("turnComplete")){
                resetUtterance();emit("idle","","");
            }
            JSONObject turn=content.optJSONObject("modelTurn");
            JSONArray parts=turn==null?null:turn.optJSONArray("parts");
            for(int i=0;parts!=null&&i<parts.length();i++){
                JSONObject data=parts.getJSONObject(i).optJSONObject("inlineData");
                if(data==null)continue;
                String mime=data.optString("mimeType");
                if(structured()?(!"audio/pcm".equals(mime)&&!"audio/pcm;rate=24000".equals(mime)):
                    !mime.startsWith("audio/pcm"))continue;
                String base64=data.optString("data");
                if(!base64.isEmpty()){
                    byte[] audio=Base64.decode(base64,Base64.DEFAULT);
                    if(structured())providerAudio.stage(audio);
                    else if(!play.offer(audio,SystemClock.elapsedRealtime())){
                        Arrays.fill(audio,(byte)0);endWith(LiveVoiceState.Error.AUDIO_UNAVAILABLE);return;
                    }
                }
            }
            if(content.optBoolean("turnComplete")){
                if(structured()){
                    synchronized(providerAudio){
                        final long completedTurn=providerAudio.generation();
                        var result=providerAudio.complete(userSpokeThisTurn);
                        userSpokeThisTurn=false;
                        if(result.incomplete()){
                            utteranceEpoch.incrementAndGet();endWith(LiveVoiceState.Error.PROTOCOL);return;
                        }
                        if(!play.offerTurn(result.pcm(),SystemClock.elapsedRealtime(),()->pendingReplies.remove(completedTurn))){
                            ProviderTurnAudioGate.discard(result.pcm());
                            // If a local write committed, relay the verified copy rather than lose acknowledgement.
                            fallback(completedTurn);
                        }
                    }
                }else play.endTurn();
            }
        }catch(JSONException|IllegalArgumentException malformed){endWith(LiveVoiceState.Error.PROTOCOL);}
    }
    private void interruptTurn(){
        utteranceEpoch.incrementAndGet();resetUtterance();
        synchronized(providerAudio){
            providerAudio.interrupt();
            // Explicit barge-in also cancels the acknowledgement; never speak over the new request.
            if(!manualClose)pendingReplies.clear();
            userSpokeThisTurn=false;
            play.interrupt();providerEchoUntil=SystemClock.elapsedRealtime()+250;
        }
        emit("interrupted","","");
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
                AudioTrack track=speaker;
                if(track==null)return;
                boolean playing=false;
                int underruns=track.getUnderrunCount();
                observeAudioTrack(track,underruns);
                int bytesSinceUnderrun=0;
                byte[] silence=new byte[2048];
                while(!stopped&&!remoteClosed){
                    if(!allowed()){ended();break;}
                    int count=track.getUnderrunCount();
                    observeAudioTrack(track,count);
                    if(count!=underruns){
                        underruns=count;bytesSinceUnderrun=0;play.reprime();
                        if(BuildConfig.DEBUG){metrics.recordBufferReprime();debugAudio("track-underrun");}
                    }
                    VoicePlaybackBuffer.Packet packet=play.awaitPacket(SystemClock::elapsedRealtime);
                    if(packet==null)continue;
                    if(packet.kind()==VoicePlaybackBuffer.Kind.FLUSH){
                        if(playing)track.pause();
                        track.flush();playing=false;bytesSinceUnderrun=0;
                        debugAudio("interrupt-flush");
                        continue;
                    }
                    if(packet.kind()==VoicePlaybackBuffer.Kind.END_TURN){
                        // Older Android releases can't lower the hardware start threshold.
                        // Supply silence if a short reply does not fill the output buffer.
                        if(android.os.Build.VERSION.SDK_INT<31&&playing&&bytesSinceUnderrun>0){
                            int missing=track.getBufferSizeInFrames()*2-bytesSinceUnderrun;
                            while(missing>0&&allowed()&&!remoteClosed&&play.isCurrent(packet)){
                                int written=track.write(silence,0,Math.min(missing,silence.length),AudioTrack.WRITE_NON_BLOCKING);
                                if(written<0)throw new IllegalStateException();
                                if(written==0)break; // A full device buffer already exceeds its threshold.
                                missing-=written;
                            }
                        }
                        if(packet.delivered()!=null&&play.isCurrent(packet))packet.delivered().run();
                        continue;
                    }
                    byte[] audio=packet.bytes();
                    try{
                        for(int offset=0;allowed()&&!remoteClosed&&offset<audio.length&&play.isCurrent(packet);){
                            int remaining=audio.length-offset;
                            int written=track.write(audio,offset,remaining,AudioTrack.WRITE_NON_BLOCKING);
                            if(BuildConfig.DEBUG&&written>=0&&written<remaining)metrics.recordShortWrite();
                            if(written<0)throw new IllegalStateException();
                            if(!playing){
                                synchronized(this){
                                    if(allowed()&&!remoteClosed&&play.isCurrent(packet)){
                                        track.play();playing=true;
                                    }
                                }
                            }
                            if(written==0)Thread.sleep(5);else{
                                if(structured()){
                                    // Short echo tail plus queued hardware PCM. Hold mic uplink while the app speaks.
                                    long now=SystemClock.elapsedRealtime();
                                    providerEchoUntil=now+250+Math.min(1200L,(long)track.getBufferSizeInFrames()/20);
                                }
                                offset+=written;
                                bytesSinceUnderrun=Math.min(track.getBufferSizeInFrames()*2,bytesSinceUnderrun+written);
                            }
                        }
                    }finally{Arrays.fill(audio,(byte)0);}
                }
            }catch(InterruptedException cancelled){Thread.currentThread().interrupt();}catch(RuntimeException failed){endWith(LiveVoiceState.Error.AUDIO_UNAVAILABLE);}
        },"PingMee Live playback");
        t.start();return t;
    }
    private void awaitSetup(long deadline)throws InterruptedException,GeminiSession.Failure{
        if(!setupReady.await(Math.max(0,deadline-SystemClock.elapsedRealtime()),TimeUnit.MILLISECONDS)||!ready||remoteClosed)
            throw new GeminiSession.Failure(LiveVoiceState.Error.NETWORK);
        if(!allowed())throw new GeminiSession.Failure(LiveVoiceState.Error.CONSENT_REQUIRED);
    }

    @Override public void run(){
        AcousticEchoCanceler echo=null;Thread player=null;byte[] buffer=new byte[3200];
        captureThread=Thread.currentThread();
        long connectStarted=SystemClock.elapsedRealtime(),tokenReady=connectStarted;
        boolean reachedEnd=false;
        try{
            if(!allowed())throw new GeminiSession.Failure(LiveVoiceState.Error.CONSENT_REQUIRED);
            if(app.checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED)
                throw new GeminiSession.Failure(LiveVoiceState.Error.MICROPHONE_PERMISSION);
            if(events!=null)events.stage(LiveVoiceState.Stage.CONNECTING,"");
            if(replies!=null)replies.prepare();
            if("guest".equals(owner)&&actions!=null)actions.reconcileGuestBeforeSession(tokenRequest);
            GeminiSession session=GeminiSession.open(auth,mode,target,owner,style,structured()?deviceZone:null,thinking,tokenRequest);
            tokenReady=SystemClock.elapsedRealtime();
            if(!allowed())throw new GeminiSession.Failure(LiveVoiceState.Error.CONSENT_REQUIRED);
            ws=startSocket(session);
            if(stopped){ws.close();return;}
            final long setupDeadline=SystemClock.elapsedRealtime()+12_000;
            ws.connect();
            // Initialize the mic hardware while the reminder WebSocket connects; do not record yet.
            if(!structured())awaitSetup(setupDeadline);
            if(!allowed())throw new GeminiSession.Failure(LiveVoiceState.Error.CONSENT_REQUIRED);
            final int in=AudioRecord.getMinBufferSize(16000,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT);
            final int out=AudioTrack.getMinBufferSize(24000,AudioFormat.CHANNEL_OUT_MONO,AudioFormat.ENCODING_PCM_16BIT);
            if(in<=0||out<=0)throw new GeminiSession.Failure(LiveVoiceState.Error.AUDIO_UNAVAILABLE);
            if(app.checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED)
                throw new GeminiSession.Failure(LiveVoiceState.Error.MICROPHONE_PERMISSION);
            try {
                mic=new AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION,16000,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT,Math.max(in,9600));
            } catch(SecurityException denied) {
                throw new GeminiSession.Failure(LiveVoiceState.Error.MICROPHONE_PERMISSION);
            }
            if(AcousticEchoCanceler.isAvailable())try{echo=AcousticEchoCanceler.create(mic.getAudioSessionId());if(echo!=null)echo.setEnabled(true);}catch(RuntimeException ignored){}
            speaker=new AudioTrack.Builder().setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
              .setAudioFormat(new AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(24000).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
              .setBufferSizeInBytes(Math.max(out,9600)).setTransferMode(AudioTrack.MODE_STREAM).build();
            if(stopped)return;
            if(structured())awaitSetup(setupDeadline);
            if(remoteClosed)throw new GeminiSession.Failure(LiveVoiceState.Error.NETWORK);
            if(!allowed())throw new GeminiSession.Failure(LiveVoiceState.Error.CONSENT_REQUIRED);
            if(mic.getState()!=AudioRecord.STATE_INITIALIZED||speaker.getState()!=AudioTrack.STATE_INITIALIZED)throw new GeminiSession.Failure(LiveVoiceState.Error.AUDIO_UNAVAILABLE);
            if(speaker!=null&&android.os.Build.VERSION.SDK_INT>=31){
                // Our jitter buffer owns the start delay, including very short replies.
                speaker.setStartThresholdInFrames(1);
            }
            // Device playback speed only; no unsupported provider rate field or extra API request.
            try{if(speaker!=null)speaker.setPlaybackParams(speaker.getPlaybackParams().setSpeed(rate).setPitch(1.0f));}catch(RuntimeException unsupported){/* Default playback rate. */}
            if(!allowed())throw new GeminiSession.Failure(LiveVoiceState.Error.CONSENT_REQUIRED);
            if(speaker!=null)player=playAudio();
            if(!allowed())throw new GeminiSession.Failure(LiveVoiceState.Error.CONSENT_REQUIRED);
            if(app.checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED)
                throw new GeminiSession.Failure(LiveVoiceState.Error.MICROPHONE_PERMISSION);
            try {
                mic.startRecording();
            } catch(SecurityException denied) {
                throw new GeminiSession.Failure(LiveVoiceState.Error.MICROPHONE_PERMISSION);
            }
            if(stopped)return;if(remoteClosed)throw new GeminiSession.Failure(LiveVoiceState.Error.NETWORK);
            if(mic.getRecordingState()!=AudioRecord.RECORDSTATE_RECORDING)throw new GeminiSession.Failure(LiveVoiceState.Error.AUDIO_UNAVAILABLE);
            boolean listening=false;
            var feedback=LiveVoiceState.Capture.OFF;
            long deadline=SystemClock.elapsedRealtime()+9*60*1000L;
            while(allowed()&&!remoteClosed&&SystemClock.elapsedRealtime()<deadline){
                int n=mic.read(buffer,0,buffer.length,AudioRecord.READ_BLOCKING);
                if(stopped||remoteClosed)break;if(n<=0)throw new GeminiSession.Failure(LiveVoiceState.Error.AUDIO_UNAVAILABLE);
                var unacknowledged=pendingReplies.firstEntry();
                if(unacknowledged!=null&&SystemClock.elapsedRealtime()>=unacknowledged.getValue().deadline()){
                    endWith(LiveVoiceState.Error.AUDIO_UNAVAILABLE);break;
                }
                if(reviewPending.get()||replies!=null&&(replies.suppressInput()||SystemClock.elapsedRealtime()<providerEchoUntil)){
                    if(events!=null&&feedback!=LiveVoiceState.Capture.PAUSED){
                        feedback=inputFeedback.pause();
                        events.inputFeedback(feedback,0f);
                    }
                    continue; // Gate mic while app speech or review is active.
                }
                long sampleAt=SystemClock.elapsedRealtime();
                float amplitude=0f;
                if(events!=null){
                    double squared=0;int samples=n/2;
                    for(int i=0;i+1<n;i+=2){short pcm=(short)((buffer[i]&255)|buffer[i+1]<<8);double x=pcm/32768.0;squared+=x*x;}
                    if(samples>0){
                        amplitude=(float)Math.sqrt(squared/samples);
                        if(amplitude>=SpeakInputFeedback.SIGNAL_FLOOR){
                            if(lastSpeechAt==0||sampleAt-lastSpeechAt>=SPEECH_END_SILENCE_MS){
                                firstSpeechAt=sampleAt;
                                if(structured())latestSpeechClock=new SpeechClock(sampleAt,java.time.ZonedDateTime.now(deviceZone));
                                if(lastSpeechAt>0)utteranceEpoch.incrementAndGet();
                            }
                            lastSpeechAt=sampleAt;
                        }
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
                // Ready is only shown once recording and the first input send have both succeeded.
                if(!listening){
                    listening=true;
                    if(BuildConfig.DEBUG)android.util.Log.d("PingMeeSpeakQA",
                        "token_ms="+(tokenReady-connectStarted)+" ready_ms="+(SystemClock.elapsedRealtime()-connectStarted));
                    emit("listening","","");
                }
                if(events!=null&&!stopped&&!remoteClosed){
                    var next=inputFeedback.sample(amplitude,sampleAt);
                    if(next!=feedback||sampleAt-lastAmplitude>=60){
                        feedback=next;lastAmplitude=sampleAt;
                        events.inputFeedback(next,amplitude);
                    }
                }
            }
            if(!allowed()&&!stopped)terminalError.compareAndSet(null,LiveVoiceState.Error.CONSENT_REQUIRED);
            else if(remoteClosed&&!manualClose)terminalError.compareAndSet(null,LiveVoiceState.Error.NETWORK);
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
            if(remoteClosed&&replies!=null&&!stopped){
                events.inputFeedback(inputFeedback.pause(),0f);
                try{
                    play.interrupt();
                    AudioTrack track=speaker;
                    if(track!=null)try{track.pause();track.flush();}catch(RuntimeException ignored){}
                    waitForOfflineReview();
                    for(long turn:pendingReplies.keySet())fallback(turn);
                    replies.drainIfAllowed(this::allowed);
                }catch(InterruptedException cancelled){Thread.currentThread().interrupt();}
            }
            if(manualClose)error=null;
            boolean notify=!stopped&&(error!=null||reachedEnd);
            stop();captureThread=null;Arrays.fill(buffer,(byte)0);
            if(player!=null){player.interrupt();try{player.join(500);}catch(InterruptedException ignored){}}
            play.clear();
            if(echo!=null)echo.release();
            AudioRecord a=mic;mic=null;if(a!=null)a.release();
            AudioTrack b=speaker;speaker=null;
            if(b!=null){
                if(BuildConfig.DEBUG)try{observeAudioTrack(b,b.getUnderrunCount());}catch(RuntimeException ignored){}
                b.release();
            }
            debugAudio("session-end");
            metrics.audioTrackReleased();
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
