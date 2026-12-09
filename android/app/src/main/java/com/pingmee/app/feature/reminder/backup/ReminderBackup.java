package com.pingmee.app.feature.reminder.backup;

import com.pingmee.app.feature.auth.AuthGateway;
import com.pingmee.app.feature.reminder.data.*;
import android.content.Context;
import android.content.SharedPreferences;
import java.nio.charset.StandardCharsets;
import java.time.ZoneId;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.BooleanSupplier;
import org.json.*;

/** WS01 integration candidate. Replaces device snapshots with owner-scoped per-record sync.
 * Deploy only after coordinated V4 backend tests. Explicit cloud-sync consent is retained. */
public final class ReminderBackup {
    private static final int MAX_ROWS=500,MAX_BYTES=950000;
    public static final String PREFS="pingmee-reminder-backup";
    private static final ReentrantLock SERIAL=new ReentrantLock();
    private static final Object CONSENT_LOCK=new Object();
    private final Context app;private final AuthGateway auth;private final ReminderStore store;
    private final SharedPreferences prefs;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final AtomicBoolean busy=new AtomicBoolean();
    public ReminderBackup(Context context,AuthGateway auth,ReminderStore store){
        app=context.getApplicationContext();this.auth=auth;this.store=store;prefs=app.getSharedPreferences(PREFS,Context.MODE_PRIVATE);
    }
    private static boolean canonical(String owner){try{return owner!=null&&UUID.fromString(owner).toString().equals(owner);}catch(IllegalArgumentException ex){return false;}}
    static boolean enabled(Context c,String owner){
        if(!AuthGateway.STAGED_CLOUD_ENABLED)return false;
        if(!canonical(owner))return false;SharedPreferences p=c.getSharedPreferences(PREFS,Context.MODE_PRIVATE);
        // Never borrow a previous account's consent. Preserve existing opt-in only for its explicit owner.
        return p.contains("v4-enabled:"+owner)?p.getBoolean("v4-enabled:"+owner,false):owner.equals(p.getString("owner",""))&&p.getBoolean("enabled",false);
    }
    public boolean enabled(){return enabled(app,auth.backupOwner());}
    public boolean requested(){return enabled();}
    public String status(){
        String owner=auth.backupOwner();if(!canonical(owner))return "";
        if(!AuthGateway.STAGED_CLOUD_ENABLED)return "Cloud backup awaiting backend acceptance";
        if(!enabled(app,owner))return "Backup paused";
        try{
            int[] q=store.personalQueueCounts(owner);
            if(q[1]>0)return "Reminder conflicts need review";
            if(q[0]>0)return "Backup pending";
        }catch(RuntimeException ex){return "Backup pending";}
        return prefs.getString("v4-status:"+owner,"Backup pending");
    }
    public void pause(String owner,Runnable changed){
        synchronized(CONSENT_LOCK){if(!canonical(owner)||!owner.equals(auth.backupOwner()))return;
            if(!prefs.edit().putBoolean("v4-enabled:"+owner,false).putString("v4-status:"+owner,"Backup paused").commit())return;}
        ReminderBackupJob.cancel(app);changed.run();
    }
    public void refresh(String consentOwner,Runnable changed,Runnable restored){
        if(!AuthGateway.STAGED_CLOUD_ENABLED)return;
        if(consentOwner!=null)synchronized(CONSENT_LOCK){
            if(canonical(consentOwner)&&consentOwner.equals(auth.backupOwner())&&consentOwner.equals(store.currentOwner())){
                if(!prefs.edit().putBoolean("v4-enabled:"+consentOwner,true).putString("v4-status:"+consentOwner,"Backup pending").commit())return;
            }
        }
        if(!enabled())return;
        ReminderBackupJob.ensurePeriodic(app);
        if(!ReminderBackupJob.online(app)){ReminderBackupJob.enqueue(app);return;}
        if(!busy.compareAndSet(false,true))return;
        try{worker.execute(()->{
            // Dedicated handles: Activity destruction must not close an active worker's database.
            try(ReminderStore db=new ReminderStore(app)){
                AuthGateway gateway=new AuthGateway(app);
                try{ReminderBackup b=new ReminderBackup(app,gateway,db);
                    try{if(b.sync(false,()->worker.isShutdown(),changed,restored))ReminderBackupJob.enqueue(app);}finally{b.close();}
                }finally{gateway.close();}
            }catch(Exception ex){ReminderBackupJob.enqueue(app);}finally{busy.set(false);}
        });}catch(RejectedExecutionException ex){busy.set(false);}
    }
    public boolean sync(boolean job,BooleanSupplier cancelled,Runnable changed,Runnable restored){
        if(cancelled.getAsBoolean()||!enabled())return false;
        if(!ReminderBackupJob.online(app))return true;
        if(!SERIAL.tryLock())return true;
        try{
            AuthGateway.PersonalSyncSession session=auth.personalSyncSessionV4();
            if(session==null)return enabled();
            String owner=session.owner();
            BooleanSupplier current=()->!cancelled.getAsBoolean()&&enabled(app,owner)&&auth.personalSyncCurrentV4(session)&&owner.equals(store.currentOwner());
            if(!current.getAsBoolean())return false;
            PersonalSyncCycle.Outcome result=PersonalSyncCycle.run(new PersonalSyncCycle.Port(){
                public boolean current(){return current.getAsBoolean();}
                public boolean restore()throws Exception{
                    var r=PersonalReminderRestore.restore(store,owner,current,after->auth.readPersonalTaskSnapshotV4(session,after));
                    if(r.applied()&&r.changed()>0&&current()){com.pingmee.app.feature.widget.WidgetLifecycle.refreshFromStore(app);restored.run();}
                    return r.applied();
                }
                public PersonalSyncCycle.Drain drain()throws Exception{
                    var r=PersonalReminderSync.drain(auth,store,session,()->!current());
                    return new PersonalSyncCycle.Drain(r.acknowledged(),r.retry(),r.conflict());
                }
            });
            if(result==PersonalSyncCycle.Outcome.CANCELLED||!current.getAsBoolean())return false;
            String label=switch(result){case SYNCED->"Last sync completed";case CONFLICT->"Reminder conflicts need review";default->"Backup pending";};
            if(prefs.edit().putString("v4-status:"+owner,label).commit()&&current.getAsBoolean())changed.run();
            return result==PersonalSyncCycle.Outcome.RETRY;
        }catch(Exception ex){return !cancelled.getAsBoolean()&&enabled();}finally{SERIAL.unlock();}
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
}
