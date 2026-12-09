package com.pingmee.app.feature.voice;


import com.pingmee.app.feature.auth.AuthGateway;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import javax.net.ssl.SSLParameters;
import org.java_websocket.client.WebSocketClient;
import org.java_websocket.handshake.ServerHandshake;
import org.json.JSONArray;
import org.json.JSONObject;

/** Text-only request. No microphone or reminder database access. */
public final class GeminiReminderTurn {
    private GeminiReminderTurn() {}
    public static JSONObject parseToolFrame(JSONObject frame) throws Exception {
        JSONObject tool=frame.optJSONObject("toolCall");
        if(tool==null)return null;
        JSONArray list=tool.optJSONArray("functionCalls");
        if(list==null||list.length()!=1)throw new IllegalArgumentException();
        JSONObject call=list.getJSONObject(0);
        if(!"submit_reminder_turn".equals(call.optString("name")))throw new IllegalArgumentException();
        JSONObject args=call.getJSONObject("args");
        if((args.has("instruction")&&!(args.opt("instruction") instanceof String))||(args.has("question")&&!(args.opt("question") instanceof String)))throw new IllegalArgumentException();
        String instruction=args.optString("instruction").strip(),question=args.optString("question").strip();
        if(instruction.isEmpty()==question.isEmpty()||instruction.length()>1800||question.length()>170)throw new IllegalArgumentException();
        return instruction.isEmpty()?new JSONObject().put("question",question):new JSONObject().put("instruction",instruction);
    }
    public static JSONObject run(AuthGateway auth,String text) throws Exception {
        return run(auth,text,auth==null?"":auth.familyOwner());
    }
    public static JSONObject run(AuthGateway auth,String text,String owner) throws Exception {
        return run(auth,text,owner,()->true);
    }
    public static JSONObject run(AuthGateway auth,String text,String owner,java.util.function.BooleanSupplier consent) throws Exception {
        if(!consent.getAsBoolean()||!GeminiSession.sameOwner(auth,owner))return null;
        GeminiSession session=GeminiSession.open(auth,"reminder","",owner);
        if(!consent.getAsBoolean()||!GeminiSession.sameOwner(auth,owner))return null;
        URI url=URI.create(GeminiSession.WS+"?access_token="+URLEncoder.encode(session.token,StandardCharsets.UTF_8.name()));
        CountDownLatch done=new CountDownLatch(1);
        AtomicReference<JSONObject> answer=new AtomicReference<>();
        java.util.concurrent.atomic.AtomicBoolean submitted=new java.util.concurrent.atomic.AtomicBoolean();
        String setup=new JSONObject().put("setup",session.setup).toString();
        String sendText=new JSONObject().put("realtimeInput",new JSONObject().put("text",text)).toString();
        WebSocketClient client=new WebSocketClient(url){
            @Override protected void onSetSSLParameters(SSLParameters params){params.setEndpointIdentificationAlgorithm("HTTPS");}
            @Override public void onOpen(ServerHandshake handshake){if(consent.getAsBoolean()&&GeminiSession.sameOwner(auth,owner))send(setup);else close();}
            @Override public void onMessage(String raw){
                if(!consent.getAsBoolean()||!GeminiSession.sameOwner(auth,owner)||raw.length()>512_000){done.countDown();return;}
                try{
                    JSONObject f=new JSONObject(raw);
                    if(f.has("setupComplete")&&submitted.compareAndSet(false,true)){synchronized(auth){GeminiSession.requireOwner(auth,owner);if(!consent.getAsBoolean()){done.countDown();return;}send(sendText);}return;}
                    if(!submitted.get())return;
                    JSONObject value=parseToolFrame(f);
                    if(value!=null){answer.compareAndSet(null,value);done.countDown();return;}
                    JSONObject body=f.optJSONObject("serverContent");
                    if(body!=null&&body.optBoolean("turnComplete"))done.countDown();
                }catch(Exception ex){done.countDown();}
            }
            @Override public void onMessage(ByteBuffer bytes){
                if(bytes.remaining()<=512_000)onMessage(StandardCharsets.UTF_8.decode(bytes).toString());
                else done.countDown();
            }
            @Override public void onClose(int code,String reason,boolean remote){done.countDown();}
            @Override public void onError(Exception ex){done.countDown();}
        };
        try{
            client.connect();
            done.await(10,TimeUnit.SECONDS);
            return consent.getAsBoolean()&&GeminiSession.sameOwner(auth,owner)?answer.get():null;
        }finally{client.close();}
    }
}
