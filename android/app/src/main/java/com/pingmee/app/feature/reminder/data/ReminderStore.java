package com.pingmee.app.feature.reminder.data;


import com.pingmee.app.feature.reminder.backup.ReminderBackupJob;
import com.pingmee.app.feature.auth.AuthGateway;
import com.pingmee.app.feature.reminder.model.ReminderWireRules;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import java.util.ArrayList;
import java.util.List;

public final class ReminderStore extends SQLiteOpenHelper {
    private static final String EDIT_OCCURRENCE_WHERE="id=? AND owner=? AND rev=? AND state=? AND state!='done'";
    public static final class Reminder {
        public final String owner; public final PersonalAlarmMetadata alarm; public final long id, due, anchor; public final String title, state, repeat, zone, priority, category, eventType, notes; public final int rev, advanceDays;
        public Reminder(long id,String title,long due,int rev,String state,String repeat,long anchor,String zone,String priority,String category,String eventType,int advanceDays,String notes){
            this(id,title,due,rev,state,repeat,anchor,zone,priority,category,eventType,advanceDays,notes,"",PersonalAlarmMetadata.defaults());
        }
        private Reminder(long id,String title,long due,int rev,String state,String repeat,long anchor,String zone,String priority,String category,String eventType,int advanceDays,String notes,String owner,PersonalAlarmMetadata alarm){
            this.owner=owner;this.alarm=alarm; this.id=id; this.title=title; this.due=due; this.rev=rev; this.state=state; this.repeat=repeat;
            this.anchor=anchor;this.zone=zone;this.priority=priority;this.category=category;this.eventType=eventType;this.advanceDays=advanceDays;this.notes=notes;
        }
        public long id(){return id;} public String title(){return title;} public long due(){return due;} public int rev(){return rev;} public String state(){return state;}
    }
    private final Context application;
    private final String boundOwner,boundBinding;
    public ReminderStore(Context c) { this(c,null,null); }
    public ReminderStore(Context c,String owner,String binding){
        super(c,"remindai.db",null,9);application=c.getApplicationContext();boundOwner=owner;boundBinding=binding;
        if((owner==null)!=(binding==null))throw new IllegalArgumentException("Incomplete scope");
    }
    private String activeOwner(){
        AuthGateway auth=new AuthGateway(application);
        try{
            if(boundOwner!=null)return auth.localActionCurrent(boundOwner,boundBinding)?boundOwner:"";
            String owner=auth.utilityOwner();
            if("guest".equals(owner))return owner;
            return java.util.UUID.fromString(owner).toString();
        }catch(RuntimeException invalid){return "";}finally{auth.close();}
    }
    public String currentOwner(){return activeOwner();}
    private boolean owns(Reminder r){return r!=null&&!r.owner.isEmpty()&&r.owner.equals(activeOwner());}
    private String requireOwner(){String owner=activeOwner();if(owner.isEmpty())throw new IllegalStateException("Reminder account unavailable");return owner;}
    private void changed(){ReminderBackupJob.enqueueChange(application);try{com.pingmee.app.feature.widget.WidgetLifecycle.refreshFromStore(application);}catch(RuntimeException ignored){}}
    private boolean changed(boolean success){if(success)changed();return success;}
    @Override public void onCreate(SQLiteDatabase d) {
        d.execSQL("CREATE TABLE IF NOT EXISTS reminders (id INTEGER PRIMARY KEY AUTOINCREMENT, title TEXT NOT NULL, due INTEGER NOT NULL, rev INTEGER NOT NULL DEFAULT 1, state TEXT NOT NULL DEFAULT 'pending' CHECK(state IN ('pending','notified','missed','done')), repeat_rule TEXT NOT NULL DEFAULT 'Once', anchor INTEGER NOT NULL DEFAULT 0, zone TEXT NOT NULL DEFAULT 'UTC', priority TEXT NOT NULL DEFAULT 'Normal', category TEXT NOT NULL DEFAULT 'Personal', event_type TEXT NOT NULL DEFAULT '', advance_days INTEGER NOT NULL DEFAULT 0, notes TEXT NOT NULL DEFAULT '')");
        PersonalReminderSchema.migrate(d);
        ws08HistorySchema(d);
        PersonalReminderSchema.migrateArchive(d);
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
        if(a<8)PersonalReminderSchema.migrate(d);
        if(a==8)PersonalReminderSchema.ensureAlarmColumns(d);
        if(a<9){ws08HistorySchema(d);PersonalReminderSchema.migrateArchive(d);}
    }
    private static Reminder from(Cursor c) {
        return new Reminder(c.getLong(0),c.getString(1),c.getLong(2),c.getInt(3),c.getString(4),c.getString(5),c.getLong(6),c.getString(7),c.getString(8),c.getString(9),c.getString(10),c.getInt(11),c.getString(12),c.getString(13),new PersonalAlarmMetadata(c.getInt(14)!=0,c.getInt(15)!=0,c.getInt(16)!=0,c.getInt(17)!=0,c.getLong(18),c.getLong(19)));
    }
    public List<Reminder> all() {
        String owner=activeOwner();
        if(owner.isEmpty())return new ArrayList<>();
        try(Cursor c=getReadableDatabase().rawQuery("SELECT id,title,due,rev,state,repeat_rule,anchor,zone,priority,category,event_type,advance_days,notes,owner,alarm_mode,alarm_voice,alarm_spoken_type,alarm_full_screen,alarm_followup_at,snoozed_until FROM reminders WHERE owner=? ORDER BY state='done',due,id",new String[]{owner})){
            List<Reminder> r=new ArrayList<>();
            while(c.moveToNext()) r.add(from(c));
            if(!owner.equals(activeOwner()))return new ArrayList<>();
            return r;
        }
    }
    public Reminder get(long id) {
        String owner=activeOwner();
        if(owner.isEmpty())return null;
        try(Cursor c=getReadableDatabase().rawQuery("SELECT id,title,due,rev,state,repeat_rule,anchor,zone,priority,category,event_type,advance_days,notes,owner,alarm_mode,alarm_voice,alarm_spoken_type,alarm_full_screen,alarm_followup_at,snoozed_until FROM reminders WHERE id=? AND owner=?",new String[]{""+id,owner})){
            return c.moveToFirst()&&owner.equals(activeOwner())?from(c):null;
        }
    }
    public long add(String title,long due,String repeat,String zone,String priority) {
        return add(title,due,repeat,zone,priority,"Personal","");
    }
    public long add(String title,long due,String repeat,String zone,String priority,String category,String eventType) {
        return add(title,due,due,repeat,zone,priority,category,eventType,0,"");
    }
    public long add(String title,long due,long anchor,String repeat,String zone,String priority,String category,String eventType,int advanceDays,String notes) {
        String owner=requireOwner();SQLiteDatabase sql=getWritableDatabase();long id;
        sql.beginTransaction();try{id=addOwned(owner,title,due,anchor,repeat,zone,priority,category,eventType,advanceDays,notes);if(!owner.equals(requireOwner()))throw new IllegalStateException("Reminder account changed");sql.setTransactionSuccessful();}finally{sql.endTransaction();}
        changed();return id;
    }
    private long addOwned(String owner,String title,long due,long anchor,String repeat,String zone,String priority,String category,String eventType,int advanceDays,String notes){
        return addOwned(owner,title,due,anchor,repeat,zone,priority,category,eventType,advanceDays,notes,PersonalAlarmMetadata.defaults());
    }
    private long addOwned(String owner,String title,long due,long anchor,String repeat,String zone,String priority,String category,String eventType,int advanceDays,String notes,PersonalAlarmMetadata alarm){
        if(!owner.equals(requireOwner()))throw new IllegalStateException("Reminder account changed");
        if(alarm==null||!alarm.valid("pending",eventType,due))throw new IllegalArgumentException("Invalid alarm preference");
        ContentValues v=new ContentValues(); v.put("owner",owner);v.put("cloud_id",java.util.UUID.randomUUID().toString());v.put("category",category);v.put("event_type",eventType);v.put("advance_days",advanceDays);v.put("notes",notes);v.put("title",title); v.put("due",due);v.put("anchor",anchor);v.put("repeat_rule",repeat);v.put("zone",zone);v.put("priority",priority);
        v.put("alarm_mode",alarm.alarm()?1:0);v.put("alarm_voice",alarm.voice()?1:0);v.put("alarm_spoken_type",alarm.spokenType()?1:0);v.put("alarm_full_screen",alarm.fullScreen()?1:0);v.put("alarm_followup_at",alarm.followupAt());v.put("snoozed_until",alarm.snoozedUntil());
        SQLiteDatabase d=getWritableDatabase();
        long id=d.insertOrThrow("reminders",null,v);
        if(!d.inTransaction())changed();
        return id;
    }
    public List<Long> addBatch(List<String> titles,List<Long> times,String zone){
        String owner=requireOwner(); SQLiteDatabase sql=getWritableDatabase();List<Long> result=new ArrayList<>();
        sql.beginTransaction();
        try {
            for(int i=0;i<titles.size();i++)result.add(addOwned(owner,titles.get(i),times.get(i),times.get(i),"Once",zone,"Normal","Personal","",0,""));
            if(!owner.equals(requireOwner()))throw new IllegalStateException("Reminder account changed");
            sql.setTransactionSuccessful();
        }finally{sql.endTransaction();}
        if(!result.isEmpty())changed();
        return result;
    }
    public boolean setNext(Reminder r,String title,long due,String repeat,long anchor,String zone,String priority) {
        if(!owns(r))return false;
        ContentValues v=new ContentValues();v.put("title",title);v.put("due",due);v.put("rev",r.rev()+1);v.put("state","pending");v.put("alarm_followup_at",0);v.put("snoozed_until",0);v.put("repeat_rule",repeat);v.put("anchor",anchor);v.put("zone",zone);v.put("priority",priority);
        return changed(getWritableDatabase().update("reminders",v,"id=? AND owner=? AND rev=? AND state=? AND state!='done'",new String[]{""+r.id(),r.owner,""+r.rev(),r.state()})==1);
    }
    public boolean edit(Reminder r,String title,long due,long anchor,String repeat,String zone,String priority,String category,String eventType,int advanceDays,String notes) {
        if(!owns(r))return false;
        ContentValues v=editValues(r,title,due,anchor,repeat,zone,priority,category,eventType,advanceDays,notes);
        if(!eventType.isEmpty()){v.put("alarm_mode",0);v.put("alarm_voice",0);v.put("alarm_spoken_type",0);}
        return boundMutation(r,()->getWritableDatabase().update("reminders",v,"id=? AND owner=? AND rev=? AND state=?",new String[]{""+r.id(),r.owner,""+r.rev(),r.state()})==1);
    }
    /** Compare the captured occurrence and write its schedule and alarm preferences together. */
    public boolean editWithAlarm(Reminder r,String owner,String binding,String title,long due,long anchor,String repeat,String zone,String priority,String category,String eventType,int advanceDays,String notes,PersonalAlarmMetadata alarm){
        if(r==null||boundOwner==null||!boundOwner.equals(owner)||!boundOwner.equals(r.owner)||!boundBinding.equals(binding)
            ||"done".equals(r.state())||alarm==null||!alarm.valid("pending",eventType,due)
            ||alarm.followupAt()!=0||alarm.snoozedUntil()!=0)return false;
        final ContentValues values=editValues(r,title,due,anchor,repeat,zone,priority,category,eventType,advanceDays,notes);
        values.putAll(alarmValues(alarm));
        boolean saved=ws08Atomic(owner,binding,()->{
            Reminder current=get(r.id());
            // Alarm-only writes do not advance rev; compare their snapshot under the same lock.
            if(current==null||current.rev()!=r.rev()||!current.alarm.equals(r.alarm))return false;
            return getWritableDatabase().update("reminders",values,EDIT_OCCURRENCE_WHERE,
                new String[]{Long.toString(r.id()),owner,Integer.toString(r.rev()),r.state()})==1;
        });
        return changed(saved);
    }
    private static ContentValues editValues(Reminder r,String title,long due,long anchor,String repeat,String zone,String priority,String category,String eventType,int advanceDays,String notes){
        ContentValues v=new ContentValues();v.put("title",title);v.put("due",due);v.put("anchor",anchor);v.put("zone",zone);
        v.put("rev",Math.addExact(r.rev(),1));v.put("state","pending");v.put("alarm_followup_at",0);v.put("snoozed_until",0);v.put("repeat_rule",repeat);v.put("priority",priority);
        v.put("category",category);v.put("event_type",eventType);v.put("advance_days",advanceDays);v.put("notes",notes);
        return v;
    }
    private boolean boundMutation(Reminder r,java.util.function.BooleanSupplier work){
        if(boundOwner==null)return changed(work.getAsBoolean());
        SQLiteDatabase sql=getWritableDatabase();sql.beginTransaction();boolean success=false;
        try{if(!owns(r)||!work.getAsBoolean()||!owns(r))return false;sql.setTransactionSuccessful();success=true;}finally{sql.endTransaction();}
        return changed(success);
    }
    public boolean restoreCompletion(Reminder previous,Reminder current) {
        if(!owns(current)||previous==null||!current.owner.equals(previous.owner)||current.id()!=previous.id())return false;
        ContentValues v=new ContentValues();v.put("due",previous.due());v.put("rev",current.rev()+1);v.put("state",previous.state());v.put("alarm_followup_at",previous.alarm.followupAt());v.put("snoozed_until",previous.alarm.snoozedUntil());
        return changed(getWritableDatabase().update("reminders",v,"id=? AND owner=? AND rev=? AND state=?",new String[]{""+current.id(),current.owner,""+current.rev(),current.state()})==1);
    }
    public boolean transition(Reminder r,String to) {
        if(!owns(r))return false;
        ContentValues v=new ContentValues();v.put("state",to);v.put("alarm_followup_at",0);v.put("snoozed_until",0);
        return changed(getWritableDatabase().update("reminders",v,"id=? AND owner=? AND rev=? AND state=?",new String[]{""+r.id(),r.owner,""+r.rev(),r.state()})==1);
    }
    public boolean updateAlarm(long id,java.util.function.UnaryOperator<PersonalAlarmMetadata> transform){
        SQLiteDatabase db=getWritableDatabase();db.beginTransaction();boolean success=false;
        try{
            Reminder r=get(id);if(r==null||!owns(r))return false;
            PersonalAlarmMetadata next=transform.apply(r.alarm);
            if(next==null||!next.valid(r.state(),r.eventType,r.due()))return false;
            if(next.equals(r.alarm)){db.setTransactionSuccessful();return true;}
            ContentValues v=alarmValues(next);
            if(db.update("reminders",v,"id=? AND owner=? AND rev=? AND state=?",new String[]{Long.toString(id),r.owner,Integer.toString(r.rev()),r.state()})!=1||!owns(r))return false;
            db.setTransactionSuccessful();success=true;
        }finally{db.endTransaction();}
        return changed(success);
    }
    static ContentValues alarmValues(PersonalAlarmMetadata a){
        ContentValues v=new ContentValues();v.put("alarm_mode",a.alarm()?1:0);v.put("alarm_voice",a.voice()?1:0);v.put("alarm_spoken_type",a.spokenType()?1:0);v.put("alarm_full_screen",a.fullScreen()?1:0);v.put("alarm_followup_at",a.followupAt());v.put("snoozed_until",a.snoozedUntil());return v;
    }
    public boolean snooze(Reminder r,long due){
        if(!owns(r)||!r.eventType.isEmpty()||!"notified".equals(r.state())||due<=0||due>PersonalAlarmMetadata.MAX_TIME)return false;
        ContentValues v=new ContentValues();v.put("due",due);v.put("rev",Math.addExact(r.rev(),1));v.put("state","pending");v.put("alarm_followup_at",0);v.put("snoozed_until",due);
        return changed(getWritableDatabase().update("reminders",v,"id=? AND owner=? AND rev=? AND state='notified'",new String[]{Long.toString(r.id()),r.owner,Integer.toString(r.rev())})==1);
    }
    public int legacyQuarantineCount(){
        try(Cursor c=getReadableDatabase().rawQuery("SELECT count(*) FROM reminders WHERE owner='legacy-unidentified'",null)){return c.moveToFirst()?c.getInt(0):0;}
    }
    /** Voice snapshot reads a captured owner, not the current user at each row. A scope change throws rather than returning a misleading empty snapshot. */
    public List<Reminder> voiceSnapshot(String expectedOwner){
        requireVoiceOwner(expectedOwner);
        try(Cursor c=getReadableDatabase().rawQuery("SELECT id,title,due,rev,state,repeat_rule,anchor,zone,priority,category,event_type,advance_days,notes,owner,alarm_mode,alarm_voice,alarm_spoken_type,alarm_full_screen,alarm_followup_at,snoozed_until FROM reminders WHERE owner=? ORDER BY state='done',due,id",new String[]{expectedOwner})){
            List<Reminder> rows=new ArrayList<>();
            while(c.moveToNext()){Reminder row=from(c);if(!expectedOwner.equals(row.owner))throw new IllegalStateException("Reminder scope mismatch");rows.add(row);}
            requireVoiceOwner(expectedOwner);return rows;
        }
    }
    private void requireVoiceOwner(String expectedOwner){
        if(expectedOwner==null||expectedOwner.isEmpty()||!expectedOwner.equals(requireOwner()))throw new IllegalStateException("Reminder account changed");
    }
    public List<Long> addVoiceBatch(List<String> titles,List<Long> times,List<String> notes,String zone){
        return addVoiceBatch(requireOwner(),titles,times,notes,zone,java.util.Collections.nCopies(titles.size(),"Once"),java.util.Collections.nCopies(titles.size(),"Normal"));
    }
    public List<Long> addVoiceBatch(List<String> titles,List<Long> times,List<String> notes,String zone,List<String> repeats,List<String> priorities){
        return addVoiceBatch(requireOwner(),titles,times,notes,zone,repeats,priorities);
    }
    public List<Long> addVoiceBatch(String expectedOwner,List<String> titles,List<Long> times,List<String> notes,String zone,List<String> repeats,List<String> priorities){
        return addVoiceBatch(expectedOwner,titles,times,notes,zone,repeats,priorities,()->true);
    }
    private void requireVoiceSession(String expectedOwner,java.util.function.BooleanSupplier active){
        requireVoiceOwner(expectedOwner);if(active==null||!active.getAsBoolean())throw new IllegalStateException("Voice session changed");
    }
    public List<Long> addVoiceBatch(String expectedOwner,List<String> titles,List<Long> times,List<String> notes,String zone,List<String> repeats,List<String> priorities,java.util.function.BooleanSupplier active){
        return addVoiceBatch(expectedOwner,titles,times,notes,zone,repeats,priorities,java.util.Collections.nCopies(titles.size(),PersonalAlarmMetadata.defaults()),active);
    }
    public List<Long> addVoiceBatch(String expectedOwner,List<String> titles,List<Long> times,List<String> notes,String zone,List<String> repeats,List<String> priorities,List<PersonalAlarmMetadata> alarms,java.util.function.BooleanSupplier active){
        return addVoiceBatch(expectedOwner,titles,times,notes,zone,repeats,priorities,alarms,
            titles==null?null:java.util.Collections.nCopies(titles.size(),"Personal"),active);
    }
    public List<Long> addVoiceBatch(String expectedOwner,List<String> titles,List<Long> times,List<String> notes,String zone,List<String> repeats,List<String> priorities,List<PersonalAlarmMetadata> alarms,List<String> categories,java.util.function.BooleanSupplier active){
        requireVoiceSession(expectedOwner,active);
        if(alarms==null||titles==null||alarms.size()!=titles.size())throw new IllegalArgumentException("Invalid alarm preferences");
        com.pingmee.app.feature.voice.VoiceBatchRules.validateStorage(titles,times,notes,zone,repeats,priorities,categories,System.currentTimeMillis());
        SQLiteDatabase sql=getWritableDatabase();List<Long> ids=new ArrayList<>();
        sql.beginTransaction();
        try{
            java.util.HashSet<String> keys=new java.util.HashSet<>();
            for(Reminder prior:voiceSnapshot(expectedOwner))if(!"done".equals(prior.state()))keys.add(com.pingmee.app.feature.reminder.model.ReminderOrder.key(prior.due(),prior.title(),prior.category));
            for(int i=0;i<titles.size();i++){
                requireVoiceSession(expectedOwner,active);
                long at=times.get(i);
                if(!keys.add(com.pingmee.app.feature.reminder.model.ReminderOrder.key(at,titles.get(i),categories.get(i))))throw new IllegalArgumentException("Duplicate reminder");
                ids.add(addOwned(expectedOwner,titles.get(i).strip(),at,at,repeats.get(i),zone,priorities.get(i),com.pingmee.app.feature.reminder.model.ReminderOrder.category(categories.get(i)),"",0,notes.get(i),alarms.get(i)));
            }
            requireVoiceSession(expectedOwner,active);sql.setTransactionSuccessful();
        }finally{sql.endTransaction();}
        if(!ids.isEmpty())changed();return ids;
    }
    /** Single assistant save uses the same captured owner and atomic duplicate check. */
    public long addAssistantReminder(String expectedOwner,String title,long due,long anchor,String repeat,String zone,String priority,String category,String eventType,int advanceDays,String notes){
        return addAssistantReminder(expectedOwner,title,due,anchor,repeat,zone,priority,category,eventType,advanceDays,notes,()->true);
    }
    public long addAssistantReminder(String expectedOwner,String title,long due,long anchor,String repeat,String zone,String priority,String category,String eventType,int advanceDays,String notes,java.util.function.BooleanSupplier active){
        return addAssistantReminder(expectedOwner,title,due,anchor,repeat,zone,priority,category,eventType,advanceDays,notes,PersonalAlarmMetadata.defaults(),active);
    }
    public long addAssistantReminder(String expectedOwner,String title,long due,long anchor,String repeat,String zone,String priority,String category,String eventType,int advanceDays,String notes,PersonalAlarmMetadata alarm,java.util.function.BooleanSupplier active){
        requireVoiceSession(expectedOwner,active);
        if(title==null||title.isBlank()||due<=System.currentTimeMillis())throw new IllegalArgumentException("Invalid reminder");
        SQLiteDatabase sql=getWritableDatabase();long id;
        sql.beginTransaction();
        try{
            String key=com.pingmee.app.feature.reminder.model.ReminderOrder.key(due,title,category);
            for(Reminder prior:voiceSnapshot(expectedOwner))if(!"done".equals(prior.state())&&key.equals(com.pingmee.app.feature.reminder.model.ReminderOrder.key(prior.due(),prior.title(),prior.category)))throw new IllegalArgumentException("Duplicate reminder");
            requireVoiceSession(expectedOwner,active);
            id=addOwned(expectedOwner,title,due,anchor,repeat,zone,priority,category,eventType,advanceDays,notes,alarm);
            requireVoiceSession(expectedOwner,active);sql.setTransactionSuccessful();
        }finally{sql.endTransaction();}
        changed();return id;
    }
    public boolean deleteVoiceBatch(List<Long> ids){return deleteVoiceBatch(requireOwner(),ids);}
    public boolean deleteVoiceBatch(String expectedOwner,List<Long> ids){return deleteVoiceBatch(expectedOwner,ids,()->true);}
    public boolean deleteVoiceBatch(String expectedOwner,List<Long> ids,java.util.function.BooleanSupplier active){
        if(ids==null||ids.isEmpty())return false;
        requireVoiceSession(expectedOwner,active);
        SQLiteDatabase sql=getWritableDatabase();sql.beginTransaction();
        try{
            for(long id:ids){requireVoiceSession(expectedOwner,active);if(sql.delete("reminders","id=? AND owner=? AND rev=1 AND state='pending'",new String[]{Long.toString(id),expectedOwner})!=1)return false;}
            requireVoiceSession(expectedOwner,active);sql.setTransactionSuccessful();
        }finally{sql.endTransaction();}
        changed();return true;
    }
    public boolean delete(Reminder r) {
        if(!owns(r))return false;
        return boundMutation(r,()->getWritableDatabase().delete("reminders","id=? AND owner=? AND rev=?",new String[]{""+r.id(),r.owner,""+r.rev()})==1);
    }
    private static final String WS08_HISTORY_CREATE="CREATE TABLE IF NOT EXISTS ws08_completion_history (owner TEXT NOT NULL, reminder_id INTEGER NOT NULL, occurrence_due INTEGER NOT NULL, completed_at INTEGER NOT NULL, completion_rev INTEGER NOT NULL, title TEXT NOT NULL, event_type TEXT NOT NULL, zone TEXT NOT NULL, PRIMARY KEY(owner,reminder_id,occurrence_due,completion_rev))";
    private static final String WS08_HISTORY_INDEX="CREATE INDEX IF NOT EXISTS ws08_history_owner_time ON ws08_completion_history(owner,completed_at)";
    private static void ws08HistorySchema(SQLiteDatabase d){d.execSQL(WS08_HISTORY_CREATE);d.execSQL(WS08_HISTORY_INDEX);}
    public static final class Completion {
        public final long id,due,completedAt; public final int revision; public final String title,eventType,zone;
        Completion(Cursor c){id=c.getLong(0);due=c.getLong(1);completedAt=c.getLong(2);revision=c.getInt(3);title=c.getString(4);eventType=c.getString(5);zone=c.getString(6);}
    }
    /** Current owner's real explicit completion receipts; never infer from scheduled dates. */
    public List<Completion> completionHistory(String owner){
        List<Completion> result=new ArrayList<>();if(owner==null||!owner.equals(activeOwner()))return result;
        try(Cursor c=getReadableDatabase().rawQuery("SELECT reminder_id,occurrence_due,completed_at,completion_rev,title,event_type,zone FROM ws08_completion_history WHERE owner=? ORDER BY completed_at DESC LIMIT 1000",new String[]{owner})){
            while(c.moveToNext())result.add(new Completion(c));
        }
        return owner.equals(activeOwner())?result:new ArrayList<>();
    }
    public static String scheduleVersion(List<Reminder> rows){
        List<String> parts=new ArrayList<>();
        for(Reminder r:rows)parts.add(r.id()+"|"+r.rev()+"|"+r.state()+"|"+r.due()+"|"+r.anchor+"|"+r.repeat+"|"+r.zone+"|"+r.advanceDays);
        return SmartPlanner.scheduleVersion(parts);
    }
    /** Match WS01's DB→account lock order; release transaction before backup/widget callbacks. */
    private boolean ws08Atomic(String owner,String binding,java.util.function.BooleanSupplier work){
        if(boundOwner!=null&&!boundOwner.equals(owner))return false;
        // Bound Compose callers pass the captured owner:UUID lease. Legacy alarms and
        // WebView operations pass the raw UUID; the gate verifies both owner and UUID.
        String accountBinding=binding;
        if(boundOwner!=null&&boundBinding.equals(binding)){
            String prefix=boundOwner+":";
            if(!binding.startsWith(prefix))return false;
            accountBinding=binding.substring(prefix.length());
        }
        SQLiteDatabase d=getWritableDatabase();d.beginTransaction();final boolean[] ended={false};
        try{return com.pingmee.app.feature.auth.Ws08SessionGate.run(application,owner,accountBinding,()->{
            try{boolean ok=work.getAsBoolean();if(ok)d.setTransactionSuccessful();return ok;}
            finally{ended[0]=true;d.endTransaction();}
        });}finally{if(!ended[0])d.endTransaction();}
    }
    /** Atomic owner/revision/snapshot compare and set. Backup/widget publication happens after commit. */
    public boolean rescheduleVerified(Reminder r,String owner,String binding,String version,String title,long due,long anchor,String repeat,String zone,String priority,String category,String eventType,int advanceDays,String notes){
        boolean ok=ws08Atomic(owner,binding,()->rescheduleVerifiedLocked(r,owner,version,title,due,anchor,repeat,zone,priority,category,eventType,advanceDays,notes));
        return changed(ok);
    }
    private boolean rescheduleVerifiedLocked(Reminder r,String owner,String version,String title,long due,long anchor,String repeat,String zone,String priority,String category,String eventType,int advanceDays,String notes){
        if(r==null||!owner.equals(r.owner)||!owns(r)||!eventType.isEmpty()||!r.eventType.isEmpty()||"done".equals(r.state()))return false;
        SQLiteDatabase d=getWritableDatabase();
        {
            List<Reminder> current=all();
            if(!owner.equals(activeOwner())||!SmartPlanner.sameSchedule(version,scheduleVersion(current)))return false;
            List<Ws08SchedulePolicy.Row> rows=new ArrayList<>();
            for(Reminder x:current)rows.add(new Ws08SchedulePolicy.Row(x.id(),x.due(),x.anchor,x.repeat,ReminderWireRules.storedZone(x.zone).getId(),x.state(),x.eventType,x.advanceDays));
            if(!Ws08SchedulePolicy.available(r.id(),due,anchor,repeat,zone,rows,System.currentTimeMillis()))return false;
            ContentValues v=new ContentValues();v.put("title",title);v.put("due",due);v.put("anchor",anchor);v.put("repeat_rule",repeat);v.put("zone",zone);v.put("priority",priority);v.put("category",category);v.put("event_type",eventType);v.put("advance_days",advanceDays);v.put("notes",notes);v.put("state","pending");v.put("rev",Math.addExact(r.rev(),1));v.put("alarm_followup_at",0);v.put("snoozed_until",0);
            if(d.update("reminders",v,"id=? AND owner=? AND rev=? AND state=? AND state!='done'",new String[]{""+r.id(),owner,""+r.rev(),r.state()})!=1||!owner.equals(activeOwner()))return false;
            return true;
        }
    }
    /** Only explicit user Done may call this. Automatic alarm advance must NOT write completion history. */
    public boolean completeExplicit(Reminder r,String binding,long next,long now){
        boolean ok=ws08Atomic(r==null?"":r.owner,binding,()->completeExplicitLocked(r,next,now));
        return changed(ok);
    }
    private boolean completeExplicitLocked(Reminder r,long next,long now){
        if(!owns(r)||"done".equals(r.state())||now<=0||(!"Once".equals(r.repeat)&&next<=Math.max(r.due(),now)))return false;
        SQLiteDatabase d=getWritableDatabase();{
            ContentValues v=new ContentValues();v.put("rev",Math.addExact(r.rev(),1));v.put("alarm_followup_at",0);v.put("snoozed_until",0);v.put("state","Once".equals(r.repeat)?"done":"pending");if(!"Once".equals(r.repeat))v.put("due",next);
            if(d.update("reminders",v,"id=? AND owner=? AND rev=? AND state=? AND state!='done'",new String[]{""+r.id(),r.owner,""+r.rev(),r.state()})!=1||!owns(r))return false;
            ContentValues h=new ContentValues();h.put("owner",r.owner);h.put("reminder_id",r.id());h.put("occurrence_due",r.due());h.put("completed_at",now);h.put("completion_rev",r.rev()+1);h.put("title",r.title());h.put("event_type",r.eventType);h.put("zone",r.zone);d.insertOrThrow("ws08_completion_history",null,h);
            if(!owns(r))return false;return true;
        }
    }
    public boolean undoExplicitCompletion(Reminder previous,Reminder current,String binding){
        boolean ok=ws08Atomic(current==null?"":current.owner,binding,()->undoExplicitCompletionLocked(previous,current));
        return changed(ok);
    }
    private boolean undoExplicitCompletionLocked(Reminder previous,Reminder current){
        if(!owns(current)||previous==null||!current.owner.equals(previous.owner)||current.id()!=previous.id())return false;
        SQLiteDatabase d=getWritableDatabase();{
            if(d.delete("ws08_completion_history","owner=? AND reminder_id=? AND occurrence_due=? AND completion_rev=?",new String[]{current.owner,""+current.id(),""+previous.due(),""+current.rev()})!=1)return false;
            ContentValues v=new ContentValues();v.put("due",previous.due());v.put("rev",current.rev()+1);v.put("state",previous.state());v.put("alarm_followup_at",previous.alarm.followupAt());v.put("snoozed_until",previous.alarm.snoozedUntil());
            if(d.update("reminders",v,"id=? AND owner=? AND rev=? AND state=?",new String[]{""+current.id(),current.owner,""+current.rev(),current.state()})!=1||!owns(current))return false;
            return true;
        }
    }
    /** Exact-owner deletion primitive for the coordinated, verified account-deletion transaction only.
     * Caller must have independently authenticated final deletion proof. Never invoke for logout or request receipts.
     */
    static int purgeConfirmedCompletionHistory(SQLiteDatabase d,String confirmedOwner){
        if(!d.inTransaction()||confirmedOwner==null||!java.util.UUID.fromString(confirmedOwner).toString().equals(confirmedOwner))throw new IllegalArgumentException("Verified deletion transaction required");
        return d.delete("ws08_completion_history","owner=?",new String[]{confirmedOwner});
    }
    static final String QUEUE_COUNTS="SELECT count(*),coalesce(sum(CASE WHEN conflict=1 THEN 1 ELSE 0 END),0) FROM personal_reminder_outbox WHERE owner=?";
    public int[] personalQueueCounts(String owner){
        if(owner==null||!owner.equals(requireOwner()))throw new IllegalStateException("Reminder account changed");
        try(Cursor c=getReadableDatabase().rawQuery(QUEUE_COUNTS,new String[]{owner})){
            if(!c.moveToFirst()||!owner.equals(activeOwner()))throw new IllegalStateException("Reminder account changed");
            return new int[]{c.getInt(0),c.getInt(1)};
        }
    }
    public boolean restoreBackupIfEmpty(List<Reminder> rows){
        // Legacy snapshot import is disabled until provenance and V3 conversion are coordinated.
        // Do not recreate cloud identities from an unversioned snapshot.
        return false;
    }
}
