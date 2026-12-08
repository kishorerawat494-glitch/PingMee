package com.pingmee.app.feature.reminder.data;


import com.pingmee.app.feature.reminder.backup.ReminderBackupJob;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import java.util.ArrayList;
import java.util.List;

public final class ReminderStore extends SQLiteOpenHelper {
    public static final class Reminder {
        public final long id, due, anchor; public final String title, state, repeat, zone, priority, category, eventType, notes; public final int rev, advanceDays; public final String cloudId,inputMethod;
        public Reminder(long id,String title,long due,int rev,String state,String repeat,long anchor,String zone,String priority,String category,String eventType,int advanceDays,String notes){
            this(id,title,due,rev,state,repeat,anchor,zone,priority,category,eventType,advanceDays,notes,null,null);
        }
        public Reminder(long id,String title,long due,int rev,String state,String repeat,long anchor,String zone,String priority,String category,String eventType,int advanceDays,String notes,String cloudId,String inputMethod){
            this.cloudId=cloudId; this.inputMethod=inputMethod;
            this.id=id; this.title=title; this.due=due; this.rev=rev; this.state=state; this.repeat=repeat;
            this.anchor=anchor;this.zone=zone;this.priority=priority;this.category=category;this.eventType=eventType;this.advanceDays=advanceDays;this.notes=notes;
        }
        public long id(){return id;}
        public String title(){return title;}
        public long due(){return due;}
        public int rev(){return rev;}
        public String state(){return state;}
    }
    private static final String OWNER_PREF="pingmee-task-scope-v1";
    private final Context application;
    public static void setOwner(Context c,String id){
        String owner=id!=null&&id.matches("[0-9a-f-]{36}")?id:"";
        c.getSharedPreferences(OWNER_PREF,Context.MODE_PRIVATE).edit().putString("owner",owner).apply();
    }
    public String scope(){return application.getSharedPreferences(OWNER_PREF,Context.MODE_PRIVATE).getString("owner","");}

