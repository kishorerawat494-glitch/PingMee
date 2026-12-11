package com.pingmee.app.feature.reminder.data;

import android.database.sqlite.SQLiteDatabase;
import android.database.DatabaseUtils;
import androidx.test.core.app.ApplicationProvider;
import org.junit.Test;
import static org.junit.Assert.*;

public final class AlarmReceiptMigrationTest {
    @Test public void versionNineDataAndJournalSurviveIdempotentUpgrade() {
        try(SQLiteDatabase db=SQLiteDatabase.create(null);
            ReminderStore store=new ReminderStore(ApplicationProvider.getApplicationContext())){
            store.onCreate(db);
            db.execSQL("DROP TABLE alarm_schedule_receipt"); // Reconstruct the same pre-receipt schema.
            db.setVersion(9);
            db.execSQL("INSERT INTO reminders(id,title,due,owner,cloud_id,rev) VALUES(7,'Keep me',1234,'account','cloud-id',6)");
            assertEquals(1,DatabaseUtils.queryNumEntries(db,"personal_reminder_outbox"));
            String mutation=DatabaseUtils.stringForQuery(db,"SELECT mutation_id FROM personal_reminder_outbox",null);
            db.beginTransaction();
            try{store.onUpgrade(db,9,10);db.setVersion(10);db.setTransactionSuccessful();}finally{db.endTransaction();}
            store.onUpgrade(db,9,10); // Safe to replay the additive DDL.
            assertEquals(10,db.getVersion());
            assertEquals(0,DatabaseUtils.queryNumEntries(db,"alarm_schedule_receipt"));
            assertEquals("Keep me",DatabaseUtils.stringForQuery(db,"SELECT title FROM reminders WHERE id=7 AND rev=6",null));
            assertEquals(1,DatabaseUtils.queryNumEntries(db,"personal_reminder_outbox"));
            assertEquals(mutation,DatabaseUtils.stringForQuery(db,"SELECT mutation_id FROM personal_reminder_outbox",null));
            db.execSQL("INSERT INTO alarm_schedule_receipt VALUES(7,'account',6,1234,'exact',1)");
            assertEquals(1,DatabaseUtils.queryNumEntries(db,"alarm_schedule_receipt"));
            assertEquals(1,DatabaseUtils.queryNumEntries(db,"personal_reminder_outbox"));
        }
    }
}
