package com.pingmee.app.feature.reminder.data;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import org.json.JSONObject;

/** Durable per-record FIFO. Only a confirmed matching server acknowledgment advances revision.
 * This helper is staged, not wired to the legacy snapshot worker. */
public final class PersonalReminderOutbox {
    private final ReminderStore store;
    private final String owner;
    private final BooleanSupplier stillCurrent;
    public PersonalReminderOutbox(ReminderStore store,String owner,BooleanSupplier stillCurrent){
        if(owner==null||!UUID.fromString(owner).toString().equals(owner))throw new IllegalArgumentException("Account required");
        this.store=store;this.owner=owner;this.stillCurrent=stillCurrent;
    }
    static final String NEXT="SELECT q.seq,q.cloud_id,q.mutation_id,q.operation,q.base_revision,q.title,q.due,q.state,q.repeat_rule,q.anchor,q.zone,q.priority,q.category,q.event_type,q.advance_days,q.notes,q.attempts,q.alarm_mode,q.alarm_voice,q.alarm_spoken_type,q.alarm_full_screen,q.alarm_followup_at,q.snoozed_until,q.language,q.announcement_text FROM personal_reminder_outbox q WHERE q.owner=? AND q.conflict=0 AND q.retry_after<=? AND NOT EXISTS(SELECT 1 FROM personal_reminder_outbox p WHERE p.owner=q.owner AND p.cloud_id=q.cloud_id AND p.seq<q.seq) ORDER BY q.seq LIMIT 1";
    static final String HEAD="SELECT 1 FROM personal_reminder_outbox q WHERE q.owner=? AND q.seq=? AND q.cloud_id=? AND q.mutation_id=? AND q.base_revision=? AND q.conflict=0 AND NOT EXISTS(SELECT 1 FROM personal_reminder_outbox p WHERE p.owner=q.owner AND p.cloud_id=q.cloud_id AND p.seq<q.seq)";
    static final String DELETE_HEAD="DELETE FROM personal_reminder_outbox WHERE owner=? AND seq=? AND cloud_id=? AND mutation_id=? AND base_revision=?";
    static final String REBASE_NEXT="UPDATE personal_reminder_outbox SET base_revision=? WHERE owner=? AND cloud_id=? AND seq=(SELECT min(seq) FROM personal_reminder_outbox WHERE owner=? AND cloud_id=?)";
    static final String SET_REVISION="UPDATE reminders SET cloud_revision=? WHERE owner=? AND cloud_id=? AND cloud_revision<=?";
    static final String SET_TOMBSTONE_REVISION="UPDATE personal_reminder_tombstones SET cloud_revision=? WHERE owner=? AND cloud_id=? AND cloud_revision<=?";
    public record Mutation(long seq,String id,String mutation,String operation,long revision,JSONObject task,int attempts) {}
    public boolean hasRetryableWork(){
        if(!stillCurrent.getAsBoolean())return false;
        try(Cursor c=store.getReadableDatabase().rawQuery("SELECT 1 FROM personal_reminder_outbox q WHERE q.owner=? AND q.conflict=0 AND NOT EXISTS(SELECT 1 FROM personal_reminder_outbox p WHERE p.owner=q.owner AND p.cloud_id=q.cloud_id AND p.seq<q.seq) LIMIT 1",new String[]{owner})){return c.moveToFirst()&&stillCurrent.getAsBoolean();}
    }
    public Mutation next(long now)throws Exception{
        if(!stillCurrent.getAsBoolean())return null;
        try(Cursor c=store.getReadableDatabase().rawQuery(NEXT,new String[]{owner,Long.toString(now)})){
            if(!c.moveToFirst()||!stillCurrent.getAsBoolean())return null;
            JSONObject task=null;
            if("save".equals(c.getString(3)))task=new JSONObject().put("title",c.getString(5)).put("due",c.getLong(6)).put("state",c.getString(7)).put("repeat",c.getString(8)).put("anchor",c.getLong(9)).put("zone",c.getString(10)).put("priority",c.getString(11)).put("category",c.getString(12)).put("event",c.getString(13)).put("advance",c.getInt(14)).put("notes",c.getString(15)).put("alarm",new JSONObject().put("mode",c.getInt(17)!=0).put("voice",c.getInt(18)!=0).put("spoken_type",c.getInt(19)!=0).put("full_screen",c.getInt(20)!=0).put("followup_at",c.getLong(21)).put("snoozed_until",c.getLong(22)));
            if(task!=null&&!c.getString(24).isEmpty())task.put("language",c.getString(23)).put("announcement_text",c.getString(24));
            return new Mutation(c.getLong(0),c.getString(1),c.getString(2),c.getString(3),c.getLong(4),task,c.getInt(16));
        }
    }
    private String[] key(Mutation m){return new String[]{owner,Long.toString(m.seq()),m.id(),m.mutation(),Long.toString(m.revision())};}
    private boolean head(SQLiteDatabase db,Mutation m){try(Cursor c=db.rawQuery(HEAD,key(m))){return c.moveToFirst();}}
    public boolean acknowledge(Mutation m,long serverRevision){
        if(m==null||m.revision()==Long.MAX_VALUE||serverRevision!=m.revision()+1||!stillCurrent.getAsBoolean())return false;
        SQLiteDatabase db=store.getWritableDatabase();db.beginTransaction();
        try{
            if(!stillCurrent.getAsBoolean()||!head(db,m))return false;
            db.execSQL(DELETE_HEAD,key(m));
            db.execSQL(REBASE_NEXT,new Object[]{serverRevision,owner,m.id(),owner,m.id()});
            db.execSQL(SET_REVISION,new Object[]{serverRevision,owner,m.id(),serverRevision});
            db.execSQL(SET_TOMBSTONE_REVISION,new Object[]{serverRevision,owner,m.id(),serverRevision});
            if(!stillCurrent.getAsBoolean())return false;
            db.setTransactionSuccessful();return true;
        }finally{db.endTransaction();}
    }
    public boolean fail(Mutation m,boolean conflict,long now){
        if(m==null||!stillCurrent.getAsBoolean())return false;
        SQLiteDatabase db=store.getWritableDatabase();db.beginTransaction();
        try{
            if(!stillCurrent.getAsBoolean()||!head(db,m))return false;
            ContentValues values=new ContentValues();
            int attempts=Math.min(10,Math.max(0,m.attempts())+1);
            values.put("attempts",attempts);values.put("retry_after",now+Math.min(600000L,5000L*(1L<<attempts)));
            values.put("conflict",conflict?1:0);
            boolean changed=db.update("personal_reminder_outbox",values,"owner=? AND seq=? AND cloud_id=? AND mutation_id=? AND base_revision=?",key(m))==1;
            if(!changed||!stillCurrent.getAsBoolean())return false;
            db.setTransactionSuccessful();return true;
        }finally{db.endTransaction();}
    }
}
