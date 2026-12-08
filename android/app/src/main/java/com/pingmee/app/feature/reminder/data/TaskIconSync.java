package com.pingmee.app.feature.reminder.data;


import com.pingmee.app.feature.auth.AuthGateway;
import android.content.Context;
import android.graphics.BitmapFactory;
import android.os.SystemClock;
import android.util.AtomicFile;
import android.util.Base64;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Iterator;
import java.util.function.Consumer;
import org.json.JSONObject;

public final class TaskIconSync {
    private static final int MAX_BYTES=524288;
    private final AuthGateway auth;
    private final AtomicFile cache;
    private volatile boolean running;
    private volatile long nextAttempt;
    private volatile JSONObject current;
    public TaskIconSync(Context context, AuthGateway auth){
        this.auth=auth;
        String key=auth.iconProjectKey();
        if(key==null||!key.matches("[A-Za-z0-9.-]{1,150}")) key="unknown";
        cache=new AtomicFile(new File(context.getFilesDir(),"task-icons-"+key+".json"));
    }
    public void refresh(Consumer<JSONObject> publish){
        if(current!=null)publish.accept(current);
        if(running||SystemClock.elapsedRealtime()<nextAttempt)return;
        running=true;
        new Thread(()->{
            try{
                if(current==null&&cache.getBaseFile().length()<=MAX_BYTES){
                    try{
                        byte[] bytes=cache.readFully();
                        if(bytes.length<=MAX_BYTES)current=validated(new JSONObject(new String(bytes,StandardCharsets.UTF_8)));
                        if(current!=null)publish.accept(current);
                    }catch(Exception ignored){}
                }
                JSONObject fetched=validated(auth.fetchTaskIconCatalog());
                if(fetched==null)throw new java.io.IOException("Invalid icon catalog");
                if(current==null||!current.optString("revision").equals(fetched.optString("revision"))){
                    current=fetched;publish.accept(fetched);
                    FileOutputStream out=null;
                    try{out=cache.startWrite();out.write(fetched.toString().getBytes(StandardCharsets.UTF_8));cache.finishWrite(out);}
                    catch(Exception ignored){if(out!=null)cache.failWrite(out);}
                }
                nextAttempt=SystemClock.elapsedRealtime()+21600000L;
            }catch(Exception ignored){nextAttempt=SystemClock.elapsedRealtime()+900000L;}
            finally{running=false;}
        },"PingMee task icons").start();
    }
    public static JSONObject validated(JSONObject raw) throws Exception{
        String revision=raw.optString("revision","");
        JSONObject icons=raw.optJSONObject("icons");
        if(!revision.matches("[a-f0-9]{32}")||icons==null||icons.length()==0||icons.length()>100)return null;
        JSONObject safe=new JSONObject();int total=0;
        Iterator<String> keys=icons.keys();
        while(keys.hasNext()){
            String key=keys.next();Object data=icons.opt(key);
            if(!key.matches("[a-z][a-z0-9-]{0,63}")||!(data instanceof String))return null;
            String image=(String)data;total+=image.length();
            if(total>490000||image.length()>16000||!image.matches("UklGR[A-Za-z0-9+/]*={0,2}"))return null;
            byte[] bytes=Base64.decode(image,Base64.DEFAULT);
            if(bytes.length<16||bytes[8]!='W'||bytes[9]!='E'||bytes[10]!='B'||bytes[11]!='P')return null;
            BitmapFactory.Options opts=new BitmapFactory.Options();opts.inJustDecodeBounds=true;
            BitmapFactory.decodeByteArray(bytes,0,bytes.length,opts);
            if(!"image/webp".equals(opts.outMimeType)||opts.outWidth<1||opts.outHeight<1||opts.outWidth>512||opts.outHeight>512)return null;
            safe.put(key,image);
        }
        return new JSONObject().put("revision",revision).put("icons",safe);
    }
}
