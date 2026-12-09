package com.pingmee.app.feature.reminder.backup;

import android.os.Handler;
import android.os.Looper;
import com.pingmee.app.feature.auth.AuthGateway;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.net.URLEncoder;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import javax.net.ssl.SSLParameters;
import org.java_websocket.client.WebSocketClient;
import org.java_websocket.handshake.ServerHandshake;
import org.json.JSONObject;

/** Private Realtime invalidation in foreground. Only re-fetch through the account's authenticated API. */
public final class TaskRealtime {
    private final AuthGateway auth;
    private final Runnable pull;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final java.util.concurrent.ExecutorService executor=Executors.newSingleThreadExecutor();
    private final AtomicInteger refs=new AtomicInteger();
    private final AtomicBoolean ticking=new AtomicBoolean();
    private volatile WebSocketClient ws;
    private volatile String owner="",lastToken="",sessionBinding="";
    private volatile boolean stopped=true;
    private volatile long connectAt=0;
    private volatile int epoch=0;
    public TaskRealtime(AuthGateway auth,Runnable pull){this.auth=auth;this.pull=pull;}
    public void start(){stopped=false;tick();}
    public void stop(){
        stopped=true;epoch++;ui.removeCallbacks(pull);
        WebSocketClient old=ws;ws=null;owner="";lastToken="";sessionBinding="";
        if(old!=null)old.close();
    }
    public void close(){stop();executor.shutdownNow();}
    public void tick(){
        if(stopped||!ticking.compareAndSet(false,true))return;
        final int life=epoch;
        try{executor.execute(()->{
            try{
                if(stopped||life!=epoch)return;
                var session=auth.personalSyncSessionV4();
                if(session==null){closeSocket();return;}
                String acct=session.owner(),binding=auth.sessionBinding();
                if(binding.isEmpty()||!auth.personalSyncCurrentV4(session)){closeSocket();return;}
                URI backend=URI.create(auth.projectEndpoint());
                if(!"https".equals(backend.getScheme())||!"jqaxymcmurmrfxzcezfv.supabase.co".equals(backend.getHost()))return;
                String token=session.token();
                if(token.isEmpty()||stopped||life!=epoch||!binding.equals(auth.sessionBinding())||!acct.equals(auth.backupOwner()))return;
                WebSocketClient current=ws;
                if(current!=null&&acct.equals(owner)&&binding.equals(sessionBinding)&&current.isOpen()){
                    send(current,"phoenix","heartbeat",new JSONObject());
                    if(!token.equals(lastToken)){
                        send(current,"realtime:pingmee.tasks."+acct,"access_token",new JSONObject().put("access_token",token));
                        lastToken=token;
                    }
                    return;
                }
                if(current!=null&&acct.equals(owner)&&binding.equals(sessionBinding)&&System.currentTimeMillis()-connectAt<20_000L&&!current.isClosed())return;
                closeSocket();
                connectAt=System.currentTimeMillis();
                String key=URLEncoder.encode(auth.publishableKey(),StandardCharsets.UTF_8.name());
                URI uri=URI.create("wss://"+backend.getHost()+"/realtime/v1/websocket?apikey="+key+"&vsn=1.0.0");
                String topic="realtime:pingmee.tasks."+acct;
                WebSocketClient client=new WebSocketClient(uri){
                    @Override protected void onSetSSLParameters(SSLParameters p){p.setEndpointIdentificationAlgorithm("HTTPS");}
                    @Override public void onOpen(ServerHandshake handshake){
                        if(stopped||life!=epoch||ws!=this||!binding.equals(auth.sessionBinding())){close();return;}
                        try{
                            JSONObject watched=new JSONObject().put("event","*").put("schema","public")
                                .put("table","pingmee_realtime_task_signal").put("filter","account_id=eq."+acct);
                            JSONObject config=new JSONObject().put("private",true)
                                .put("postgres_changes",new org.json.JSONArray().put(watched));
                            TaskRealtime.this.send(this,topic,"phx_join",new JSONObject().put("config",config).put("access_token",token));
                        }catch(Exception error){close();}
                    }
                    @Override public void onMessage(String text){
                        if(stopped||life!=epoch||ws!=this||!binding.equals(auth.sessionBinding())||text.length()>16_384)return;
                        try{
                            JSONObject frame=new JSONObject(text);
                            if(!topic.equals(frame.optString("topic")))return;
                            String event=frame.optString("event");
                            JSONObject payload=frame.optJSONObject("payload");
                            if("phx_error".equals(event)||"phx_close".equals(event)){close();return;}
                            if(payload!=null && (("postgres_changes".equals(event)&&"pingmee_realtime_task_signal".equals(payload.optJSONObject("data")==null?"":payload.optJSONObject("data").optString("table")))
                              ||("phx_reply".equals(event)&&"ok".equals(payload.optString("status"))))){
                                ui.removeCallbacks(pull);ui.postDelayed(pull,350);
                            }
                        }catch(Exception ignored){}
                    }
                    @Override public void onClose(int code,String reason,boolean remote){}
                    @Override public void onError(Exception e){}
                };
                if(stopped||life!=epoch)return;
                owner=acct;lastToken=token;sessionBinding=binding;ws=client;client.connect();
            }catch(Exception ignored){/* periodic pull still catches up */}
            finally{ticking.set(false);}
        });}catch(java.util.concurrent.RejectedExecutionException ignored){ticking.set(false);}
    }
    private void closeSocket(){
        WebSocketClient old=ws;ws=null;owner="";lastToken="";sessionBinding="";
        if(old!=null)old.close();
    }
    private void send(WebSocketClient client,String topic,String event,JSONObject payload)throws Exception{
        client.send(new JSONObject().put("topic",topic).put("event",event).put("ref",Integer.toString(refs.incrementAndGet())).put("payload",payload).toString());
    }
}
