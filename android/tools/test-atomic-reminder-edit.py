#!/usr/bin/env python3
"""Exercise the DAO's exact SQLite CAS predicate using host SQLite, not an Android runtime."""
import re
import sqlite3
import unittest
from pathlib import Path

APP = Path(__file__).resolve().parents[1] / "app/src/main/java/com/pingmee/app"
SOURCE = (APP / "feature/reminder/data/ReminderStore.java").read_text()
PREDICATE = re.search(r'EDIT_OCCURRENCE_WHERE="([^"]+)"', SOURCE)[1]
CREATE = re.search(r'd\.execSQL\("(CREATE TABLE IF NOT EXISTS reminders \([^"]+)\)"', SOURCE)
assert CREATE is not None
DAO = SOURCE[
    SOURCE.index("public boolean editWithAlarm(")
    : SOURCE.index("private static ContentValues editValues(")
]


class AtomicReminderEdit(unittest.TestCase):
    def setUp(self):
        self.db = sqlite3.connect(":memory:")
        self.addCleanup(self.db.close)
        self.db.execute(CREATE[1] + ")")
        for field, default in (
            ("owner", "'guest'"),
            ("alarm_mode", "0"),
            ("alarm_voice", "0"),
            ("alarm_spoken_type", "0"),
            ("alarm_full_screen", "1"),
            ("alarm_followup_at", "0"),
            ("snoozed_until", "0"),
        ):
            self.db.execute(f"ALTER TABLE reminders ADD COLUMN {field} NOT NULL DEFAULT {default}")
        with self.db:
            self.db.execute(
                "INSERT INTO reminders(id,title,due,alarm_mode) VALUES(?,?,?,?)",
                (7, "Old title", 1000, 0),
            )
            self.db.execute(
                "INSERT INTO reminders(id,owner,title,due) VALUES(?,?,?,?)",
                (8, "another-account", "Other", 2000),
            )

    def sample(self):
        return self.db.execute(
            "SELECT title,due,rev,state,alarm_mode,alarm_voice,alarm_followup_at,snoozed_until "
            "FROM reminders WHERE id=7"
        ).fetchone()

    def apply_edit(self, lease_owner="guest", rev=1, state="pending"):
        change = {
            "title": "New title",
            "due": 1800,
            "anchor": 1800,
            "rev": rev + 1,
            "state": "pending",
            "repeat_rule": "Daily",
            "zone": "Asia/Kolkata",
            "priority": "High",
            "category": "Personal",
            "event_type": "",
            "advance_days": 0,
            "notes": "Changed notes",
            "alarm_mode": 1,
            "alarm_voice": 1,
            "alarm_spoken_type": 0,
            "alarm_full_screen": 1,
            "alarm_followup_at": 0,
            "snoozed_until": 0,
        }
        edit_values = SOURCE.split("private static ContentValues editValues(", 1)[1].split(
            "private boolean boundMutation(", 1
        )[0]
        alarm_values = SOURCE.split("static ContentValues alarmValues(", 1)[1].split(
            "public boolean snooze(", 1
        )[0]
        actual_columns = set(re.findall(r'v\.put\("([a-z_]+)"', edit_values + alarm_values))
        self.assertEqual(actual_columns, change.keys())
        with self.db:
            return self.db.execute(
                "UPDATE reminders SET "
                + ",".join(f"{key}=?" for key in change)
                + " WHERE "
                + PREDICATE,
                (*change.values(), 7, lease_owner, rev, state),
            ).rowcount

    def test_success_cas_increments_revision_once(self):
        self.assertEqual(self.apply_edit(), 1)
        self.assertEqual(self.sample(), ("New title", 1800, 2, "pending", 1, 1, 0, 0))
        self.assertEqual(self.apply_edit(), 0)
        self.assertEqual(self.sample()[2], 2)

    def test_wrong_owner_revision_and_state_reject_without_mutation(self):
        old = self.sample()
        for scope in (
            {"lease_owner": "another-account"},
            {"rev": 0},
            {"state": "notified"},
        ):
            self.assertEqual(self.apply_edit(**scope), 0)
            self.assertEqual(self.sample(), old)

    def test_platform_sqlite_abort_preserves_the_old_schedule_and_alarm(self):
        old = self.sample()
        self.db.execute(
            "CREATE TRIGGER reject_alarm BEFORE UPDATE OF alarm_mode ON reminders "
            "WHEN NEW.alarm_mode=1 BEGIN SELECT RAISE(ABORT,'mock alarm metadata failure'); END"
        )
        with self.assertRaisesRegex(sqlite3.IntegrityError, "mock alarm metadata failure"):
            self.apply_edit()
        self.assertEqual(self.sample(), old)

    def test_dao_uses_one_statement_guarded_by_lease_and_current_alarm(self):
        self.assertEqual(DAO.count('.update("reminders"'), 1)
        self.assertIn("values.putAll(alarmValues(alarm));", DAO)
        self.assertIn("!boundBinding.equals(binding)", DAO)
        self.assertIn("!current.alarm.equals(r.alarm)", DAO)
        self.assertRegex(
            DAO,
            r"(?s)boolean saved=ws08Atomic\(owner,binding,.*EDIT_OCCURRENCE_WHERE.*return changed\(saved\);",
        )
        gate = SOURCE.split("private boolean ws08Atomic(", 1)[1].split(
            "public boolean rescheduleVerified(", 1
        )[0]
        self.assertIn('String prefix=boundOwner+":";', gate)
        self.assertIn("Ws08SessionGate.run(application,owner,accountBinding", gate)
        self.assertIn("if(ok)d.setTransactionSuccessful();", gate)

    def test_native_save_does_not_touch_os_alarm_before_atomic_edit(self):
        repository = (APP / "ui/data/ReminderRepository.kt").read_text()
        save = repository.split("fun save(", 1)[1].split("private fun saveEvent", 1)[0]
        self.assertEqual(save.count("store.editWithAlarm("), 1)
        self.assertNotIn("store.updateAlarm(", save)
        edit_call = save.index("store.editWithAlarm(")
        for effect in ("AlertEngine.clear(", "AlertEngine.schedule("):
            if effect in save:
                self.assertGreater(save.index(effect), edit_call)


if __name__ == "__main__":
    unittest.main(verbosity=2)
