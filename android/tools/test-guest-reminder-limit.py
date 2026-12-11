#!/usr/bin/env python3
"""Exercise the repository's guest count predicate in SQLite, without building an APK."""
from pathlib import Path
import re
import sqlite3
import unittest

SOURCE = Path(__file__).resolve().parents[1] / 'app/src/main/java/com/pingmee/app/feature/reminder/data/ReminderStore.java'
CODE = SOURCE.read_text()
LIMIT = int(re.search(r'GUEST_ACTIVE_LIMIT\s*=\s*(\d+)', CODE)[1])
COUNT = re.search(r'rawQuery\("(SELECT COUNT\(\*\) FROM reminders WHERE owner=\? AND state!=\x27done\x27)"', CODE)[1]

class GuestLimitTest(unittest.TestCase):
    def setUp(self):
        self.db = sqlite3.connect(':memory:')
        self.db.execute('CREATE TABLE reminders (id INTEGER PRIMARY KEY, owner TEXT, state TEXT)')
        self.addCleanup(self.db.close)

    def count(self, owner='guest'):
        return self.db.execute(COUNT, (owner,)).fetchone()[0]

    def test_done_notified_and_account_isolation(self):
        self.db.executemany('INSERT INTO reminders(owner,state) VALUES(?,?)', [
            ('guest','pending'),('guest','missed'),('guest','notified'),
            ('guest','done'),('signed','pending'),('signed','notified')])
        self.assertEqual(self.count(), 3)
        self.assertEqual(self.count('signed'), 2)

    def test_fifth_allowed_sixth_blocked_and_done_frees_slot(self):
        for _ in range(LIMIT):
            self.assertLess(self.count(), LIMIT)
            self.db.execute("INSERT INTO reminders(owner,state) VALUES('guest','pending')")
        self.assertEqual(self.count(), LIMIT)
        self.assertFalse(self.count() < LIMIT)
        self.db.execute("UPDATE reminders SET state='done' WHERE id=1")
        self.assertTrue(self.count() < LIMIT)

    def test_add_and_undo_hooks_precede_mutation(self):
        self.assertEqual(LIMIT, 5)
        self.assertIn('if(!guestSpeak&&!guestHasRoom(d,owner))throw new GuestLimitReached();\n        long id=d.insertOrThrow', CODE)
        self.assertIn('if(!mayRestoreState(d,current,previous.state()))return false;\n            if(d.delete("ws08_completion_history"', CODE)

if __name__=='__main__': unittest.main(verbosity=2)