    public ReminderStore(Context c) { super(c, "remindai.db", null, 9); application=c.getApplicationContext(); }
    private void changed(){ReminderBackupJob.enqueueChange(application);}
    private boolean changed(boolean success){if(success)changed();return success;}
    @Override public void onCreate(SQLiteDatabase d) {
        d.execSQL("CREATE TABLE IF NOT EXISTS reminders (id INTEGER PRIMARY KEY AUTOINCREMENT, title TEXT NOT NULL, due INTEGER NOT NULL, rev INTEGER NOT NULL DEFAULT 1, state TEXT NOT NULL DEFAULT 'pending' CHECK(state IN ('pending','notified','missed','done')), repeat_rule TEXT NOT NULL DEFAULT 'Once', anchor INTEGER NOT NULL DEFAULT 0, zone TEXT NOT NULL DEFAULT 'UTC', priority TEXT NOT NULL DEFAULT 'Normal', category TEXT NOT NULL DEFAULT 'Personal', event_type TEXT NOT NULL DEFAULT '', advance_days INTEGER NOT NULL DEFAULT 0, notes TEXT NOT NULL DEFAULT '', cloud_id TEXT, input_method TEXT, owner_scope TEXT NOT NULL DEFAULT '')");
        d.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS reminders_cloud_id ON reminders(cloud_id)");
    }
    @Override public void onUpgrade(SQLiteDatabase d,int a,int b) { if(a==1){
        d.execSQL("ALTER TABLE reminders ADD COLUMN repeat_rule TEXT NOT NULL DEFAULT 'Once'");
        d.execSQL("ALTER TABLE reminders ADD COLUMN anchor INTEGER NOT NULL DEFAULT 0");
        d.execSQL("ALTER TABLE reminders ADD COLUMN zone TEXT NOT NULL DEFAULT 'UTC'");
        d.execSQL("ALTER TABLE reminders ADD COLUMN priority TEXT NOT NULL DEFAULT 'Normal'");
        d.execSQL("UPDATE reminders SET anchor=due");
    }
        if(a<3){
            d.execSQL("ALTER TABLE reminders ADD COLUMN category TEXT NOT NULL DEFAULT 'Personal'");
            d.execSQL("ALTER TABLE reminders ADD COLUMN event_type TEXT NOT NULL DEFAULT ''");
        }
        if(a<4)d.execSQL("ALTER TABLE reminders ADD COLUMN advance_days INTEGER NOT NULL DEFAULT 0");
        if(a<5)d.execSQL("ALTER TABLE reminders ADD COLUMN notes TEXT NOT NULL DEFAULT ''");
        if(a<8){
            d.execSQL("ALTER TABLE reminders ADD COLUMN cloud_id TEXT");
            d.execSQL("ALTER TABLE reminders ADD COLUMN input_method TEXT");
            try(Cursor old=d.rawQuery("SELECT id FROM reminders WHERE cloud_id IS NULL",null)){
                while(old.moveToNext()){
                    ContentValues v=new ContentValues();
                    v.put("cloud_id",java.util.UUID.randomUUID().toString());
                    d.update("reminders",v,"id=?",new String[]{Long.toString(old.getLong(0))});
                }
            }
            d.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS reminders_cloud_id ON reminders(cloud_id)");
        }
        if(a<9){
            d.execSQL("ALTER TABLE reminders ADD COLUMN owner_scope TEXT NOT NULL DEFAULT ''");
            // Carry only a previously bound v2 account's rows, not unknown guest reminders.
            String migrated=application.getSharedPreferences("pingmee-personal-sync-v2",Context.MODE_PRIVATE).getString("owner","");
            if(migrated.matches("[0-9a-f-]{36}")){ContentValues cv=new ContentValues();cv.put("owner_scope",migrated);d.update("reminders",cv,null,null);}
        }
    }
    private static Reminder from(Cursor c) {
        return new Reminder(c.getLong(0),c.getString(1),c.getLong(2),c.getInt(3),c.getString(4),c.getString(5),c.getLong(6),c.getString(7),c.getString(8),c.getString(9),c.getString(10),c.getInt(11),c.getString(12),c.getString(13),c.getString(14));
    }
    public List<Reminder> all() {
        try(Cursor c=getReadableDatabase().rawQuery("SELECT id,title,due,rev,state,repeat_rule,anchor,zone,priority,category,event_type,advance_days,notes,cloud_id,input_method FROM reminders WHERE owner_scope=? ORDER BY state='done',due,id",new String[]{scope()})){
            List<Reminder> r=new ArrayList<>();
            while(c.moveToNext()) r.add(from(c));
            return r;
        }
    }
    public Reminder get(long id) {
        try(Cursor c=getReadableDatabase().rawQuery("SELECT id,title,due,rev,state,repeat_rule,anchor,zone,priority,category,event_type,advance_days,notes,cloud_id,input_method FROM reminders WHERE id=? AND owner_scope=?",new String[]{""+id,scope()})){
            return c.moveToFirst()?from(c):null;
        }
    }
    public long add(String title,long due,String repeat,String zone,String priority) {
        return add(title,due,repeat,zone,priority,"Personal","");
    }
    public long add(String title,long due,String repeat,String zone,String priority,String category,String eventType) {
        return add(title,due,due,repeat,zone,priority,category,eventType,0,"");
    }
    public long add(String title,long due,long anchor,String repeat,String zone,String priority,String category,String eventType,int advanceDays,String notes) {
        return addWithSource(title,due,anchor,repeat,zone,priority,category,eventType,advanceDays,notes,java.util.UUID.randomUUID().toString(),"typed");
    }
    public long addSpoken(String title,long due,long anchor,String repeat,String zone,String priority,String category,String eventType,int advanceDays,String notes) {
        return addWithSource(title,due,anchor,repeat,zone,priority,category,eventType,advanceDays,notes,java.util.UUID.randomUUID().toString(),"voice");
    }
    private long addWithSource(String title,long due,long anchor,String repeat,String zone,String priority,String category,String eventType,int advanceDays,String notes,String cloudId,String inputMethod){
        ContentValues v=new ContentValues();
        v.put("cloud_id",cloudId==null?java.util.UUID.randomUUID().toString():cloudId);
        v.put("input_method",inputMethod);v.put("owner_scope",scope());
        v.put("category",category);v.put("event_type",eventType);v.put("advance_days",advanceDays);v.put("notes",notes);v.put("title",title); v.put("due",due);v.put("anchor",anchor);v.put("repeat_rule",repeat);v.put("zone",zone);v.put("priority",priority);
        SQLiteDatabase d=getWritableDatabase();
        long id=d.insertOrThrow("reminders",null,v);
        if(!d.inTransaction())changed();
        return id;
    }
    public List<Long> addBatch(List<String> titles,List<Long> times,String zone){
        SQLiteDatabase sql=getWritableDatabase();List<Long> result=new ArrayList<>();
        sql.beginTransaction();
        try {
            for(int i=0;i<titles.size();i++)result.add(add(titles.get(i),times.get(i),"Once",zone,"Normal"));
            sql.setTransactionSuccessful();
        }finally{sql.endTransaction();}
        if(!result.isEmpty())changed();
        return result;
    }
    public boolean setNext(Reminder r,String title,long due,String repeat,long anchor,String zone,String priority) {
        ContentValues v=new ContentValues();v.put("title",title);v.put("due",due);v.put("rev",r.rev()+1);v.put("state","pending");v.put("repeat_rule",repeat);v.put("anchor",anchor);v.put("zone",zone);v.put("priority",priority);
        return changed(getWritableDatabase().update("reminders",v,"id=? AND rev=? AND state!='done' AND owner_scope=?",new String[]{""+r.id(),""+r.rev(),scope()})==1);
    }
    public boolean edit(Reminder r,String title,long due,long anchor,String repeat,String zone,String priority,String category,String eventType,int advanceDays,String notes) {
        ContentValues v=new ContentValues();v.put("title",title);v.put("due",due);v.put("anchor",anchor);v.put("zone",zone);
        v.put("rev",r.rev()+1);v.put("state","pending");v.put("repeat_rule",repeat);v.put("priority",priority);
        v.put("category",category);v.put("event_type",eventType);v.put("advance_days",advanceDays);v.put("notes",notes);
        return changed(getWritableDatabase().update("reminders",v,"id=? AND rev=? AND state=? AND owner_scope=?",new String[]{""+r.id(),""+r.rev(),r.state(),scope()})==1);
    }
    public boolean restoreCompletion(Reminder previous,Reminder current) {
        ContentValues v=new ContentValues();v.put("due",previous.due());v.put("rev",current.rev()+1);v.put("state",previous.state());
        return changed(getWritableDatabase().update("reminders",v,"id=? AND rev=? AND state=? AND owner_scope=?",new String[]{""+current.id(),""+current.rev(),current.state(),scope()})==1);
    }
    public boolean transition(Reminder r,String to) {
        ContentValues v=new ContentValues();v.put("state",to);
        return changed(getWritableDatabase().update("reminders",v,"id=? AND rev=? AND state=? AND owner_scope=?",new String[]{""+r.id(),""+r.rev(),r.state(),scope()})==1);
    }
    public List<Long> addVoiceBatch(List<String> titles,List<Long> times,List<String> notes,String zone){
        SQLiteDatabase sql=getWritableDatabase();List<Long> ids=new ArrayList<>();
        sql.beginTransaction();
        try{
            for(int i=0;i<titles.size();i++){
                long at=times.get(i);ids.add(addWithSource(titles.get(i),at,at,"Once",zone,"Normal","Personal","",0,notes.get(i),java.util.UUID.randomUUID().toString(),"voice"));
            }
            sql.setTransactionSuccessful();
        }finally{sql.endTransaction();}
        if(!ids.isEmpty())changed();
        return ids;
    }
    public boolean deleteVoiceBatch(List<Long> ids){
        if(ids==null||ids.isEmpty())return false;
        SQLiteDatabase sql=getWritableDatabase();sql.beginTransaction();
        try{
            for(long id:ids)if(sql.delete("reminders","id=? AND rev=1 AND state='pending' AND owner_scope=?",new String[]{Long.toString(id),scope()})!=1)return false;
            sql.setTransactionSuccessful();
        }finally{sql.endTransaction();}
        changed();
        return true;
    }
    public boolean delete(Reminder r) {
        return changed(getWritableDatabase().delete("reminders","id=? AND rev=? AND owner_scope=?",new String[]{""+r.id(),""+r.rev(),scope()})==1);
    }
    public List<Long> applyCloudSnapshot(String owner,java.util.function.Predicate<List<Reminder>> unchanged,List<Reminder> rows){
        if(owner.isEmpty()||!owner.equals(scope()))return null;
        SQLiteDatabase d=getWritableDatabase();List<Long> changedAlarms=new ArrayList<>();
        d.beginTransaction();
        try{
            if(!owner.equals(scope()))return null;
            List<Reminder> current=all();
            if(!unchanged.test(current))return null;
            java.util.Map<String,Reminder> old=new java.util.HashMap<>();
            for(Reminder x:current)old.put(x.cloudId,x);
            for(Reminder x:rows){
                Reminder same=old.remove(x.cloudId);
                if(same!=null&&sameContent(same,x))continue;
                if(same==null) addWithSource(x.title,x.due,x.anchor,x.repeat,x.zone,x.priority,x.category,x.eventType,x.advanceDays,x.notes,x.cloudId,x.inputMethod);
                ContentValues v=new ContentValues();
                v.put("title",x.title);v.put("due",x.due);v.put("anchor",x.anchor);v.put("state",x.state);
                v.put("repeat_rule",x.repeat);v.put("zone",x.zone);v.put("priority",x.priority);v.put("category",x.category);
                v.put("event_type",x.eventType);v.put("advance_days",x.advanceDays);v.put("notes",x.notes);v.put("input_method",x.inputMethod);
                if(same!=null){v.put("rev",same.rev+1);changedAlarms.add(same.id);}
                if(d.update("reminders",v,"owner_scope=? AND cloud_id=?",new String[]{owner,x.cloudId})!=1)throw new IllegalStateException("Task apply failed");
            }
            for(Reminder gone:old.values()){
                if(d.delete("reminders","owner_scope=? AND id=?",new String[]{owner,Long.toString(gone.id)})!=1)throw new IllegalStateException("Task deletion failed");
                changedAlarms.add(gone.id);
            }
            if(!owner.equals(scope()))return null;
            d.setTransactionSuccessful(); return changedAlarms;
        }finally{d.endTransaction();}
    }
    private static boolean sameContent(Reminder a,Reminder b){
        return a.due==b.due && (a.anchor==0?a.due:a.anchor)==(b.anchor==0?b.due:b.anchor)
         && a.state.equals("done")==b.state.equals("done")&&a.advanceDays==b.advanceDays
         && java.util.Arrays.equals(new Object[]{a.title,a.repeat,a.zone,a.priority,a.category,a.eventType,a.notes,a.inputMethod},
                                    new Object[]{b.title,b.repeat,b.zone,b.priority,b.category,b.eventType,b.notes,b.inputMethod});
    }
    public boolean restoreBackupIfEmpty(List<Reminder> rows){
        SQLiteDatabase d=getWritableDatabase();
        d.beginTransaction();
        try{
            try(Cursor count=d.rawQuery("SELECT COUNT(*) FROM reminders WHERE owner_scope=?",new String[]{scope()})){
                if(!count.moveToFirst()||count.getInt(0)!=0)return false;
            }
            for(Reminder r:rows){
                long id=addWithSource(r.title,r.due,r.anchor,r.repeat,r.zone,r.priority,r.category,r.eventType,r.advanceDays,r.notes,r.cloudId,r.inputMethod);
                if(!"pending".equals(r.state)){
                    ContentValues v=new ContentValues();v.put("state",r.state);
                    if(d.update("reminders",v,"id=?",new String[]{Long.toString(id)})!=1)throw new IllegalStateException("Restore incomplete");
                }
            }
            d.setTransactionSuccessful();return true;
        }finally{d.endTransaction();}
    }
}
