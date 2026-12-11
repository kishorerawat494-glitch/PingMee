package com.pingmee.app.feature.reminder.data;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import java.util.UUID;
import org.json.JSONObject;
import java.util.Objects;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

/** Explicit user resolution only. Archive complete local mutation chain, optionally create a new
 * local copy, and replace the original with a verified cloud row in the same transaction.
 * Never rebase a conflicting mutation automatically or overwrite another device's edit. */
public final class PersonalReminderConflict {
    private PersonalReminderConflict(){}
    public enum Choice { USE_CLOUD, KEEP_LOCAL_AS_COPY }
    public record Result(boolean resolved,String newCloudId){}
    static final String CHECK_HEAD="SELECT mutation_id,conflict FROM personal_reminder_outbox WHERE owner=? AND cloud_id=? ORDER BY seq LIMIT 1";
    static final String ARCHIVE="INSERT INTO personal_reminder_conflict_archive(seq,owner,cloud_id,mutation_id,operation,base_revision,title,due,rev,state,repeat_rule,anchor,zone,priority,category,event_type,advance_days,notes,alarm_mode,alarm_voice,alarm_spoken_type,alarm_full_screen,alarm_followup_at,snoozed_until,language,announcement_text,attempts,retry_after,conflict,resolution_id,resolved_at) SELECT q.seq,q.owner,q.cloud_id,q.mutation_id,q.operation,q.base_revision,q.title,q.due,q.rev,q.state,q.repeat_rule,q.anchor,q.zone,q.priority,q.category,q.event_type,q.advance_days,q.notes,q.alarm_mode,q.alarm_voice,q.alarm_spoken_type,q.alarm_full_screen,q.alarm_followup_at,q.snoozed_until,q.language,q.announcement_text,q.attempts,q.retry_after,q.conflict,?,? FROM personal_reminder_outbox q WHERE q.owner=? AND q.cloud_id=?";
    static final String COPY="INSERT INTO reminders(owner,cloud_id,title,due,state,repeat_rule,anchor,zone,priority,category,event_type,advance_days,notes,alarm_mode,alarm_voice,alarm_spoken_type,alarm_full_screen,alarm_followup_at,snoozed_until,language,announcement_text) SELECT owner,?,title,due,state,repeat_rule,anchor,zone,priority,category,event_type,advance_days,notes,alarm_mode,alarm_voice,alarm_spoken_type,alarm_full_screen,alarm_followup_at,snoozed_until,language,announcement_text FROM personal_reminder_outbox WHERE owner=? AND cloud_id=? ORDER BY seq DESC LIMIT 1";
    static final String HAS_LOCAL_DELETE="SELECT 1 FROM personal_reminder_outbox WHERE owner=? AND cloud_id=? AND operation='delete' LIMIT 1";
    static final String REMOVE_PENDING="DELETE FROM personal_reminder_outbox WHERE owner=? AND cloud_id=?";
    static final String REMOVE_LOCAL="DELETE FROM reminders WHERE owner=? AND cloud_id=?";
    static final String REMOVE_LOCAL_TOMBSTONE="DELETE FROM personal_reminder_tombstones WHERE owner=? AND cloud_id=?";
    static final String CONFLICTS="SELECT q.cloud_id,q.mutation_id,q.base_revision,q.title,(SELECT l.title FROM personal_reminder_outbox l WHERE l.owner=q.owner AND l.cloud_id=q.cloud_id ORDER BY l.seq DESC LIMIT 1),(SELECT l.operation FROM personal_reminder_outbox l WHERE l.owner=q.owner AND l.cloud_id=q.cloud_id ORDER BY l.seq DESC LIMIT 1),(SELECT l.mutation_id FROM personal_reminder_outbox l WHERE l.owner=q.owner AND l.cloud_id=q.cloud_id ORDER BY l.seq DESC LIMIT 1) FROM personal_reminder_outbox q WHERE q.owner=? AND q.conflict=1 AND NOT EXISTS(SELECT 1 FROM personal_reminder_outbox h WHERE h.owner=q.owner AND h.cloud_id=q.cloud_id AND h.seq<q.seq) ORDER BY q.seq LIMIT 100";
    static final String CONFLICT_REPLACE_LIVE="UPDATE reminders SET title=?,cloud_revision=?,rev=rev+1 WHERE owner=? AND cloud_id=?";
    public record Entry(String id,String mutation,long baseRevision,String localTitle,String operation,String tailMutation){}
    public record Review(Entry entry,JSONObject remote){}
    public static List<Entry> list(ReminderStore store,String owner,BooleanSupplier current){
        List<Entry> rows=new ArrayList<>();
        if(!canonical(owner)||!current.getAsBoolean()||!owner.equals(store.currentOwner()))return rows;
        try(Cursor c=store.getReadableDatabase().rawQuery(CONFLICTS,new String[]{owner})){
            while(c.moveToNext())rows.add(new Entry(c.getString(0),c.getString(1),c.getLong(2),c.getString(4),c.getString(5),c.getString(6)));
        }
        return current.getAsBoolean()&&owner.equals(store.currentOwner())?rows:new ArrayList<>();
    }
    public static Review review(ReminderStore store,String owner,Entry entry,BooleanSupplier current,PersonalReminderRestore.PageReader reader)throws Exception{
        if(entry==null||!list(store,owner,current).contains(entry))return null;
        JSONObject remote=PersonalReminderRestore.conflictRow(owner,entry.id(),current,reader);
        if(remote==null||remote.getLong("revision")<=entry.baseRevision()||!current.getAsBoolean())return null;
        return new Review(entry,remote);
    }
    /** Explicit user choice against the exact reviewed cloud row. Re-read a complete snapshot before changing anything. */
    public static Result resolve(ReminderStore store,String owner,Review shown,Choice choice,BooleanSupplier current,PersonalReminderRestore.PageReader reader)throws Exception{
        if(shown==null||choice==null||!canonical(owner)||!current.getAsBoolean()||!owner.equals(store.currentOwner()))return new Result(false,null);
        Review fresh=review(store,owner,shown.entry(),current,reader);
        if(fresh==null||!fresh.remote().toString().equals(shown.remote().toString()))return new Result(false,null);
        Entry entry=fresh.entry();JSONObject row=fresh.remote();String id=entry.id(),expectedHead=entry.mutation();
        SQLiteDatabase db=store.getWritableDatabase();db.beginTransaction();String[] key={owner,id};
        try{
            if(!list(store,owner,current).contains(entry))return new Result(false,null);
            try(Cursor c=db.rawQuery(CHECK_HEAD,key)){if(!c.moveToFirst()||c.getInt(1)!=1||!expectedHead.equals(c.getString(0)))return new Result(false,null);}
            if(!current.getAsBoolean())return new Result(false,null);
            boolean localDelete;try(Cursor c=db.rawQuery(HAS_LOCAL_DELETE,key)){localDelete=c.moveToFirst();}
            long remoteRevision=row.getLong("revision"),localId=-1;int localRev=0;
            try(Cursor c=db.rawQuery(PersonalReminderRestore.LIVE,key)){if(c.moveToFirst()){localId=c.getLong(0);if(c.getLong(1)>remoteRevision)return new Result(false,null);localRev=c.getInt(2);}}
            String resolution=UUID.randomUUID().toString(),copy=null;
            db.execSQL(ARCHIVE,new Object[]{resolution,System.currentTimeMillis(),owner,id});
            if(choice==Choice.KEEP_LOCAL_AS_COPY){copy=UUID.randomUUID().toString();db.execSQL(COPY,new Object[]{copy,owner,id});db.execSQL(MARK_RECOVERED,new Object[]{owner,resolution,copy,System.currentTimeMillis()});}
            db.execSQL(PersonalReminderRestore.GUARD,key);
            if(row.getBoolean("deleted")){
                db.execSQL(PersonalReminderRestore.INSERT_TOMBSTONE,new Object[]{owner,id,remoteRevision});
                db.execSQL(PersonalReminderRestore.UPDATE_TOMBSTONE,new Object[]{remoteRevision,owner,id,remoteRevision});
                db.execSQL(REMOVE_LOCAL,key);
            }else{
                if(localDelete)db.execSQL(REMOVE_LOCAL_TOMBSTONE,key);
                try(Cursor c=db.rawQuery(PersonalReminderRestore.TOMBSTONE,key)){if(c.moveToFirst())return new Result(false,null);}
                ContentValues v=PersonalReminderRestore.values(row);v.put("cloud_revision",remoteRevision);
                if(localId<0){v.put("owner",owner);v.put("cloud_id",id);db.insertOrThrow("reminders",null,v);}
                else{v.put("rev",Math.addExact(localRev,1));if(db.update("reminders",v,"owner=? AND cloud_id=?",key)!=1)return new Result(false,null);}
            }
            db.execSQL(REMOVE_PENDING,key);
            db.execSQL(PersonalReminderRestore.UNGUARD,key);
            if(!current.getAsBoolean()||!owner.equals(store.currentOwner()))return new Result(false,null);
            db.setTransactionSuccessful();return new Result(true,copy);
        }finally{db.endTransaction();}
    }
    static final String ARCHIVE_LIST="SELECT a.resolution_id,a.title,a.operation,a.resolved_at FROM personal_reminder_conflict_archive a WHERE a.owner=? AND NOT EXISTS(SELECT 1 FROM personal_reminder_conflict_archive b WHERE b.owner=a.owner AND b.resolution_id=a.resolution_id AND b.seq>a.seq) AND NOT EXISTS(SELECT 1 FROM personal_reminder_archive_recovery r WHERE r.owner=a.owner AND r.resolution_id=a.resolution_id) ORDER BY a.resolved_at DESC LIMIT 100";
    static final String ARCHIVE_COPY="INSERT INTO reminders(owner,cloud_id,title,due,state,repeat_rule,anchor,zone,priority,category,event_type,advance_days,notes,alarm_mode,alarm_voice,alarm_spoken_type,alarm_full_screen,alarm_followup_at,snoozed_until,language,announcement_text) SELECT owner,?,title,due,CASE WHEN state='done' THEN 'done' WHEN due<=? THEN 'missed' ELSE 'pending' END,repeat_rule,anchor,zone,priority,category,event_type,advance_days,notes,alarm_mode,alarm_voice,alarm_spoken_type,alarm_full_screen,0,0,language,announcement_text FROM personal_reminder_conflict_archive a WHERE owner=? AND resolution_id=? AND NOT EXISTS(SELECT 1 FROM personal_reminder_archive_recovery r WHERE r.owner=a.owner AND r.resolution_id=a.resolution_id) ORDER BY seq DESC LIMIT 1";
    static final String MARK_RECOVERED="INSERT INTO personal_reminder_archive_recovery(owner,resolution_id,copy_cloud_id,recovered_at) VALUES(?,?,?,?)";
    public record Archived(String resolution,String title,String operation,long resolvedAt){}
    public static boolean hasRecoverableArchive(ReminderStore store,String owner,BooleanSupplier current){
        if(!canonical(owner)||!current.getAsBoolean()||!owner.equals(store.currentOwner()))return false;
        try(Cursor c=store.getReadableDatabase().rawQuery("SELECT EXISTS("+ARCHIVE_LIST+")",new String[]{owner})){
            return c.moveToFirst()&&c.getInt(0)==1&&current.getAsBoolean()&&owner.equals(store.currentOwner());
        }
    }
    public static List<Archived> archived(ReminderStore store,String owner,BooleanSupplier current){
        List<Archived> result=new ArrayList<>();
        if(!canonical(owner)||!current.getAsBoolean()||!owner.equals(store.currentOwner()))return result;
        try(Cursor c=store.getReadableDatabase().rawQuery(ARCHIVE_LIST,new String[]{owner})){
            while(c.moveToNext())result.add(new Archived(c.getString(0),c.getString(1),c.getString(2),c.getLong(3)));
        }
        return current.getAsBoolean()&&owner.equals(store.currentOwner())?result:new ArrayList<>();
    }
    public static boolean recoverArchiveAsCopy(ReminderStore store,String owner,Archived entry,BooleanSupplier current){
        if(entry==null||!canonical(entry.resolution())||!archived(store,owner,current).contains(entry))return false;
        SQLiteDatabase db=store.getWritableDatabase();db.beginTransaction();
        try{
            if(!archived(store,owner,current).contains(entry))return false;
            String copy=UUID.randomUUID().toString();long now=System.currentTimeMillis();
            db.execSQL(ARCHIVE_COPY,new Object[]{copy,now,owner,entry.resolution()});
            try(Cursor c=db.rawQuery("SELECT changes()",null)){if(!c.moveToFirst()||c.getInt(0)!=1)return false;}
            db.execSQL(MARK_RECOVERED,new Object[]{owner,entry.resolution(),copy,now});
            if(!current.getAsBoolean()||!owner.equals(store.currentOwner()))return false;
            db.setTransactionSuccessful();return true;
        }finally{db.endTransaction();}
    }
    private static boolean canonical(String id){try{return id!=null&&UUID.fromString(id).toString().equals(id);}catch(IllegalArgumentException ex){return false;}}
}
