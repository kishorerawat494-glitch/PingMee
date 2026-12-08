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
    private static final int MAX_ROWS=5000, MAX_BYTES=12000000;
    public static final String PREFS="pingmee-personal-live-v3";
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
        if(owner.equals(statusOwner)&&!status.isEmpty())return status;
        return enabled()?"Waiting to sync":"Task sync ready";
    }
    public boolean enabled(){String owner=auth.backupOwner();return !owner.isEmpty()&&owner.equals(prefs.getString("owner",""))&&prefs.getBoolean("enabled",false);}
    private void message(String owner,String next,Runnable changed){
        if(!owner.isEmpty()&&owner.equals(auth.backupOwner())&&(!next.equals(status)||!owner.equals(statusOwner))){
            statusOwner=owner;status=next;changed.run();
        }
    }
    public void pause(String owner,Runnable changed){
        if(!owner.equals(auth.backupOwner()))return;
        SharedPreferences.Editor edit=prefs.edit().remove("consent").putBoolean("paused-"+owner,true);
        if(owner.equals(prefs.getString("owner","")))edit.putBoolean("enabled",false);
        edit.commit();ReminderBackupJob.cancel(app);message(owner,"Task sync paused",changed);
    }
    public boolean requested(){String owner=auth.backupOwner();return enabled()||(!owner.isEmpty()&&owner.equals(prefs.getString("consent","")));}
    public void refresh(String consentOwner,Runnable changed,Runnable restored){
        if(consentOwner!=null&&!consentOwner.isEmpty()&&consentOwner.equals(auth.backupOwner())){
            prefs.edit().putString("consent",consentOwner).commit();
        }
        final String current=auth.backupOwner();
        if(!current.isEmpty()&&(!prefs.getBoolean("paused-"+current,false)||current.equals(consentOwner))
           &&(!current.equals(prefs.getString("owner",""))||!enabled())){
            prefs.edit().putString("owner",current).putBoolean("enabled",true)
                .putString("generation",java.util.UUID.randomUUID().toString()).remove("paused-"+current).commit();
        }
        if((consentOwner!=null||requested())&&!prefs.getBoolean("conflict",false))ReminderBackupJob.enqueue(app);
        if(!ReminderBackupJob.online(app)||!busy.compareAndSet(false,true))return;
        try{worker.execute(()->{
            try{
                if(sync(false,()->worker.isShutdown(),changed,restored)&&requested())ReminderBackupJob.enqueue(app);
            }finally{busy.set(false);}
        });}catch(java.util.concurrent.RejectedExecutionException e){busy.set(false);}
    }
    // Device data is an alarm/offline cache. All cloud operations are per-task and
    // authenticated to the current account; an entire backup is never uploaded.
    public boolean sync(boolean job,java.util.function.BooleanSupplier cancelled,Runnable changed,Runnable restored){
        if(cancelled.getAsBoolean()||!ReminderBackupJob.online(app))return requested();
        if(!SERIAL.tryLock())return requested();
        String account=auth.backupOwner();
        try{
            if(account.isEmpty()||!account.equals(store.scope())||cancelled.getAsBoolean())return false;
            if(prefs.getBoolean("paused-"+account,false)&&!account.equals(prefs.getString("consent","")))return false;
            prefs.edit().putString("owner",account).putBoolean("enabled",true).putBoolean("conflict",false)
                .remove("paused-"+account).remove("consent").commit();
            AuthGateway.BackupSession session=auth.backupSession();
            if(session==null||!account.equals(session.owner())||cancelled.getAsBoolean())return false;
            String generation=prefs.getString("generation","");
            String stateKey="tasks-basis-"+account;
            JSONObject basis=new JSONObject(prefs.getString(stateKey,"{}"));
            java.util.Map<String,JSONObject> local=index(encode(store.all()).getJSONArray("reminders"));
            java.util.Map<String,JSONObject> remote=fetch(session,cancelled);
            java.util.Set<String> keys=new java.util.TreeSet<>(local.keySet());
            java.util.Iterator<String> oldKeys=basis.keys();while(oldKeys.hasNext())keys.add(oldKeys.next());
            boolean conflict=false,wrote=false;
            for(String id:keys){
                if(cancelled.getAsBoolean()||!account.equals(auth.backupOwner())||!account.equals(store.scope()))return false;
                JSONObject prior=basis.optJSONObject(id), phone=local.get(id), cloud=remote.get(id);
                String h=fingerprint(phone), current=fingerprint(cloud);
                String baseHash=prior==null?null:prior.optString("hash");
                long baseVersion=prior==null?0:prior.optLong("revision");
                long remoteVersion=cloud==null?0:cloud.optLong("revision");
                TaskSyncDecision.Action action=TaskSyncDecision.decide(h,current,baseHash,baseVersion,remoteVersion);
                if(action==TaskSyncDecision.Action.CONFLICT){conflict=true;continue;}
                if(action!=TaskSyncDecision.Action.SAVE&&action!=TaskSyncDecision.Action.DELETE)continue;
                String operation=action==TaskSyncDecision.Action.DELETE?"delete":"save";
                String mutation=java.util.UUID.nameUUIDFromBytes((id+"|"+baseVersion+"|"+operation+"|"+h).getBytes(StandardCharsets.UTF_8)).toString();
                JSONObject ack=auth.writePersonalTask(session,id,baseVersion,mutation,operation,phone);
                if(ack.optBoolean("ok")){
                    if(phone==null)basis.remove(id);
                    else basis.put(id,new JSONObject().put("hash",h).put("revision",ack.getLong("revision")));
                    // Persist only hashes and revisions, not another task backup.
                    if(!prefs.edit().putString(stateKey,basis.toString()).commit())return true;
                    wrote=true;
                }else if(ack.optBoolean("conflict")||ack.optBoolean("missing")){
                    conflict=true;wrote=true;
                }else return true;
            }
            if(wrote)remote=fetch(session,cancelled);
            if(cancelled.getAsBoolean()||!account.equals(auth.backupOwner())||!account.equals(store.scope()))return false;
            JSONObject accepted=new JSONObject();
            JSONArray rows=new JSONArray();
            for(var entry:remote.entrySet()){
                JSONObject row=entry.getValue();
                accepted.put(entry.getKey(),new JSONObject().put("hash",fingerprint(row)).put("revision",row.getLong("revision")));
                rows.put(row);
            }
            List<ReminderStore.Reminder> restoredRows=decode(new JSONObject().put("version",1).put("reminders",rows));
            List<Long> alarmChanges=store.applyCloudSnapshot(account,currentRows->{
                try{return sameRows(local,index(encode(currentRows).getJSONArray("reminders")));}catch(Exception invalid){return false;}
            },restoredRows);
            if(alarmChanges==null)return true;
            if(!prefs.edit().putString(stateKey,accepted.toString()).putString("saved_generation",generation).commit())return true;
            for(long id:alarmChanges)com.pingmee.app.feature.reminder.alarm.AlertEngine.clear(app,id);
            if(!sameRows(local,remote)){restored.run();}
            message(account,conflict?"This task changed on another phone. Latest saved version kept.":"Synced",changed);
            return !generation.equals(prefs.getString("generation",""));
        }catch(Exception e){
            if(requested())message(account,"Waiting to sync",changed);
            return requested();
        }finally{SERIAL.unlock();}
    }
    private java.util.Map<String,JSONObject> fetch(AuthGateway.BackupSession session,java.util.function.BooleanSupplier cancelled)throws Exception{
        java.util.Map<String,JSONObject> result=new java.util.TreeMap<>();
        String after=null;
        for(int page=0;page<1000;page++){
            if(cancelled.getAsBoolean()||!session.owner().equals(auth.backupOwner()))throw new IllegalStateException("Sync cancelled");
            JSONObject response=auth.readPersonalTasks(session,after);
            JSONArray rows=response.getJSONArray("tasks");
            for(int i=0;i<rows.length();i++){
                JSONObject row=rows.getJSONObject(i);String id=row.getString("id");
                if(!java.util.UUID.fromString(id).toString().equals(id))throw new IllegalArgumentException();
                after=id;result.put(id,row);
            }
            if(!response.optBoolean("has_more"))return result;
            if(rows.length()==0)throw new IllegalStateException("Missing task page cursor");
        }
        throw new IllegalStateException("Task pagination did not finish");
    }
    private static java.util.Map<String,JSONObject> index(JSONArray rows)throws Exception{
        java.util.Map<String,JSONObject> out=new java.util.TreeMap<>();
        for(int i=0;i<rows.length();i++){JSONObject row=rows.getJSONObject(i);out.put(row.getString("id"),row);}
        return out;
    }
    private static String fingerprint(JSONObject row)throws Exception{
        if(row==null)return null;
        JSONObject normal=new JSONObject();
        for(String k:new String[]{"id","title","notes","due","anchor","state","repeat","zone","priority","category","event","advance","input_method"})
            normal.put(k,row.opt(k)==null?JSONObject.NULL:row.opt(k));
        return hash(normal);
    }
    private static boolean sameRows(java.util.Map<String,JSONObject> a,java.util.Map<String,JSONObject> b)throws Exception{
        if(!a.keySet().equals(b.keySet()))return false;
        for(String k:a.keySet())if(!java.util.Objects.equals(fingerprint(a.get(k)),fingerprint(b.get(k))))return false;
        return true;
    }
    public void close(){worker.shutdownNow();}
    public static JSONObject encode(List<ReminderStore.Reminder> list)throws Exception{
        if(list.size()>MAX_ROWS)throw new IllegalArgumentException();
        JSONArray rows=new JSONArray();
        for(ReminderStore.Reminder r:list)rows.put(new JSONObject().put("id",r.cloudId).put("input_method",r.inputMethod==null?JSONObject.NULL:r.inputMethod).put("title",r.title).put("due",r.due)
            .put("anchor",r.anchor==0?r.due:r.anchor).put("state","done".equals(r.state)?"done":"pending").put("repeat",r.repeat).put("zone",r.zone)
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
            String cloudId=r.getString("id");
            if(!java.util.UUID.fromString(cloudId).toString().equals(cloudId))throw new IllegalArgumentException();
            String method=r.isNull("input_method")?null:r.getString("input_method");
            if(method!=null&&!"voice".equals(method)&&!"typed".equals(method))throw new IllegalArgumentException();
            result.add(new ReminderStore.Reminder(0,title,due,1,state,repeat,anchor,zone,priority,category,event,advance,notes,cloudId,method));
        }
        return result;
    }
    private static String hash(JSONObject data)throws Exception{
        byte[] h=MessageDigest.getInstance("SHA-256").digest(data.toString().getBytes(StandardCharsets.UTF_8));
        return android.util.Base64.encodeToString(h,android.util.Base64.NO_WRAP);
    }
}
