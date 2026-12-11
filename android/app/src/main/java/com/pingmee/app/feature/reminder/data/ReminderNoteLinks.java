package com.pingmee.app.feature.reminder.data;

import android.content.ContentValues;
import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import com.pingmee.app.feature.auth.AuthGateway;
import org.json.JSONArray;

/** Device-local note references. No note contents are duplicated into reminders or PendingIntents. */
public final class ReminderNoteLinks {
    public static final String TABLE_SQL="CREATE TABLE IF NOT EXISTS reminder_note_links(owner TEXT NOT NULL,reminder_id INTEGER NOT NULL,note_id TEXT NOT NULL,PRIMARY KEY(owner,reminder_id),CHECK(length(note_id) BETWEEN 1 AND 128))";
    public static final String CHECK_INSERT_SQL="CREATE TRIGGER IF NOT EXISTS reminder_note_link_owner BEFORE INSERT ON reminder_note_links WHEN NOT EXISTS(SELECT 1 FROM reminders r WHERE r.id=NEW.reminder_id AND r.owner=NEW.owner) BEGIN SELECT RAISE(ABORT,'Reminder owner mismatch'); END";
    public static final String DELETE_SQL="CREATE TRIGGER IF NOT EXISTS reminder_note_link_deleted AFTER DELETE ON reminders BEGIN DELETE FROM reminder_note_links WHERE owner=OLD.owner AND reminder_id=OLD.id; END";
    private ReminderNoteLinks(){}
    static void migrate(SQLiteDatabase db){db.execSQL(TABLE_SQL);db.execSQL(CHECK_INSERT_SQL);db.execSQL(DELETE_SQL);}

    private static boolean current(AuthGateway auth,String owner,String lease){
        return owner!=null&&!owner.isBlank()&&!"guest".equals(owner)&&owner.equals(auth.familyOwner())&&auth.localActionCurrent(owner,lease);
    }
    private static String text(AuthGateway auth,String owner,String lease,String noteId)throws Exception{
        if(noteId==null||noteId.isBlank()||noteId.length()>128||!current(auth,owner,lease))return null;
        JSONArray rows=new JSONArray(auth.readNativeUtility(owner,lease,"notes"));
        String value=null;
        for(int i=0;i<rows.length();i++){
            var row=rows.optJSONObject(i);
            if(row!=null&&noteId.equals(row.optString("id"))&&!row.optBoolean("_deleted")&&row.opt("text") instanceof String body){
                if(value!=null||body.isBlank()||body.length()>500)return null;
                value=body;
            }
        }
        return current(auth,owner,lease)?value:null;
    }

    /** Only callable from the scoped picker; a title, due time, or account change invalidates the captured target. */
    public static boolean link(Context context,String owner,String lease,long id,int rev,String noteId){
        AuthGateway auth=new AuthGateway(context);
        try(ReminderStore db=new ReminderStore(context,owner,lease)){
            if(text(auth,owner,lease,noteId)==null)return false;
            var sql=db.getWritableDatabase();
            sql.beginTransaction();
            try{
                var r=db.get(id);
                if(r==null||r.rev()!=rev||!"pending".equals(r.state())||!current(auth,owner,lease))return false;
                ContentValues v=new ContentValues();v.put("owner",owner);v.put("reminder_id",id);v.put("note_id",noteId);
                if(sql.insertWithOnConflict("reminder_note_links",null,v,SQLiteDatabase.CONFLICT_REPLACE)<0||!current(auth,owner,lease))return false;
                sql.setTransactionSuccessful();return true;
            }finally{sql.endTransaction();}
        }catch(Exception unavailable){return false;}finally{auth.close();}
    }

    public static String resolve(Context context,String owner,String lease,long id,int revision){
        AuthGateway auth=new AuthGateway(context);
        try(ReminderStore db=new ReminderStore(context,owner,lease)){
            if(!current(auth,owner,lease))return null;
            var reminder=db.get(id);
            if(reminder==null||reminder.rev()!=revision||!"notified".equals(reminder.state())||!owner.equals(reminder.owner))return null;
            String noteId;
            try(var row=db.getReadableDatabase().rawQuery("SELECT note_id FROM reminder_note_links WHERE owner=? AND reminder_id=?",
                new String[]{owner,Long.toString(id)})){
                if(!row.moveToFirst())return null;
                noteId=row.getString(0);
            }
            String value=text(auth,owner,lease,noteId);
            var check=db.get(id);
            return check!=null&&check.rev()==revision&&"notified".equals(check.state())&&current(auth,owner,lease)?value:null;
        }catch(Exception unavailable){return null;}finally{auth.close();}
    }
}
