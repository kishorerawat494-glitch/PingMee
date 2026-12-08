package com.pingmee.app.feature.reminder.backup;


import com.pingmee.app.feature.auth.AuthGateway;
import com.pingmee.app.feature.reminder.data.ReminderStore;
import android.content.Context;
import android.content.SharedPreferences;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import org.json.JSONArray;
import org.json.JSONObject;

public final class ReminderBackup {
    private static final int MAX_ROWS=500, MAX_BYTES=950000;
    public static final String PREFS="pingmee-reminder-backup";
    private static final java.util.concurrent.locks.ReentrantLock SERIAL=new java.util.concurrent.locks.ReentrantLock();
    private final Context app;
    private final AuthGateway auth;
    private final ReminderStore store;
    private final SharedPreferences prefs;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final AtomicBoolean busy=new AtomicBoolean();
    private volatile String status="",statusOwner="";
    public ReminderBackup(Context context,AuthGateway auth,ReminderStore store){
        this.app=context.getApplicationContext();this.auth=auth;this.store=store;
        prefs=app.getSharedPreferences(PREFS,Context.MODE_PRIVATE);
    }
    public String status(){
        String owner=auth.backupOwner();
        if(owner.isEmpty()||!auth.status().optBoolean("signedIn",false))return "";
        if(owner.equals(prefs.getString("consent","")))return "Backup pending";
        if(enabled()){
            if(prefs.getBoolean("conflict",false))return "Newer backup kept";
            if(prefs.getString("generation","").equals(prefs.getString("saved_generation","-"))&&prefs.contains("hash"))return "Backed up";
            if(owner.equals(statusOwner)&&java.util.Arrays.asList("Backup limit reached; reminders stay on this phone","No reminders to back up yet").contains(status))return status;
            return "Backup pending";
        }
        return owner.equals(statusOwner)&&!status.isEmpty()?status:"Not backed up";
    }
    public boolean enabled(){String owner=auth.backupOwner();return !owner.isEmpty()&&owner.equals(prefs.getString("owner",""))&&prefs.getBoolean("enabled",false);}
    private void message(String owner,String next,Runnable changed){
        if(!owner.isEmpty()&&owner.equals(auth.backupOwner())&&(!next.equals(status)||!owner.equals(statusOwner))){
            statusOwner=owner;status=next;changed.run();
        }
    }
    public void pause(String owner,Runnable changed){
        if(!owner.equals(auth.backupOwner()))return;
        SharedPreferences.Editor edit=prefs.edit().remove("consent");
        if(owner.equals(prefs.getString("owner","")))edit.putBoolean("enabled",false);
        edit.commit();ReminderBackupJob.cancel(app);message(owner,"Backup paused",changed);
    }
    public boolean requested(){String owner=auth.backupOwner();return enabled()||(!owner.isEmpty()&&owner.equals(prefs.getString("consent","")));}
    public void refresh(String consentOwner,Runnable changed,Runnable restored){
        if(consentOwner!=null&&!consentOwner.isEmpty()&&consentOwner.equals(auth.backupOwner())){
            prefs.edit().putString("consent",consentOwner).commit();
        }
        if((consentOwner!=null||requested())&&!prefs.getBoolean("conflict",false))ReminderBackupJob.enqueue(app);
        if(!ReminderBackupJob.online(app)||!busy.compareAndSet(false,true))return;
        try{worker.execute(()->{
            try{
                if(sync(false,()->worker.isShutdown(),changed,restored)&&requested())ReminderBackupJob.enqueue(app);
            }finally{busy.set(false);}
        });}catch(java.util.concurrent.RejectedExecutionException e){busy.set(false);}
    }
    // Returns true only when durable work still needs retrying. No notifications or alarm changes on sync failure.
    public boolean sync(boolean job,java.util.function.BooleanSupplier cancelled,Runnable changed,Runnable restored){
        if(cancelled.getAsBoolean())return false;
        if(!ReminderBackupJob.online(app))return requested();
        if(!SERIAL.tryLock())return requested();
        String account=auth.backupOwner();
        try{
            if(account.isEmpty()||cancelled.getAsBoolean())return false;
            String bound=prefs.getString("owner","");
            boolean consent=account.equals(prefs.getString("consent",""));
            if(!bound.isEmpty()&&!bound.equals(account)){
                if(consent)prefs.edit().remove("consent").apply();
                message(account,"Backup belongs to another account on this phone",changed);return false;
            }
            boolean on=enabled();
            if(!on&&!consent&&(job||!bound.isEmpty()))return false;
            if(prefs.getBoolean("conflict",false)&&on&&!consent)return false;
            AuthGateway.BackupSession session=auth.backupSession();
            if(session==null||!account.equals(session.owner())||cancelled.getAsBoolean())return false;
            String generation=prefs.getString("generation","");
            List<ReminderStore.Reminder> local=store.all();
            if(bound.isEmpty()){
                JSONObject remote=auth.readReminderBackup(session);
                String revision=remote.optString("revision");
                if(!account.equals(auth.backupOwner())||cancelled.getAsBoolean())return false;
                if(job&&!account.equals(prefs.getString("consent","")))return false;
                if(!revision.isEmpty()){
                    if(!local.isEmpty()){
                        prefs.edit().remove("consent").apply();
                        message(account,"Existing cloud backup kept; this phone already has reminders",changed);return false;
                    }
                    List<ReminderStore.Reminder> rows=decode(remote.getJSONObject("payload"));
                    synchronized(auth){
                        if(!account.equals(auth.backupOwner())||cancelled.getAsBoolean()||!store.restoreBackupIfEmpty(rows))return false;
                        if(!prefs.edit().putString("owner",account).putBoolean("enabled",true).remove("consent")
                            .putString("revision",revision).putString("hash",hash(encode(rows)))
                            .putString("saved_generation",generation).commit())return true;
                    }
                    message(account,"Reminders restored",changed);restored.run();
                    return !generation.equals(prefs.getString("generation",""));
                }
                if(!consent){message(account,"Not backed up",changed);return false;}
                if(!account.equals(prefs.getString("consent","")))return false;
                if(!prefs.edit().putString("owner",account).putBoolean("enabled",true).remove("consent")
                    .putString("revision","").remove("hash").commit())return true;
            }else if(consent){
                if(!account.equals(prefs.getString("consent","")))return false;
                if(!prefs.edit().putBoolean("enabled",true).remove("consent").commit())return true;
            }
            if(!enabled()||!account.equals(auth.backupOwner())||cancelled.getAsBoolean())return false;
            if(local.size()>MAX_ROWS){message(account,"Backup limit reached; reminders stay on this phone",changed);return false;}
            JSONObject payload=encode(local);
            decode(payload);
            String digest=hash(payload);
            if(digest.equals(prefs.getString("hash",""))){
                prefs.edit().putString("saved_generation",generation).apply();message(account,"Backed up",changed);
                return !generation.equals(prefs.getString("generation",""));
            }
            String expected=prefs.getString("revision","");
            if(local.isEmpty()&&expected.isEmpty()){message(account,"No reminders to back up yet",changed);return false;}
            JSONObject saved=auth.saveReminderBackup(session,payload,expected);
            String revision=saved.optString("revision");
            if(saved.optBoolean("conflict")){
                // A previous attempt may have committed before Android stopped it.
                // Only acknowledge when the cloud data is exactly this snapshot.
                JSONObject remote=auth.readReminderBackup(session);
                JSONObject previous=remote.optJSONObject("payload");
                if(previous!=null&&digest.equals(hash(encode(decode(previous))))){
                    revision=remote.optString("revision");
                }else{
                    prefs.edit().putBoolean("conflict",true).apply();
                    message(account,"Newer backup kept",changed);return false;
                }
            }
            if(!revision.matches("[0-9a-fA-F-]{36}")||!account.equals(auth.backupOwner()))return false;
            if(!prefs.edit().putString("revision",revision).putString("hash",digest).putBoolean("conflict",false)
                .putString("saved_generation",generation).commit())return true;
            message(account,"Backed up",changed);
            return !generation.equals(prefs.getString("generation",""));
        }catch(IllegalArgumentException e){return false;}
        catch(Exception e){
            if(requested())message(account,"Backup pending",changed);
            return requested();
        }finally{SERIAL.unlock();}
    }
    public void close(){worker.shutdownNow();}
    public static JSONObject encode(List<ReminderStore.Reminder> list)throws Exception{
        if(list.size()>MAX_ROWS)throw new IllegalArgumentException();
        JSONArray rows=new JSONArray();
        for(ReminderStore.Reminder r:list)rows.put(new JSONObject().put("title",r.title).put("due",r.due)
            .put("anchor",r.anchor==0?r.due:r.anchor).put("state",r.state).put("repeat",r.repeat).put("zone",r.zone)
            .put("priority",r.priority).put("category",r.category).put("event",r.eventType)
            .put("advance",r.advanceDays).put("notes",r.notes));
        JSONObject payload=new JSONObject().put("version",1).put("reminders",rows);
        if(payload.toString().getBytes(StandardCharsets.UTF_8).length>MAX_BYTES)throw new IllegalArgumentException();
        return payload;
    }
    public static List<ReminderStore.Reminder> decode(JSONObject payload)throws Exception{
        if(payload.getInt("version")!=1)throw new IllegalArgumentException();
        JSONArray rows=payload.getJSONArray("reminders");
        if(rows.length()>MAX_ROWS||payload.toString().getBytes(StandardCharsets.UTF_8).length>MAX_BYTES)throw new IllegalArgumentException();
        List<ReminderStore.Reminder> result=new ArrayList<>();
        for(int i=0;i<rows.length();i++){
            JSONObject r=rows.getJSONObject(i);
            String title=r.getString("title"),state=r.getString("state"),repeat=r.getString("repeat"),
                zone=r.getString("zone"),priority=r.getString("priority"),category=r.getString("category"),event=r.getString("event"),notes=r.getString("notes");
            int advance=r.getInt("advance");long due=r.getLong("due"),anchor=r.getLong("anchor");
            if(title.trim().isEmpty()||title.length()>120||notes.length()>1000||due<0||anchor<0||due>253402300799999L||anchor>253402300799999L
                ||!java.util.Arrays.asList("pending","notified","missed","done").contains(state)||!java.util.Arrays.asList("Once","Daily","Weekly","Monthly","Yearly").contains(repeat)
                ||!java.util.Arrays.asList("Low","Normal","High","Urgent","Important").contains(priority)||!java.util.Arrays.asList("Personal","Work","Health","Study","Bills","Other").contains(category)
                ||!java.util.Arrays.asList("","Birthday","Anniversary","Other").contains(event)||!java.util.Arrays.asList(0,1,3,7).contains(advance))throw new IllegalArgumentException();
            ZoneId.of(zone);
            result.add(new ReminderStore.Reminder(0,title,due,1,state,repeat,anchor,zone,priority,category,event,advance,notes));
        }
        return result;
    }
    private static String hash(JSONObject data)throws Exception{
        byte[] h=MessageDigest.getInstance("SHA-256").digest(data.toString().getBytes(StandardCharsets.UTF_8));
        return android.util.Base64.encodeToString(h,android.util.Base64.NO_WRAP);
    }
}
