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
    private final String mode,target;
    private final Listener listener;
    private volatile boolean stopped, ready, remoteClosed;
    private volatile AudioRecord mic;
    private volatile AudioTrack speaker;
    private volatile WebSocketClient ws;
    private final CountDownLatch setupReady=new CountDownLatch(1);
    private final ArrayBlockingQueue<byte[]> play=new ArrayBlockingQueue<>(24);
    private final byte[] interrupt=new byte[0];

    public LiveVoice(AuthGateway auth,String kind,String target,Listener listener){
        this.auth=auth;this.mode="interpret".equals(kind)?"translate":"reminder".equals(kind)?"reminder":"live";this.target=target;this.listener=listener;
    }
    public void stop(){
        stopped=true;setupReady.countDown();closeMicrophone();
        try{WebSocketClient socket=ws;if(socket!=null)socket.close();}catch(RuntimeException ignored){}
        try{AudioTrack a=speaker;if(a!=null){a.pause();a.flush();}}catch(RuntimeException ignored){}
    }
    private void closeMicrophone(){try{AudioRecord a=mic;if(a!=null)a.stop();}catch(RuntimeException ignored){}}
    private void emit(String state,String role,String value){if(!stopped)listener.event(state,role,value);}
    private void ended(){remoteClosed=true;setupReady.countDown();closeMicrophone();}
    private void receive(String message){
        if(stopped||message.length()>1_000_000)return;
        try{
            JSONObject frame=new JSONObject(message);
            if(frame.has("setupComplete")){ready=true;setupReady.countDown();return;}
            JSONObject toolCall=frame.optJSONObject("toolCall");
            if(toolCall!=null){
                JSONArray calls=toolCall.optJSONArray("functionCalls");
                JSONArray responses=new JSONArray();
                for(int i=0;calls!=null&&i<calls.length();i++){
                    JSONObject call=calls.optJSONObject(i);if(call==null)continue;
                    String name=call.optString("name"), id=call.optString("id");
                    if("submit_reminder_turn".equals(name)){
                        JSONObject args=call.optJSONObject("args");
                        if(args!=null){
                            String inst=args.optString("instruction","").trim();
                            String q=args.optString("question","").trim();
                            if(!inst.isEmpty())emit("tool_instruction","",inst);
                            else if(!q.isEmpty())emit("tool_question","",q);
                        }
                        if(!id.isEmpty())responses.put(new JSONObject().put("id",id).put("name",name).put("response",new JSONObject().put("result","ok")));
                    }
                }
                if(responses.length()>0&&ws!=null&&!stopped){
                    ws.send(new JSONObject().put("toolResponse",new JSONObject().put("functionResponses",responses)).toString());
                }
                return;
            }
            JSONObject content=frame.optJSONObject("serverContent");if(content==null)return;
            JSONObject in=content.optJSONObject("inputTranscription"),out=content.optJSONObject("outputTranscription");
            if(in!=null&&!in.optString("text").isEmpty())emit("text","input",in.optString("text"));
            if(out!=null&&!out.optString("text").isEmpty())emit("text","output",out.optString("text"));
            if(content.optBoolean("interrupted")){play.clear();play.offer(interrupt);}
            JSONObject turn=content.optJSONObject("modelTurn");
            JSONArray parts=turn==null?null:turn.optJSONArray("parts");
            for(int i=0;parts!=null&&i<parts.length();i++){
                JSONObject data=parts.getJSONObject(i).optJSONObject("inlineData");
                if(data==null||!data.optString("mimeType").startsWith("audio/pcm"))continue;
                String base64=data.optString("data");
                if(!base64.isEmpty()&&!play.offer(Base64.decode(base64,Base64.DEFAULT))){ended();return;}
            }
        }catch(JSONException|IllegalArgumentException ignored){}
    }
    private WebSocketClient startSocket(GeminiSession session)throws Exception{
        URI url=URI.create(GeminiSession.WS+"?access_token="+URLEncoder.encode(session.token,"UTF-8"));
        final String setup=new JSONObject().put("setup",session.setup).toString();
        return new WebSocketClient(url){
            @Override protected void onSetSSLParameters(SSLParameters parameters){parameters.setEndpointIdentificationAlgorithm("HTTPS");}
            @Override public void onOpen(ServerHandshake h){if(stopped)close();else send(setup);}
            @Override public void onMessage(String text){receive(text);}
            @Override public void onMessage(ByteBuffer b){if(b.remaining()<=1_000_000)receive(StandardCharsets.UTF_8.decode(b).toString());}
            @Override public void onClose(int code,String reason,boolean remote){ended();}
            @Override public void onError(Exception e){ended();}
        };
    }
    private Thread playAudio(){
        Thread t=new Thread(()->{
            try{
                while(!stopped&&!remoteClosed){
                    byte[] audio=play.poll(100,TimeUnit.MILLISECONDS);
                    if(audio==null)continue;
                    AudioTrack track=speaker;if(track==null)break;
                    if(audio==interrupt){track.pause();track.flush();if(!stopped)track.play();continue;}
                    try{
                       for(int offset=0;!stopped&&!remoteClosed&&offset<audio.length&&!play.contains(interrupt);){
                         int written=track.write(audio,offset,audio.length-offset,AudioTrack.WRITE_NON_BLOCKING);
                         if(written<0)throw new IllegalStateException();
                         if(written==0)Thread.sleep(10);else offset+=written;
                       }
                    }finally{Arrays.fill(audio,(byte)0);}
                }
            }catch(InterruptedException ignored){}catch(RuntimeException ignored){ended();}
        },"PingMee Live playback");
        t.start();return t;
    }
    @Override public void run(){
        AcousticEchoCanceler echo=null;Thread player=null;byte[] buffer=new byte[3200];
        try{
            GeminiSession session=GeminiSession.open(auth,mode,target);
            if(stopped)return;
            ws=startSocket(session);
            if(stopped){ws.close();return;}
            ws.connect();
            if(!setupReady.await(12,TimeUnit.SECONDS)||!ready||remoteClosed){if(!stopped)throw new IOException("socket");return;}
            if(stopped)return;
            final int in=AudioRecord.getMinBufferSize(16000,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT);
            final int out=AudioTrack.getMinBufferSize(24000,AudioFormat.CHANNEL_OUT_MONO,AudioFormat.ENCODING_PCM_16BIT);
            if(in<=0||out<=0)throw new IOException("audio");
            mic=new AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION,16000,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT,Math.max(in,9600));
            if(AcousticEchoCanceler.isAvailable())try{echo=AcousticEchoCanceler.create(mic.getAudioSessionId());if(echo!=null)echo.setEnabled(true);}catch(RuntimeException ignored){}
            speaker=new AudioTrack.Builder().setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
              .setAudioFormat(new AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(24000).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
              .setBufferSizeInBytes(Math.max(out,9600)).setTransferMode(AudioTrack.MODE_STREAM).build();
            if(stopped||remoteClosed)return;
            if(mic.getState()!=AudioRecord.STATE_INITIALIZED||speaker.getState()!=AudioTrack.STATE_INITIALIZED)throw new IOException("audio");
            speaker.play();player=playAudio();mic.startRecording();
            if(stopped||remoteClosed)return;
            if(mic.getRecordingState()!=AudioRecord.RECORDSTATE_RECORDING)throw new IOException("audio");
            emit("listening","", "Listening…");
            long deadline=SystemClock.elapsedRealtime()+9*60*1000L;
            while(!stopped&&!remoteClosed&&SystemClock.elapsedRealtime()<deadline){
                int n=mic.read(buffer,0,buffer.length,AudioRecord.READ_BLOCKING);
                if(stopped||remoteClosed)break;if(n<=0)throw new IOException("audio");
                String data=Base64.encodeToString(buffer,0,n,Base64.NO_WRAP);
                ws.send(new JSONObject().put("realtimeInput",new JSONObject().put("audio",new JSONObject()
                    .put("data",data).put("mimeType","audio/pcm;rate=16000"))).toString());
            }
            emit("done","","Live session ended. Tap Start to reconnect.");
        }catch(Exception e){
            String m=e.getMessage()==null?"":e.getMessage();
            String label=switch(m){
                case "sign_in"->"Sign in to use Live voice.";
                case "key_missing"->"Live voice is unavailable right now.";
                case "model_access"->"Live voice is unavailable right now.";
                case "busy"->"Live voice is busy. Try again in a moment.";
                case "audio"->"Could not use the microphone or speaker.";
                default->"Live could not connect. Offline reminders still work.";
            };
            emit("error","",label);
        }finally{
            stop();Arrays.fill(buffer,(byte)0);
            if(player!=null){player.interrupt();try{player.join(500);}catch(InterruptedException ignored){}}
            for(byte[] b:play)Arrays.fill(b,(byte)0);play.clear();
            if(echo!=null)echo.release();
            AudioRecord a=mic;mic=null;if(a!=null)a.release();
            AudioTrack b=speaker;speaker=null;if(b!=null)b.release();
        }
    }
}
