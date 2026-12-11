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
        public final String owner, language, announcementText; public final PersonalAlarmMetadata alarm; public final long id, due, anchor; public final String title, state, repeat, zone, priority, category, eventType, notes; public final int rev, advanceDays;
        public Reminder(long id,String title,long due,int rev,String state,String repeat,long anchor,String zone,String priority,String category,String eventType,int advanceDays,String notes){
            this(id,title,due,rev,state,repeat,anchor,zone,priority,category,eventType,advanceDays,notes,"",PersonalAlarmMetadata.defaults(),"","");
        }
        private Reminder(long id,String title,long due,int rev,String state,String repeat,long anchor,String zone,String priority,String category,String eventType,int advanceDays,String notes,String owner,PersonalAlarmMetadata alarm,String language,String announcementText){
            this.owner=owner;this.alarm=alarm;this.language=language;this.announcementText=announcementText; this.id=id; this.title=title; this.due=due; this.rev=rev; this.state=state; this.repeat=repeat;
            this.anchor=anchor;this.zone=zone;this.priority=priority;this.category=category;this.eventType=eventType;this.advanceDays=advanceDays;this.notes=notes;
        }
        public long id(){return id;} public String title(){return title;} public long due(){return due;} public int rev(){return rev;} public String state(){return state;}
    }
    private final Context application;
    private final String boundOwner,boundBinding;
    public ReminderStore(Context c) { this(c,null,null); }
    public ReminderStore(Context c,String owner,String binding){
        super(c,"remindai.db",null,13);application=c.getApplicationContext();boundOwner=owner;boundBinding=binding;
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
    /** Delete under the normal DB→account lock order after a positive owner-confirmed purge proof. */
    public void purgeInactiveAccount(String account,java.util.function.Consumer<Runnable> accountGuard){
        if(!java.util.UUID.fromString(account).toString().equals(account))throw new IllegalArgumentException("Invalid owner");
        SQLiteDatabase sql=getWritableDatabase();
        sql.beginTransaction();
        final boolean[] ended={false};
        try{
            accountGuard.accept(()->{
                try{
                    if(account.equals(activeOwner()))throw new IllegalStateException("Cannot purge active account");
                    sql.execSQL("DELETE FROM guest_reminder_origin WHERE reminder_id IN (SELECT id FROM reminders WHERE owner=?)",new Object[]{account});
                    // Retain only a de-identified already-imported guest marker to prevent replay across accounts.
                    sql.execSQL("UPDATE guest_reminder_import SET owner='retired' WHERE owner=?",new Object[]{account});
                    for(String table:new String[]{"reminder_note_links","alarm_schedule_receipt",
                        "personal_reminder_outbox","personal_reminder_tombstones","personal_reminder_conflict_archive",
                        "personal_reminder_remote_guard","personal_reminder_archive_recovery","ws08_completion_history","reminders"}){
                        sql.delete(table,"owner=?",new String[]{account});
                    }
                    sql.setTransactionSuccessful();
                }finally{ended[0]=true;sql.endTransaction();}
            });
        }finally{if(!ended[0])sql.endTransaction();}
    }
    private boolean owns(Reminder r){return r!=null&&!r.owner.isEmpty()&&r.owner.equals(activeOwner());}
    private String requireOwner(){String owner=activeOwner();if(owner.isEmpty())throw new IllegalStateException("Reminder account unavailable");return owner;}
    private void changed(){ReminderBackupJob.enqueueChange(application);try{com.pingmee.app.feature.widget.WidgetLifecycle.refreshFromStore(application);}catch(RuntimeException ignored){}}
    private boolean changed(boolean success){if(success)changed();return success;}
    @Override public void onCreate(SQLiteDatabase d) {
        d.execSQL("CREATE TABLE IF NOT EXISTS reminders (id INTEGER PRIMARY KEY AUTOINCREMENT, title TEXT NOT NULL, due INTEGER NOT NULL, rev INTEGER NOT NULL DEFAULT 1, state TEXT NOT NULL DEFAULT 'pending' CHECK(state IN ('pending','notified','missed','done')), repeat_rule TEXT NOT NULL DEFAULT 'Once', anchor INTEGER NOT NULL DEFAULT 0, zone TEXT NOT NULL DEFAULT 'UTC', priority TEXT NOT NULL DEFAULT 'Normal', category TEXT NOT NULL DEFAULT 'Personal', event_type TEXT NOT NULL DEFAULT '', advance_days INTEGER NOT NULL DEFAULT 0, notes TEXT NOT NULL DEFAULT '')");
        PersonalReminderSchema.migrate(d);
        ws08HistorySchema(d);
        PersonalReminderSchema.migrateArchive(d);
        PersonalReminderSchema.migrateAlarmReceipts(d);
        PersonalReminderSchema.migrateVoice(d);
        PersonalReminderSchema.migrateGuestSpeak(d);
        ReminderNoteLinks.migrate(d);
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
        if(a<10)PersonalReminderSchema.migrateAlarmReceipts(d);
        if(a<11)PersonalReminderSchema.migrateVoice(d);
        if(a<12)PersonalReminderSchema.migrateGuestSpeak(d);
        if(a<13)ReminderNoteLinks.migrate(d);
    }
    public record AlarmScheduleReceipt(String owner, int revision, long occurrenceDue, String mode) {}
    public AlarmScheduleReceipt alarmScheduleReceipt(Reminder r) {
        if(!owns(r))return null;
        try(Cursor c=getReadableDatabase().rawQuery(
            "SELECT owner,revision,occurrence_due,mode FROM alarm_schedule_receipt WHERE reminder_id=? AND owner=? AND confirmed=1",
            new String[]{Long.toString(r.id()),r.owner})){
            return c.moveToFirst()?new AlarmScheduleReceipt(c.getString(0),c.getInt(1),c.getLong(2),c.getString(3)):null;
        }
    }
    /** Only record a successful OS registration if the committed source occurrence is still current. */
    public boolean confirmAlarmSchedule(Reminder r,long occurrenceDue,String mode){
        return writeAlarmSchedule(r,occurrenceDue,mode,true);
    }
    public boolean beginAlarmSchedule(Reminder r,long occurrenceDue){
        return writeAlarmSchedule(r,occurrenceDue,"pending",false);
    }
    private boolean writeAlarmSchedule(Reminder r,long occurrenceDue,String mode,boolean confirmed){
        if(!owns(r))return false;
        SQLiteDatabase sql=getWritableDatabase();
        sql.beginTransaction();
        try{
            if(!owns(r))return false;
            try(Cursor c=sql.rawQuery("SELECT 1 FROM reminders WHERE id=? AND owner=? AND rev=? AND due=? AND state=? AND state IN ('pending','notified')",
                new String[]{Long.toString(r.id()),r.owner,Integer.toString(r.rev()),Long.toString(r.due()),r.state()})){
                if(!c.moveToFirst())return false;
            }
            ContentValues v=new ContentValues();v.put("reminder_id",r.id());v.put("owner",r.owner);v.put("revision",r.rev());
            v.put("occurrence_due",occurrenceDue);v.put("mode",mode);v.put("confirmed",confirmed?1:0);
            if(sql.insertWithOnConflict("alarm_schedule_receipt",null,v,SQLiteDatabase.CONFLICT_REPLACE)<0)return false;
            sql.setTransactionSuccessful();return true;
        }finally{sql.endTransaction();}
    }
    public void invalidateAlarmSchedule(long id) {
        getWritableDatabase().execSQL("UPDATE alarm_schedule_receipt SET confirmed=0 WHERE reminder_id=?",new Object[]{id});
    }
    public void invalidateAllAlarmSchedules(){
        getWritableDatabase().execSQL("UPDATE alarm_schedule_receipt SET confirmed=0 WHERE confirmed=1");
    }
    public void forgetAlarmSchedule(long id){
        getWritableDatabase().delete("alarm_schedule_receipt","reminder_id=?",new String[]{Long.toString(id)});
    }
    // Local OS cleanup needs only opaque IDs, not other accounts' reminder contents.
    public java.util.Set<Long> knownAlarmScheduleIds(){
        java.util.Set<Long> ids=new java.util.HashSet<>();
        try(Cursor c=getReadableDatabase().rawQuery("SELECT reminder_id FROM alarm_schedule_receipt UNION SELECT id FROM reminders WHERE alarm_followup_at>0",null)){
            while(c.moveToNext())ids.add(c.getLong(0));
        }
        return ids;
    }
    private static Reminder from(Cursor c) {
        return new Reminder(c.getLong(0),c.getString(1),c.getLong(2),c.getInt(3),c.getString(4),c.getString(5),c.getLong(6),c.getString(7),c.getString(8),c.getString(9),c.getString(10),c.getInt(11),c.getString(12),c.getString(13),new PersonalAlarmMetadata(c.getInt(14)!=0,c.getInt(15)!=0,c.getInt(16)!=0,c.getInt(17)!=0,c.getLong(18),c.getLong(19)),c.getString(20),c.getString(21));
    }
    public List<Reminder> all() {
        String owner=activeOwner();
        if(owner.isEmpty())return new ArrayList<>();
        try(Cursor c=getReadableDatabase().rawQuery("SELECT id,title,due,rev,state,repeat_rule,anchor,zone,priority,category,event_type,advance_days,notes,owner,alarm_mode,alarm_voice,alarm_spoken_type,alarm_full_screen,alarm_followup_at,snoozed_until,language,announcement_text FROM reminders WHERE owner=? ORDER BY state='done',due,id",new String[]{owner})){
            List<Reminder> r=new ArrayList<>();
            while(c.moveToNext()) r.add(from(c));
            if(!owner.equals(activeOwner()))return new ArrayList<>();
            return r;
        }
    }
    public Reminder get(long id) {
        String owner=activeOwner();
        if(owner.isEmpty())return null;
        try(Cursor c=getReadableDatabase().rawQuery("SELECT id,title,due,rev,state,repeat_rule,anchor,zone,priority,category,event_type,advance_days,notes,owner,alarm_mode,alarm_voice,alarm_spoken_type,alarm_full_screen,alarm_followup_at,snoozed_until,language,announcement_text FROM reminders WHERE id=? AND owner=?",new String[]{""+id,owner})){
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
    public static final int GUEST_ACTIVE_LIMIT = 5;
    public static final class GuestLimitReached extends IllegalStateException {
        public GuestLimitReached(){super("Guest active reminder limit");}
    }
    private static boolean guestHasRoom(SQLiteDatabase db,String owner){
        if(!"guest".equals(owner))return true;
        try(Cursor c=db.rawQuery("SELECT COUNT(*) FROM reminders WHERE owner=? AND state!='done'",new String[]{owner})){
            return c.moveToFirst()&&c.getInt(0)<GUEST_ACTIVE_LIMIT;
        }
    }
    private static boolean mayRestoreState(SQLiteDatabase db,Reminder current,String next){
        return !"done".equals(current.state())||"done".equals(next)||guestHasRoom(db,current.owner);
    }
    private long addOwned(String owner,String title,long due,long anchor,String repeat,String zone,String priority,String category,String eventType,int advanceDays,String notes){
        return addOwned(owner,title,due,anchor,repeat,zone,priority,category,eventType,advanceDays,notes,PersonalAlarmMetadata.defaults());
    }
    private long addOwned(String owner,String title,long due,long anchor,String repeat,String zone,String priority,String category,String eventType,int advanceDays,String notes,PersonalAlarmMetadata alarm){
        return addOwned(owner,title,due,anchor,repeat,zone,priority,category,eventType,advanceDays,notes,alarm,ReminderWireRules.Announcement.empty());
    }
    private long addOwned(String owner,String title,long due,long anchor,String repeat,String zone,String priority,String category,String eventType,int advanceDays,String notes,PersonalAlarmMetadata alarm,ReminderWireRules.Announcement spoken){
        return addOwned(owner,title,due,anchor,repeat,zone,priority,category,eventType,advanceDays,notes,alarm,spoken,false);
    }
    private long addOwned(String owner,String title,long due,long anchor,String repeat,String zone,String priority,String category,String eventType,int advanceDays,String notes,PersonalAlarmMetadata alarm,ReminderWireRules.Announcement spoken,boolean guestSpeak){
        if(!owner.equals(requireOwner()))throw new IllegalStateException("Reminder account changed");
        String guestScope="guest".equals(owner)?currentGuestScope():"";
        if(guestSpeak&&(guestScope.isEmpty()||!getWritableDatabase().inTransaction()))
            throw new IllegalStateException("Guest Speak must commit under its device ledger");
        if(alarm==null||!alarm.valid("pending",eventType,due))throw new IllegalArgumentException("Invalid alarm preference");
        ContentValues v=new ContentValues(); v.put("owner",owner);v.put("cloud_id",java.util.UUID.randomUUID().toString());v.put("category",category);v.put("event_type",eventType);v.put("advance_days",advanceDays);v.put("notes",notes);v.put("title",title); v.put("due",due);v.put("anchor",anchor);v.put("repeat_rule",repeat);v.put("zone",zone);v.put("priority",priority);
        v.put("alarm_mode",alarm.alarm()?1:0);v.put("alarm_voice",alarm.voice()?1:0);v.put("alarm_spoken_type",alarm.spokenType()?1:0);v.put("alarm_full_screen",alarm.fullScreen()?1:0);v.put("alarm_followup_at",alarm.followupAt());v.put("snoozed_until",alarm.snoozedUntil());
        putAnnouncement(v,spoken);
        SQLiteDatabase d=getWritableDatabase();
        if(!guestSpeak&&!guestHasRoom(d,owner))throw new GuestLimitReached();
        long id=d.insertOrThrow("reminders",null,v);
        if(!guestScope.isEmpty()){
            ContentValues origin=new ContentValues();origin.put("reminder_id",id);origin.put("guest_scope",guestScope);
            d.insertOrThrow("guest_reminder_origin",null,origin);
        }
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
        return editWithSpeech(r,title,due,anchor,repeat,zone,priority,category,eventType,advanceDays,notes,null);
    }
    public boolean editWithSpeech(Reminder r,String title,long due,long anchor,String repeat,String zone,String priority,String category,String eventType,int advanceDays,String notes,ReminderWireRules.Announcement spoken) {
        if(!owns(r))return false;
        ContentValues v=editValues(r,title,due,anchor,repeat,zone,priority,category,eventType,advanceDays,notes);
        if(spoken!=null)putAnnouncement(v,spoken);
        if(!eventType.isEmpty()){v.put("alarm_mode",0);v.put("alarm_voice",0);v.put("alarm_spoken_type",0);}
        return boundMutation(r,()->mayRestoreState(getWritableDatabase(),r,"pending")&&getWritableDatabase().update("reminders",v,"id=? AND owner=? AND rev=? AND state=?",new String[]{""+r.id(),r.owner,""+r.rev(),r.state()})==1);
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
    static void putAnnouncement(ContentValues v,ReminderWireRules.Announcement spoken){
        v.put("language",spoken.language());
        v.put("announcement_text",spoken.text());
    }
    private static ContentValues editValues(Reminder r,String title,long due,long anchor,String repeat,String zone,String priority,String category,String eventType,int advanceDays,String notes){
        ContentValues v=new ContentValues();v.put("title",title);v.put("due",due);v.put("anchor",anchor);v.put("zone",zone);
        v.put("rev",Math.addExact(r.rev(),1));v.put("state","pending");v.put("alarm_followup_at",0);v.put("snoozed_until",0);v.put("repeat_rule",repeat);v.put("priority",priority);
        v.put("category",category);v.put("event_type",eventType);v.put("advance_days",advanceDays);v.put("notes",notes);
        if(!r.title.equals(title)||!eventType.isEmpty())putAnnouncement(v,ReminderWireRules.Announcement.empty());
        return v;
    }
    private boolean boundMutation(Reminder r,java.util.function.BooleanSupplier work){
        if(boundOwner==null&&!"guest".equals(r.owner))return changed(work.getAsBoolean());
        SQLiteDatabase sql=getWritableDatabase();sql.beginTransaction();boolean success=false;
        try{if(!owns(r)||!work.getAsBoolean()||!owns(r))return false;sql.setTransactionSuccessful();success=true;}finally{sql.endTransaction();}
        return changed(success);
    }
    public boolean restoreCompletion(Reminder previous,Reminder current) {
        if(!owns(current)||previous==null||!current.owner.equals(previous.owner)||current.id()!=previous.id())return false;
        ContentValues v=new ContentValues();v.put("due",previous.due());v.put("rev",current.rev()+1);v.put("state",previous.state());v.put("alarm_followup_at",previous.alarm.followupAt());v.put("snoozed_until",previous.alarm.snoozedUntil());
        putAnnouncement(v,new ReminderWireRules.Announcement(previous.language,previous.announcementText));
        return boundMutation(current,()->mayRestoreState(getWritableDatabase(),current,previous.state())&&getWritableDatabase().update("reminders",v,"id=? AND owner=? AND rev=? AND state=?",new String[]{""+current.id(),current.owner,""+current.rev(),current.state()})==1);
    }
    public boolean transition(Reminder r,String to) {
        if(!owns(r))return false;
        ContentValues v=new ContentValues();v.put("state",to);v.put("alarm_followup_at",0);v.put("snoozed_until",0);
        return boundMutation(r,()->mayRestoreState(getWritableDatabase(),r,to)&&getWritableDatabase().update("reminders",v,"id=? AND owner=? AND rev=? AND state=?",new String[]{""+r.id(),r.owner,""+r.rev(),r.state()})==1);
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
        try(Cursor c=getReadableDatabase().rawQuery("SELECT id,title,due,rev,state,repeat_rule,anchor,zone,priority,category,event_type,advance_days,notes,owner,alarm_mode,alarm_voice,alarm_spoken_type,alarm_full_screen,alarm_followup_at,snoozed_until,language,announcement_text FROM reminders WHERE owner=? ORDER BY state='done',due,id",new String[]{expectedOwner})){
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
        return addVoiceBatch(expectedOwner,titles,times,notes,zone,repeats,priorities,alarms,categories,
            java.util.Collections.nCopies(titles.size(),ReminderWireRules.Announcement.empty()),active);
    }
    public List<Long> addVoiceBatch(String expectedOwner,List<String> titles,List<Long> times,List<String> notes,String zone,List<String> repeats,List<String> priorities,List<PersonalAlarmMetadata> alarms,List<String> categories,List<ReminderWireRules.Announcement> speech,java.util.function.BooleanSupplier active){
        requireVoiceSession(expectedOwner,active);
        if(alarms==null||titles==null||alarms.size()!=titles.size()||speech==null||speech.size()!=titles.size())throw new IllegalArgumentException("Invalid alarm preferences");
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
                ids.add(addOwned(expectedOwner,titles.get(i).strip(),at,at,repeats.get(i),zone,priorities.get(i),com.pingmee.app.feature.reminder.model.ReminderOrder.category(categories.get(i)),"",0,notes.get(i),alarms.get(i),speech.get(i)));
            }
            requireVoiceSession(expectedOwner,active);sql.setTransactionSuccessful();
        }finally{sql.endTransaction();}
        if(!ids.isEmpty())changed();return ids;
    }
    private static final int GUEST_SPEAK_LIMIT=5;
    public record GuestCommit(List<Long> ids,int blocked) {}
    public record GuestSettlement(String operationId,int requested,int committed) {}
    private record GuestOperation(int requested,int committed,List<Long> ids,int blocked,String scope) {}

    private String currentGuestScope(){
        AuthGateway auth=new AuthGateway(application);
        try{
            if(!"guest".equals(auth.utilityOwner()))return "";
            String lease=auth.utilitySessionLeaseV3();
            return auth.localActionCurrent("guest",lease)&&(boundBinding==null||boundBinding.equals(lease))?lease:"";
        }finally{auth.close();}
    }
    private String requireGuest(){
        if(!"guest".equals(requireOwner()))throw new IllegalStateException("Guest session changed");
        String scope=currentGuestScope();
        if(scope.isEmpty())throw new IllegalStateException("Guest session changed");
        return scope;
    }
    private void requireSameGuest(String scope){
        if(!scope.equals(requireGuest()))throw new IllegalStateException("Guest session changed");
    }
    private static void operationId(String value){
        if(value==null||!value.matches("[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}"))
            throw new IllegalArgumentException("Invalid operation id");
    }
    private static int remainingGuestSaves(SQLiteDatabase db){
        try(Cursor c=db.rawQuery("SELECT COALESCE(SUM(committed),0) FROM guest_speak_operations WHERE committed>0",null)){
            return c.moveToFirst()?(int)Math.max(0,GUEST_SPEAK_LIMIT-c.getLong(0)):0;
        }
    }
    public int guestSpeakRemaining(){
        String scope=requireGuest();
        int remaining=remainingGuestSaves(getReadableDatabase());
        requireSameGuest(scope);
        return remaining;
    }
    private static GuestOperation guestOperation(SQLiteDatabase db,String op){
        try(Cursor c=db.rawQuery("SELECT requested,committed,reminder_ids,blocked,guest_scope FROM guest_speak_operations WHERE operation_id=?",new String[]{op})){
            if(!c.moveToFirst())return null;
            List<Long> ids=new ArrayList<>();
            String raw=c.getString(2);
            if(!raw.isEmpty())for(String id:raw.split(","))ids.add(Long.valueOf(id));
            return new GuestOperation(c.getInt(0),c.getInt(1),List.copyOf(ids),c.getInt(3),c.getString(4));
        }
    }
    /** Create the recovery record before a network reservation; nothing is consumed yet. */
    public void beginGuestSpeakOperation(String op,int requested){
        operationId(op);
        if(requested<1||requested>6)throw new IllegalArgumentException("Invalid guest slot count");
        String scope=requireGuest();
        SQLiteDatabase db=getWritableDatabase();
        db.beginTransaction();
        try{
            ContentValues v=new ContentValues();v.put("operation_id",op);v.put("requested",requested);v.put("guest_scope",scope);
            db.insertWithOnConflict("guest_speak_operations",null,v,SQLiteDatabase.CONFLICT_IGNORE);
            var row=guestOperation(db,op);
            if(row==null||row.requested()!=requested||!scope.equals(row.scope()))throw new IllegalStateException("Guest operation mismatch");
            requireSameGuest(scope);
            db.setTransactionSuccessful();
        }finally{db.endTransaction();}
    }
    public List<GuestSettlement> guestSpeakSettlements(){
        String scope=requireGuest();
        List<GuestSettlement> result=new ArrayList<>();
        try(Cursor c=getReadableDatabase().rawQuery("SELECT operation_id,requested,committed FROM guest_speak_operations WHERE acknowledged=0 ORDER BY rowid",null)){
            while(c.moveToNext())result.add(new GuestSettlement(c.getString(0),c.getInt(1),c.getInt(2)));
        }
        requireSameGuest(scope);
        return List.copyOf(result);
    }
    public void abandonGuestSpeakOperation(String op){
        updateGuestSettlement(op,true);
    }
    public void acknowledgeGuestSpeakSettlement(String op){
        updateGuestSettlement(op,false);
    }
    private void updateGuestSettlement(String op,boolean abandon){
        operationId(op);
        String scope=requireGuest();
        SQLiteDatabase db=getWritableDatabase();
        db.beginTransaction();
        try{
            ContentValues v=new ContentValues();
            v.put(abandon?"committed":"acknowledged",abandon?0:1);
            db.update("guest_speak_operations",v,"operation_id=? AND "+(abandon?"committed=-1":"committed>=0"),new String[]{op});
            requireSameGuest(scope);
            db.setTransactionSuccessful();
        }finally{db.endTransaction();}
    }
    /** Local reminder writes and the immutable receipt share one transaction. */
    public GuestCommit addGuestSpeakBatch(String op,int granted,List<com.pingmee.app.feature.voice.StructuredVoicePlan.Task> tasks,
                                          List<PersonalAlarmMetadata> alarms,java.util.function.BooleanSupplier active){
        operationId(op);
        if(granted<0||granted>GUEST_SPEAK_LIMIT||tasks==null||tasks.isEmpty()||tasks.size()>6||alarms==null||alarms.size()!=tasks.size())
            throw new IllegalArgumentException("Invalid guest Speak batch");
        final String scope=requireGuest();
        requireVoiceSession("guest",active);
        SQLiteDatabase db=getWritableDatabase();
        List<Long> ids=new ArrayList<>();
        int blocked=0;
        db.beginTransaction();
        try{
            var opRow=guestOperation(db,op);
            if(opRow==null||!scope.equals(opRow.scope())||granted>opRow.requested()||opRow.requested()>tasks.size())throw new IllegalStateException("Guest operation mismatch");
            if(opRow.committed()>=0)return new GuestCommit(opRow.ids(),opRow.blocked());
            String zone=tasks.get(0).zone().getId();
            java.time.Instant now=java.time.Instant.now();
            for(int i=0;i<tasks.size();i++){
                var t=tasks.get(i);
                if(t==null||!zone.equals(t.zone().getId())||t.title()==null||t.title().isBlank()||t.title().length()>120||
                    t.notes()==null||t.notes().length()>1000||!ReminderWireRules.isPriority(t.priority())||
                    !List.of("Once","Daily","Weekly","Monthly","Yearly").contains(t.repeat())||
                    !com.pingmee.app.feature.reminder.model.ReminderOrder.category(t.category()).equals(t.category())||
                    t.due()!=com.pingmee.app.feature.voice.StructuredVoicePlan.resolve(t.date(),t.time(),t.zone(),now)||
                    alarms.get(i)==null||!alarms.get(i).valid("pending","",t.due()))
                    throw new IllegalArgumentException("Invalid guest Speak reminder");
                guestAnnouncement(t);
            }
            var keys=new java.util.HashSet<String>();
            for(Reminder r:voiceSnapshot("guest"))if(!"done".equals(r.state()))keys.add(guestDuplicateKey(r.due(),r.title(),r.category));
            String salt;
            try(Cursor c=db.rawQuery("SELECT salt FROM guest_speak_salt WHERE id=1",null)){
                if(!c.moveToFirst())throw new IllegalStateException("Missing guest history salt");
                salt=c.getString(0);
            }
            List<String> requestedKeys=new ArrayList<>(), digests=new ArrayList<>();
            for(var task:tasks){
                String key=guestDuplicateKey(task.due(),task.title(),task.category());
                String digest=GuestSpeakPolicy.digest(salt,key);
                requestedKeys.add(key);digests.add(digest);
                try(Cursor c=db.rawQuery("SELECT 1 FROM guest_speak_dedup WHERE digest=?",new String[]{digest})){
                    if(c.moveToFirst())keys.add(key);
                }
            }
            var selection=GuestSpeakPolicy.select(requestedKeys,keys,granted,remainingGuestSaves(db));
            blocked=selection.blocked();
            for(int i:selection.accepted()){
                requireVoiceSession("guest",active);
                requireSameGuest(scope);
                var t=tasks.get(i);
                var voice=guestAnnouncement(t);
                ids.add(addOwned("guest",t.title().strip(),t.due(),t.due(),t.repeat(),zone,t.priority(),
                    com.pingmee.app.feature.reminder.model.ReminderOrder.category(t.category()),"",0,t.notes(),alarms.get(i),voice,true));
                ContentValues seen=new ContentValues();seen.put("digest",digests.get(i));
                db.insertOrThrow("guest_speak_dedup",null,seen);
            }
            ContentValues v=new ContentValues();v.put("committed",ids.size());v.put("blocked",blocked);
            v.put("reminder_ids",ids.stream().map(String::valueOf).collect(java.util.stream.Collectors.joining(",")));
            if(db.update("guest_speak_operations",v,"operation_id=? AND committed=-1",new String[]{op})!=1)
                throw new IllegalStateException("Guest operation changed");
            requireVoiceSession("guest",active);
            requireSameGuest(scope);
            db.setTransactionSuccessful();
        }finally{db.endTransaction();}
        if(!ids.isEmpty())changed();
        return new GuestCommit(List.copyOf(ids),blocked);
    }
    private static ReminderWireRules.Announcement guestAnnouncement(com.pingmee.app.feature.voice.StructuredVoicePlan.Task task){
        return task.announcementText()==null||task.announcementText().isEmpty()?ReminderWireRules.Announcement.empty()
            :new ReminderWireRules.Announcement(task.language(),task.announcementText());
    }
    private static String guestDuplicateKey(long due,String title,String category){
        return com.pingmee.app.feature.reminder.model.ReminderOrder.key(due,title,category);
    }

    /** The scope can only be captured while guest. The first verified destination pins the ticket. */
    public static final class GuestImportTicket {
        private final String sourceScope;
        private final long capturedAt=android.os.SystemClock.elapsedRealtime();
        private String destination, destinationLease;
        private GuestImportTicket(String sourceScope){this.sourceScope=sourceScope;}
        private synchronized void pin(String owner,String lease){
            if(android.os.SystemClock.elapsedRealtime()-capturedAt>600_000L)throw new IllegalStateException("Guest import expired");
            if(destination==null){destination=owner;destinationLease=lease;}
            else if(!destination.equals(owner)||!destinationLease.equals(lease))throw new IllegalStateException("Guest import session changed");
        }
    }
    public GuestImportTicket captureGuestImport(){return new GuestImportTicket(requireGuest());}
    private String requireImportOwner(GuestImportTicket ticket){
        if(ticket==null||boundOwner==null||boundBinding==null||"guest".equals(boundOwner)||!boundOwner.equals(requireOwner()))
            throw new IllegalStateException("Verified account required to import reminders");
        AuthGateway auth=new AuthGateway(application);
        try{
            if(!auth.status().optBoolean("signedIn")||!boundOwner.equals(auth.familyOwner())||!auth.localActionCurrent(boundOwner,boundBinding))
                throw new IllegalStateException("Guest import session changed");
            ticket.pin(boundOwner,boundBinding);
            return boundOwner;
        }finally{auth.close();}
    }
    private static final String GUEST_IMPORT_CANDIDATES=
        "SELECT r.id,r.title,r.due,r.rev,r.state,r.repeat_rule,r.anchor,r.zone,r.priority,r.category,r.event_type,r.advance_days,r.notes,r.owner,r.alarm_mode,r.alarm_voice,r.alarm_spoken_type,r.alarm_full_screen,r.alarm_followup_at,r.snoozed_until,r.language,r.announcement_text "+
        "FROM reminders r JOIN guest_reminder_origin g ON r.id=g.reminder_id "+
        "WHERE r.owner='guest' AND g.guest_scope=? AND r.state='pending' AND r.due>? "+
        "AND NOT EXISTS(SELECT 1 FROM guest_reminder_import i WHERE i.source_id=r.id) ";
    public List<Reminder> guestImportCandidates(GuestImportTicket ticket){
        requireImportOwner(ticket);
        List<Reminder> rows=new ArrayList<>();
        try(Cursor c=getReadableDatabase().rawQuery(GUEST_IMPORT_CANDIDATES+"ORDER BY r.due,r.id",
            new String[]{ticket.sourceScope,Long.toString(System.currentTimeMillis())})){
            while(c.moveToNext())rows.add(from(c));
        }
        requireImportOwner(ticket);
        return List.copyOf(rows);
    }
    public List<Long> importGuestReminders(GuestImportTicket ticket,List<Long> selectedIds){
        String owner=requireImportOwner(ticket);
        if(selectedIds==null||selectedIds.size()>50||selectedIds.stream().anyMatch(id->id==null||id<=0))
            throw new IllegalArgumentException("Invalid guest import selection");
        long now=System.currentTimeMillis();
        SQLiteDatabase db=getWritableDatabase();
        List<Long> copies=new ArrayList<>();
        db.beginTransaction();
        try{
            var keys=new java.util.HashSet<String>();
            for(Reminder r:voiceSnapshot(owner))if(!"done".equals(r.state()))keys.add(guestDuplicateKey(r.due(),r.title(),r.category)+"|"+r.eventType);
            for(long source:new java.util.LinkedHashSet<>(selectedIds)){
                requireImportOwner(ticket);
                Reminder r;
                try(Cursor c=db.rawQuery(GUEST_IMPORT_CANDIDATES+"AND r.id=?",
                    new String[]{ticket.sourceScope,Long.toString(now),Long.toString(source)})){
                    if(!c.moveToFirst())continue;
                    r=from(c);
                }
                if(!keys.add(guestDuplicateKey(r.due(),r.title(),r.category)+"|"+r.eventType))continue;
                long copy=addOwned(owner,r.title(),r.due(),r.anchor,r.repeat,r.zone,r.priority,r.category,r.eventType,
                    r.advanceDays,r.notes,r.alarm.clearTransient(),new ReminderWireRules.Announcement(r.language,r.announcementText));
                ContentValues receipt=new ContentValues();receipt.put("source_id",source);receipt.put("owner",owner);receipt.put("destination_id",copy);
                db.insertOrThrow("guest_reminder_import",null,receipt);
                copies.add(copy);
            }
            requireImportOwner(ticket);
            db.setTransactionSuccessful();
        }finally{db.endTransaction();}
        if(!copies.isEmpty())changed();
        return List.copyOf(copies);
    }

    /** Single assistant save uses the same captured owner and atomic duplicate check. */
    public long addAssistantReminder(String expectedOwner,String title,long due,long anchor,String repeat,String zone,String priority,String category,String eventType,int advanceDays,String notes){
        return addAssistantReminder(expectedOwner,title,due,anchor,repeat,zone,priority,category,eventType,advanceDays,notes,()->true);
    }
    public long addAssistantReminder(String expectedOwner,String title,long due,long anchor,String repeat,String zone,String priority,String category,String eventType,int advanceDays,String notes,java.util.function.BooleanSupplier active){
        return addAssistantReminder(expectedOwner,title,due,anchor,repeat,zone,priority,category,eventType,advanceDays,notes,PersonalAlarmMetadata.defaults(),active);
    }
    public long addAssistantReminder(String expectedOwner,String title,long due,long anchor,String repeat,String zone,String priority,String category,String eventType,int advanceDays,String notes,PersonalAlarmMetadata alarm,java.util.function.BooleanSupplier active){
        return addAssistantReminder(expectedOwner,title,due,anchor,repeat,zone,priority,category,eventType,advanceDays,notes,alarm,ReminderWireRules.Announcement.empty(),active);
    }
    public long addAssistantReminder(String expectedOwner,String title,long due,long anchor,String repeat,String zone,String priority,String category,String eventType,int advanceDays,String notes,PersonalAlarmMetadata alarm,ReminderWireRules.Announcement spoken,java.util.function.BooleanSupplier active){
        requireVoiceSession(expectedOwner,active);
        if(title==null||title.isBlank()||due<=System.currentTimeMillis())throw new IllegalArgumentException("Invalid reminder");
        SQLiteDatabase sql=getWritableDatabase();long id;
        sql.beginTransaction();
        try{
            String key=com.pingmee.app.feature.reminder.model.ReminderOrder.key(due,title,category);
            for(Reminder prior:voiceSnapshot(expectedOwner))if(!"done".equals(prior.state())&&key.equals(com.pingmee.app.feature.reminder.model.ReminderOrder.key(prior.due(),prior.title(),prior.category)))throw new IllegalArgumentException("Duplicate reminder");
            requireVoiceSession(expectedOwner,active);
            id=addOwned(expectedOwner,title,due,anchor,repeat,zone,priority,category,eventType,advanceDays,notes,alarm,spoken);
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
            if(!mayRestoreState(d,current,previous.state()))return false;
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
