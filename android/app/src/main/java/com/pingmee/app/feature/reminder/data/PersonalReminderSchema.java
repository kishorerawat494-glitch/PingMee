package com.pingmee.app.feature.reminder.data;

import android.database.sqlite.SQLiteDatabase;
import android.database.Cursor;

/** WS01 candidate. Version 8 is additive; old rows remain quarantined with their IDs intact. */
final class PersonalReminderSchema {
    private PersonalReminderSchema() {}
    static final String[] MIGRATION = {
        "ALTER TABLE reminders ADD COLUMN owner TEXT NOT NULL DEFAULT 'legacy-unidentified'",
        "ALTER TABLE reminders ADD COLUMN cloud_id TEXT",
        "ALTER TABLE reminders ADD COLUMN cloud_revision INTEGER NOT NULL DEFAULT 0 CHECK(cloud_revision>=0)",
        "ALTER TABLE reminders ADD COLUMN alarm_mode INTEGER NOT NULL DEFAULT 0 CHECK(alarm_mode IN (0,1))",
        "ALTER TABLE reminders ADD COLUMN alarm_voice INTEGER NOT NULL DEFAULT 0 CHECK(alarm_voice IN (0,1))",
        "ALTER TABLE reminders ADD COLUMN alarm_spoken_type INTEGER NOT NULL DEFAULT 0 CHECK(alarm_spoken_type IN (0,1))",
        "ALTER TABLE reminders ADD COLUMN alarm_full_screen INTEGER NOT NULL DEFAULT 1 CHECK(alarm_full_screen IN (0,1))",
        "ALTER TABLE reminders ADD COLUMN alarm_followup_at INTEGER NOT NULL DEFAULT 0 CHECK(alarm_followup_at >=0 AND alarm_followup_at<=253402300799999)",
        "ALTER TABLE reminders ADD COLUMN snoozed_until INTEGER NOT NULL DEFAULT 0 CHECK(snoozed_until >=0 AND snoozed_until<=253402300799999)",
        "CREATE INDEX reminders_owner_due ON reminders(owner,due,id)",
        "CREATE UNIQUE INDEX reminders_cloud_id ON reminders(owner,cloud_id)",
        "CREATE TABLE personal_reminder_outbox (seq INTEGER PRIMARY KEY AUTOINCREMENT,owner TEXT NOT NULL,cloud_id TEXT NOT NULL,mutation_id TEXT NOT NULL UNIQUE,operation TEXT NOT NULL CHECK(operation IN ('save','delete')),base_revision INTEGER NOT NULL CHECK(base_revision>=0),title TEXT NOT NULL,due INTEGER NOT NULL,rev INTEGER NOT NULL,state TEXT NOT NULL,repeat_rule TEXT NOT NULL,anchor INTEGER NOT NULL,zone TEXT NOT NULL,priority TEXT NOT NULL,category TEXT NOT NULL,event_type TEXT NOT NULL,advance_days INTEGER NOT NULL,notes TEXT NOT NULL,alarm_mode INTEGER NOT NULL DEFAULT 0,alarm_voice INTEGER NOT NULL DEFAULT 0,alarm_spoken_type INTEGER NOT NULL DEFAULT 0,alarm_full_screen INTEGER NOT NULL DEFAULT 1,alarm_followup_at INTEGER NOT NULL DEFAULT 0,snoozed_until INTEGER NOT NULL DEFAULT 0,attempts INTEGER NOT NULL DEFAULT 0,retry_after INTEGER NOT NULL DEFAULT 0,conflict INTEGER NOT NULL DEFAULT 0)",
        "CREATE INDEX personal_reminder_outbox_order ON personal_reminder_outbox(owner,cloud_id,seq)",
        "CREATE TABLE personal_reminder_tombstones (owner TEXT NOT NULL,cloud_id TEXT NOT NULL,cloud_revision INTEGER NOT NULL DEFAULT 0,PRIMARY KEY(owner,cloud_id))",
        "CREATE TABLE personal_reminder_conflict_archive AS SELECT q.*,CAST(NULL AS TEXT) AS resolution_id,CAST(NULL AS INTEGER) AS resolved_at FROM personal_reminder_outbox q WHERE 0",
        "CREATE UNIQUE INDEX personal_reminder_conflict_archive_mutation ON personal_reminder_conflict_archive(mutation_id)",
        "CREATE TABLE personal_reminder_remote_guard (owner TEXT NOT NULL,cloud_id TEXT NOT NULL,PRIMARY KEY(owner,cloud_id))",
        "CREATE TRIGGER reminder_owner_immutable BEFORE UPDATE OF owner,cloud_id ON reminders WHEN NEW.owner IS NOT OLD.owner OR NEW.cloud_id IS NOT OLD.cloud_id BEGIN SELECT RAISE(ABORT,'Reminder identity is immutable'); END",
        "CREATE TRIGGER reminder_outbox_insert AFTER INSERT ON reminders WHEN NEW.owner NOT IN ('guest','legacy-unidentified') AND NEW.cloud_id IS NOT NULL AND NOT EXISTS(SELECT 1 FROM personal_reminder_remote_guard g WHERE g.owner=NEW.owner AND g.cloud_id=NEW.cloud_id) BEGIN INSERT INTO personal_reminder_outbox(owner,cloud_id,mutation_id,operation,base_revision,title,due,rev,state,repeat_rule,anchor,zone,priority,category,event_type,advance_days,notes,alarm_mode,alarm_voice,alarm_spoken_type,alarm_full_screen,alarm_followup_at,snoozed_until) VALUES(NEW.owner,NEW.cloud_id,lower(hex(randomblob(4))||'-'||hex(randomblob(2))||'-4'||substr(hex(randomblob(2)),2)||'-'||substr('89ab',1+(random() & 3),1)||substr(hex(randomblob(2)),2)||'-'||hex(randomblob(6))),'save',NEW.cloud_revision,NEW.title,NEW.due,NEW.rev,NEW.state,NEW.repeat_rule,NEW.anchor,NEW.zone,NEW.priority,NEW.category,NEW.event_type,NEW.advance_days,NEW.notes,NEW.alarm_mode,NEW.alarm_voice,NEW.alarm_spoken_type,NEW.alarm_full_screen,NEW.alarm_followup_at,NEW.snoozed_until); END",
        "CREATE TRIGGER reminder_outbox_update AFTER UPDATE OF title,due,rev,state,repeat_rule,anchor,zone,priority,category,event_type,advance_days,notes,alarm_mode,alarm_voice,alarm_spoken_type,alarm_full_screen,alarm_followup_at,snoozed_until ON reminders WHEN NEW.owner NOT IN ('guest','legacy-unidentified') AND NEW.cloud_id IS NOT NULL AND NOT EXISTS(SELECT 1 FROM personal_reminder_remote_guard g WHERE g.owner=NEW.owner AND g.cloud_id=NEW.cloud_id) BEGIN INSERT INTO personal_reminder_outbox(owner,cloud_id,mutation_id,operation,base_revision,title,due,rev,state,repeat_rule,anchor,zone,priority,category,event_type,advance_days,notes,alarm_mode,alarm_voice,alarm_spoken_type,alarm_full_screen,alarm_followup_at,snoozed_until) VALUES(NEW.owner,NEW.cloud_id,lower(hex(randomblob(4))||'-'||hex(randomblob(2))||'-4'||substr(hex(randomblob(2)),2)||'-'||substr('89ab',1+(random() & 3),1)||substr(hex(randomblob(2)),2)||'-'||hex(randomblob(6))),'save',NEW.cloud_revision,NEW.title,NEW.due,NEW.rev,NEW.state,NEW.repeat_rule,NEW.anchor,NEW.zone,NEW.priority,NEW.category,NEW.event_type,NEW.advance_days,NEW.notes,NEW.alarm_mode,NEW.alarm_voice,NEW.alarm_spoken_type,NEW.alarm_full_screen,NEW.alarm_followup_at,NEW.snoozed_until); END",
        "CREATE TRIGGER reminder_outbox_delete AFTER DELETE ON reminders WHEN OLD.owner NOT IN ('guest','legacy-unidentified') AND OLD.cloud_id IS NOT NULL AND NOT EXISTS(SELECT 1 FROM personal_reminder_remote_guard g WHERE g.owner=OLD.owner AND g.cloud_id=OLD.cloud_id) BEGIN INSERT OR IGNORE INTO personal_reminder_tombstones(owner,cloud_id,cloud_revision) VALUES(OLD.owner,OLD.cloud_id,OLD.cloud_revision); INSERT INTO personal_reminder_outbox(owner,cloud_id,mutation_id,operation,base_revision,title,due,rev,state,repeat_rule,anchor,zone,priority,category,event_type,advance_days,notes,alarm_mode,alarm_voice,alarm_spoken_type,alarm_full_screen,alarm_followup_at,snoozed_until) VALUES(OLD.owner,OLD.cloud_id,lower(hex(randomblob(4))||'-'||hex(randomblob(2))||'-4'||substr(hex(randomblob(2)),2)||'-'||substr('89ab',1+(random() & 3),1)||substr(hex(randomblob(2)),2)||'-'||hex(randomblob(6))),'delete',OLD.cloud_revision,OLD.title,OLD.due,OLD.rev,OLD.state,OLD.repeat_rule,OLD.anchor,OLD.zone,OLD.priority,OLD.category,OLD.event_type,OLD.advance_days,OLD.notes,OLD.alarm_mode,OLD.alarm_voice,OLD.alarm_spoken_type,OLD.alarm_full_screen,OLD.alarm_followup_at,OLD.snoozed_until); END",
    };
    private static boolean hasColumn(SQLiteDatabase db,String table,String column){
        try(Cursor c=db.rawQuery("PRAGMA table_info("+table+")",null)){while(c.moveToNext())if(column.equals(c.getString(1)))return true;}
        return false;
    }
    /** Upgrade older v8 without duplicate column changes or deleting queued operations. */
    static void ensureAlarmColumns(SQLiteDatabase db){
        String[][] columns={{"alarm_mode","0"},{"alarm_voice","0"},{"alarm_spoken_type","0"},{"alarm_full_screen","1"},{"alarm_followup_at","0"},{"snoozed_until","0"}};
        for(String table:new String[]{"reminders","personal_reminder_outbox","personal_reminder_conflict_archive"})for(String[] col:columns){
            if(!hasColumn(db,table,col[0])){String check=col[0].equals("alarm_followup_at")||col[0].equals("snoozed_until")?" CHECK("+col[0]+">=0 AND "+col[0]+"<=253402300799999)":" CHECK("+col[0]+" IN (0,1))";db.execSQL("ALTER TABLE "+table+" ADD COLUMN "+col[0]+" INTEGER NOT NULL DEFAULT "+col[1]+check); }
        }
        for(String name:new String[]{"reminder_outbox_insert","reminder_outbox_update","reminder_outbox_delete"})db.execSQL("DROP TRIGGER IF EXISTS "+name);
        for(String statement:MIGRATION)if(statement.startsWith("CREATE TRIGGER reminder_outbox_"))db.execSQL(statement);
    }
    static final String ARCHIVE_RECOVERY_SQL="CREATE TABLE IF NOT EXISTS personal_reminder_archive_recovery(owner TEXT NOT NULL,resolution_id TEXT NOT NULL,copy_cloud_id TEXT NOT NULL,recovered_at INTEGER NOT NULL,PRIMARY KEY(owner,resolution_id),UNIQUE(owner,copy_cloud_id))";
    static void migrateArchive(SQLiteDatabase db){db.execSQL(ARCHIVE_RECOVERY_SQL);}
    static void migrate(SQLiteDatabase db) {
        // SQLiteOpenHelper calls this inside its upgrade/create transaction.
        for(String statement : MIGRATION) db.execSQL(statement);
    }
}
