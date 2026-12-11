"""Exercise the actual v13 SQLite link/cleanup SQL and occurrence CAS preimage."""
from pathlib import Path
import re
import sqlite3
base=Path(__file__).resolve().parents[1]/"app/src/main/java/com/pingmee/app"
link=(base/"feature/reminder/data/ReminderNoteLinks.java").read_text()
store=(base/"feature/reminder/data/ReminderStore.java").read_text()
recv=(base/"feature/reminder/alarm/ReminderReceiver.java").read_text()
alarm=(base/"feature/reminder/alarm/AlertEngine.java").read_text()
db=sqlite3.connect(":memory:")
db.execute("CREATE TABLE reminders(id INTEGER PRIMARY KEY,owner TEXT NOT NULL,state TEXT NOT NULL,rev INTEGER NOT NULL,due INTEGER)")
for _ in range(2):
    for name in ("TABLE_SQL","CHECK_INSERT_SQL","DELETE_SQL"):
        db.execute(re.search(r'\b'+name+r'="([^"]+)"',link)[1])
db.executemany("INSERT INTO reminders VALUES (?,?,?,?,?)",[(1,"one","notified",7,100),(2,"two","notified",4,100)])
try:
    db.execute("INSERT INTO reminder_note_links VALUES('two',1,'not-visible')")
    raise AssertionError("cross-owner mapping")
except sqlite3.IntegrityError:
    pass
db.execute("INSERT INTO reminder_note_links VALUES('one',1,'source-note')")
db.execute("INSERT INTO reminder_note_links VALUES('two',2,'another-note')")
assert db.execute("SELECT note_id FROM reminder_note_links WHERE owner=? AND reminder_id=?",("two",1)).fetchone() is None
cas=re.search(r'"(id=\? AND owner=\? AND rev=\? AND state=\? AND state!=\x27done\x27)"',store)[1]
assert db.execute(f"UPDATE reminders SET state='pending',rev=8,due=200 WHERE {cas}",(1,"one",7,"notified")).rowcount==1
assert db.execute(f"UPDATE reminders SET state='pending',rev=9,due=300 WHERE {cas}",(1,"one",7,"notified")).rowcount==0
assert db.execute("SELECT note_id FROM reminder_note_links WHERE owner='one' AND reminder_id=1").fetchone()==("source-note",)
db.execute("DELETE FROM reminders WHERE id=1")
assert db.execute("SELECT reminder_id,note_id FROM reminder_note_links").fetchall()==[(2,"another-note")]
assert 'AlertEngine.DONE.equals(action)' in recv and 'completeExplicit(r,' in recv and 'applyCommittedAlarmChange(c,db,r,r.rev()+1,next,once?"done":"pending",!once)' in recv
assert 'LinkedNoteActivity.action(c,r)' in alarm and 'current.rev()' in alarm
assert '"notified".equals(reminder.state())' in link and 'reminder.rev()!=revision' in link
print("PASS: v13 note-link DDL, cross-owner denial, stale Done CAS, recurrence preserves link, delete clears link, and due action guards")
