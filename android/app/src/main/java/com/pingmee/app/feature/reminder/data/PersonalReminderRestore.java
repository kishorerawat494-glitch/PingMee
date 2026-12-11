package com.pingmee.app.feature.reminder.data;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import java.util.*;
import java.util.function.BooleanSupplier;
import org.json.*;

/** Complete, stable owner-bound snapshots only. No absence-based deletion.
 * Remote application and outbox suppression share one SQLite transaction. */
public final class PersonalReminderRestore {
    private PersonalReminderRestore(){}
    public interface PageReader { JSONObject read(String after)throws Exception; }
    static final String PENDING="SELECT 1 FROM personal_reminder_outbox WHERE owner=? AND cloud_id=? LIMIT 1";
    static final String LIVE="SELECT id,cloud_revision,rev FROM reminders WHERE owner=? AND cloud_id=?";
    static final String TOMBSTONE="SELECT cloud_revision FROM personal_reminder_tombstones WHERE owner=? AND cloud_id=?";
    static final String GUARD="INSERT INTO personal_reminder_remote_guard(owner,cloud_id) VALUES(?,?)";
    static final String UNGUARD="DELETE FROM personal_reminder_remote_guard WHERE owner=? AND cloud_id=?";
    static final String DELETE_REMOTE="DELETE FROM reminders WHERE owner=? AND cloud_id=? AND cloud_revision<=?";
    static final String INSERT_TOMBSTONE="INSERT OR IGNORE INTO personal_reminder_tombstones(owner,cloud_id,cloud_revision) VALUES(?,?,?)";
    static final String UPDATE_TOMBSTONE="UPDATE personal_reminder_tombstones SET cloud_revision=? WHERE owner=? AND cloud_id=? AND cloud_revision<?";
    public record Result(boolean applied,int changed,int skipped){}
    public static Result restore(ReminderStore store,String owner,BooleanSupplier current,PageReader reader)throws Exception{
        if(!UUID.fromString(owner).toString().equals(owner)||!current.getAsBoolean())return new Result(false,0,0);
        List<JSONObject> rows=readComplete(owner,current,reader);
        if(rows==null)return new Result(false,0,0);
        SQLiteDatabase db=store.getWritableDatabase();db.beginTransaction();int changed=0,skipped=0;
        try{
            for(JSONObject row:rows){
                if(!current.getAsBoolean())return new Result(false,0,0);
                String id=row.getString("id");String[] key={owner,id};long revision=row.getLong("revision");boolean deleted=row.getBoolean("deleted");
                try(Cursor pending=db.rawQuery(PENDING,key)){if(pending.moveToFirst()){skipped++;continue;}}
                long dead=-1;try(Cursor c=db.rawQuery(TOMBSTONE,key)){if(c.moveToFirst())dead=c.getLong(0);}
                long localId=-1,localRevision=-1;int localRev=0;
                try(Cursor c=db.rawQuery(LIVE,key)){if(c.moveToFirst()){localId=c.getLong(0);localRevision=c.getLong(1);localRev=c.getInt(2);}}
                if(revision<=Math.max(localRevision,dead)||(!deleted&&dead>=0)){skipped++;continue;}
                db.execSQL(GUARD,key);
                if(deleted){db.execSQL(INSERT_TOMBSTONE,new Object[]{owner,id,revision});db.execSQL(UPDATE_TOMBSTONE,new Object[]{revision,owner,id,revision});db.execSQL(DELETE_REMOTE,new Object[]{owner,id,revision});}
                else{
                    ContentValues v=values(row);v.put("cloud_revision",revision);
                    if(localId<0){v.put("owner",owner);v.put("cloud_id",id);db.insertOrThrow("reminders",null,v);}
                    else{
                        if(!row.has("announcement_text")){
                            // Legacy snapshots must not replay a stale announcement after a remote rename.
                            try(Cursor c=db.rawQuery("SELECT title FROM reminders WHERE owner=? AND cloud_id=?",key)){
                                if(c.moveToFirst()&&!c.getString(0).equals(row.getString("title")))ReminderStore.putAnnouncement(v,com.pingmee.app.feature.reminder.model.ReminderWireRules.Announcement.empty());
                            }
                        }
                        v.put("rev",Math.addExact(localRev,1));if(db.update("reminders",v,"owner=? AND cloud_id=?",key)!=1)throw new IllegalStateException("Remote update lost");}
                }
                db.execSQL(UNGUARD,key);changed++;
            }
            if(!current.getAsBoolean())return new Result(false,0,0);
            db.setTransactionSuccessful();return new Result(true,changed,skipped);
        }finally{db.endTransaction();}
    }
    static List<JSONObject> readComplete(String owner,BooleanSupplier current,PageReader reader)throws Exception{
        if(!UUID.fromString(owner).toString().equals(owner)||!current.getAsBoolean())return null;
        List<JSONObject> rows=new ArrayList<>();PersonalReminderPageGuard guard=new PersonalReminderPageGuard();
        for(int i=0;i<201&&!guard.complete();i++){
            if(!current.getAsBoolean())return null;
            JSONObject page=reader.read(guard.cursor());
            JSONArray tasks=page.getJSONArray("tasks");
            if(tasks.length()>100||!page.has("next_cursor")||!(page.get("complete") instanceof Boolean))return null;
            List<String> ids=new ArrayList<>();List<JSONObject> buffered=new ArrayList<>();
            for(int j=0;j<tasks.length();j++){
                JSONObject row=tasks.getJSONObject(j);validate(row);ids.add(row.getString("id"));buffered.add(row);
            }
            if(!guard.accept(page.getString("snapshot_token"),ids,page.getBoolean("complete"),page.isNull("next_cursor")?null:page.getString("next_cursor")))return null;
            rows.addAll(buffered);
        }
        if(!guard.complete()||!current.getAsBoolean())return null;
        return rows;
    }
    static JSONObject conflictRow(String owner,String id,BooleanSupplier current,PageReader reader)throws Exception{
        List<JSONObject> rows=readComplete(owner,current,reader);
        if(rows==null)return null;
        for(JSONObject row:rows)if(id.equals(row.getString("id")))return row;
        return null; // absence is not proof of deletion
    }
    static void validate(JSONObject row)throws Exception{
        Object revision=row.get("revision");if(!(revision instanceof Integer||revision instanceof Long)||row.getLong("revision")<=0||!(row.get("deleted") instanceof Boolean))throw new IllegalArgumentException("Invalid remote revision");
        if(row.getBoolean("deleted"))return;
        if(row.getString("title").trim().isEmpty()||row.getString("title").length()>120||row.getString("notes").length()>1000)throw new IllegalArgumentException("Invalid remote text");
        if(row.getLong("due")<0||row.getLong("due")>253402300799999L||row.getLong("anchor")<0||row.getLong("anchor")>253402300799999L)throw new IllegalArgumentException("Invalid remote time");
        java.time.ZoneId.of(row.getString("zone"));
        if(!Set.of("pending","notified","missed","done").contains(row.getString("state"))||!Set.of("Once","Daily","Weekly","Monthly","Yearly").contains(row.getString("repeat"))||!Set.of("Low","Normal","High","Urgent","Important").contains(row.getString("priority"))||!Set.of("Personal","Work","Health","Study","Bills","Other").contains(row.getString("category"))||!Set.of("","Event","Birthday","Anniversary","Other").contains(row.getString("event"))||!Set.of(0,1,3,7).contains(row.getInt("advance")))throw new IllegalArgumentException("Invalid remote metadata");
        alarm(row);
        announcement(row);
    }
    static PersonalAlarmMetadata alarm(JSONObject row)throws Exception{
        if(!row.has("alarm"))return PersonalAlarmMetadata.defaults(); // legacy server rows with no alarm preferences
        JSONObject a=row.getJSONObject("alarm");
        for(String k:List.of("mode","voice","spoken_type","full_screen"))if(!(a.get(k) instanceof Boolean))throw new IllegalArgumentException("Invalid alarm flag");
        for(String k:List.of("followup_at","snoozed_until"))if(!(a.get(k) instanceof Integer||a.get(k) instanceof Long))throw new IllegalArgumentException("Invalid alarm time");
        PersonalAlarmMetadata meta=new PersonalAlarmMetadata(a.getBoolean("mode"),a.getBoolean("voice"),a.getBoolean("spoken_type"),a.getBoolean("full_screen"),a.getLong("followup_at"),a.getLong("snoozed_until"));
        if(!meta.valid(row.getString("state"),row.getString("event"),row.getLong("due")))throw new IllegalArgumentException("Invalid alarm state");return meta;
    }
    static com.pingmee.app.feature.reminder.model.ReminderWireRules.Announcement announcement(JSONObject row) throws Exception {
        if(!row.has("language")&&!row.has("announcement_text"))return null; // old snapshot: preserve local metadata
        Object lang=row.get("language"),text=row.get("announcement_text");
        if(!(lang instanceof String tag)||!(text instanceof String spoken))throw new IllegalArgumentException("Invalid announcement fields");
        return new com.pingmee.app.feature.reminder.model.ReminderWireRules.Announcement(tag,spoken);
    }
    static ContentValues values(JSONObject row)throws Exception{
        ContentValues v=ReminderStore.alarmValues(alarm(row));var spoken=announcement(row);if(spoken!=null)ReminderStore.putAnnouncement(v,spoken);v.put("title",row.getString("title"));v.put("notes",row.getString("notes"));v.put("due",row.getLong("due"));v.put("anchor",row.getLong("anchor"));v.put("zone",row.getString("zone"));v.put("state",row.getString("state"));v.put("repeat_rule",row.getString("repeat"));v.put("priority",row.getString("priority"));v.put("category",row.getString("category"));v.put("event_type",row.getString("event"));v.put("advance_days",row.getInt("advance"));return v;
    }
}
