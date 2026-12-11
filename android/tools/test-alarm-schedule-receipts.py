#!/usr/bin/env python3
"""Check the actual additive receipt DDL against a populated version-9 SQLite file."""
import re
import sqlite3
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1] / "app/src/main/java/com/pingmee/app/feature/reminder/data"
store = (ROOT / "ReminderStore.java").read_text()
schema = (ROOT / "PersonalReminderSchema.java").read_text()
create = re.search(r'd\.execSQL\("(CREATE TABLE IF NOT EXISTS reminders [^"]+)"\)', store)[1]
migration_body = schema.split("static final String[] MIGRATION = {", 1)[1].split("};", 1)[0]
migration = re.findall(r'"([^"]+)"', migration_body)
receipt = re.search(r'ALARM_RECEIPT_SQL="([^"]+)"', schema)[1]

class ReceiptSchema(unittest.TestCase):
    def setUp(self):
        temporary = tempfile.TemporaryDirectory()
        self.addCleanup(temporary.cleanup)
        self.path = Path(temporary.name) / "remindai.db"
        self.db = sqlite3.connect(self.path)
        self.addCleanup(lambda: self.db.close())
        with self.db:
            self.db.execute(create)
            for statement in migration:
                self.db.execute(statement)
            self.db.execute("PRAGMA user_version=9")
            self.db.execute("INSERT INTO reminders (id,title,due,owner,cloud_id,rev) VALUES (7,'Keep me',100,'owner','cloud',6)")
        self.before = self.db.execute("SELECT * FROM reminders").fetchall()
        self.outbox = self.db.execute("SELECT * FROM personal_reminder_outbox").fetchall()

    def test_upgrade_replay_preserves_existing_rows_and_outbox(self):
        with self.db:
            self.db.execute(receipt)
            self.db.execute("PRAGMA user_version=10")
        self.db.execute(receipt)
        self.assertIn("if(a<10)PersonalReminderSchema.migrateAlarmReceipts(d)", store)
        self.assertEqual(self.db.execute("SELECT * FROM reminders").fetchall(), self.before)
        self.assertEqual(self.db.execute("SELECT * FROM personal_reminder_outbox").fetchall(), self.outbox)
        self.assertIsNone(self.db.execute("SELECT * FROM alarm_schedule_receipt").fetchone())

    def test_concrete_committed_revision_without_matching_receipt_is_unconfirmed(self):
        self.db.execute(receipt)
        self.db.execute("INSERT INTO alarm_schedule_receipt VALUES(7,'owner',6,100,'exact',1)")
        self.db.execute("UPDATE reminders SET rev=7,due=150 WHERE id=7")
        # The DB transaction committed. Reopen the file as if a new process starts
        # before any separate AlarmManager call could record the new revision.
        self.db.commit()
        self.db.close()
        self.db = sqlite3.connect(self.path)
        candidate_sql = ("SELECT r.id FROM reminders r LEFT JOIN alarm_schedule_receipt a "
                         "ON a.reminder_id=r.id AND a.owner=r.owner AND a.revision=r.rev "
                         "AND a.occurrence_due=r.due AND a.confirmed=1 "
                         "WHERE r.state='pending' AND a.reminder_id IS NULL")
        self.assertEqual(self.db.execute(candidate_sql).fetchall(), [(7,)])
        self.db.execute("INSERT OR REPLACE INTO alarm_schedule_receipt VALUES(7,'owner',7,150,'pending',0)")
        self.assertEqual(self.db.execute(candidate_sql).fetchall(), [(7,)])
        with self.assertRaises(sqlite3.IntegrityError):
            self.db.execute("UPDATE alarm_schedule_receipt SET confirmed=1 WHERE reminder_id=7")
        self.db.execute("INSERT OR REPLACE INTO alarm_schedule_receipt VALUES(7,'owner',7,150,'inexact',1)")
        self.assertEqual(self.db.execute(candidate_sql).fetchall(), [])
        self.db.execute("UPDATE alarm_schedule_receipt SET confirmed=0 WHERE confirmed=1")
        self.assertEqual(self.db.execute(candidate_sql).fetchall(), [(7,)])

if __name__ == "__main__":
    unittest.main(verbosity=2)
