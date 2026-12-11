#!/usr/bin/env python3
"""Exercise the production v12 SQLite tables and scoped import candidate query."""
from pathlib import Path
import re
import runpy
import sqlite3

here = Path(__file__).resolve().parent
fixture = runpy.run_path(str(here / "test-reminder-announcement-migration.py"))
db = fixture["db"]
schema = fixture["schema"]
store = fixture["store"]
const = fixture["const"]
db.commit()

def migrate():
    for name in ("GUEST_SPEAK_SQL", "GUEST_ORIGIN_SQL", "GUEST_IMPORT_SQL", "GUEST_SPEAK_DEDUP_SQL", "GUEST_SPEAK_SALT_SQL", "GUEST_SPEAK_SEED_SQL"):
        db.execute(const(schema, name))

migrate()
seed = db.execute("SELECT salt FROM guest_speak_salt WHERE id=1").fetchone()[0]
migrate()
assert db.execute("SELECT salt FROM guest_speak_salt WHERE id=1").fetchone() == (seed,)
assert len(seed) == 64
assert db.execute("PRAGMA user_version").fetchone() == (11,)
db.execute("PRAGMA user_version=12")
assert db.execute("SELECT title,language,announcement_text FROM reminders WHERE id=1").fetchone() == ("old", "", "")
assert db.execute("SELECT mode FROM alarm_schedule_receipt").fetchone() == ("exact",)
scope, other = "guest:prior-lease", "guest:other-lease"
auth_owner = "11111111-1111-4111-8111-111111111111"

def begin(op, count):
    db.execute("INSERT OR IGNORE INTO guest_speak_operations(operation_id,guest_scope,requested) VALUES(?,?,?)",
               (op, scope, count))

def result(op, count, ids="", blocked=0):
    return db.execute("UPDATE guest_speak_operations SET committed=?,reminder_ids=?,blocked=? "
                      "WHERE operation_id=? AND committed=-1", (count, ids, blocked, op)).rowcount

def used():
    sql = re.search(r'rawQuery\("(SELECT COALESCE\(SUM\(committed\),0\) FROM guest_speak_operations WHERE committed>0)",null\)',store)[1]
    return db.execute(sql).fetchone()[0]

def add(title, lease=None):
    cur = db.execute("INSERT INTO reminders(title,due,owner,cloud_id,language,announcement_text) "
                     "VALUES(?,999,'guest',?,'ta-IN','தேநீர் குடிக்கும் நேரம்')", (title, title))
    if lease:
        db.execute("INSERT INTO guest_reminder_origin(reminder_id,guest_scope) VALUES(?,?)", (cur.lastrowid, lease))
    return cur.lastrowid

legacy = add("legacy without import provenance")
foreign = add("another visitor's reminder", other)
begin("operation-a", 4)
ids = [add("voice" + str(i), scope) for i in range(4)]
assert result("operation-a", 4, ",".join(map(str, ids))) == 1
assert result("operation-a", 0) == 0
begin("operation-b", 3)
new_id = add("partial final slot", scope)
assert result("operation-b", 1, str(new_id), 2) == 1
assert used() == 5
from hashlib import sha256
key = sha256((seed + "\0" + "999|Personal|voice1").encode()).hexdigest()
db.execute("INSERT INTO guest_speak_dedup(digest) VALUES(?)", (key,))
db.execute("UPDATE reminders SET state='done' WHERE id=?", (ids[0],))
db.execute("DELETE FROM reminders WHERE id=?", (ids[1],))
assert db.execute("SELECT digest FROM guest_speak_dedup").fetchone() == (key,)
db.execute("UPDATE guest_speak_operations SET acknowledged=1 WHERE committed>=0")
assert used() == 5
begin("abandoned", 2)
assert db.execute("SELECT committed FROM guest_speak_operations WHERE operation_id='abandoned'").fetchone() == (-1,)
assert result("abandoned", 0) == 1
assert result("abandoned", 2) == 0
assert used() == 5
begin("invalid", 2)
try:
    result("invalid", 3)
except sqlite3.IntegrityError:
    pass
else:
    raise AssertionError("settlement exceeded its own reservation request")

query = "".join(re.findall(r'"([^"]*)"', store.split("String GUEST_IMPORT_CANDIDATES=", 1)[1].split(";", 1)[0]))
def candidates(lease):
    return list(db.execute(query + "ORDER BY r.due,r.id", (lease, 10)))

rows = candidates(scope)
assert {r[0] for r in rows} == {ids[2], ids[3], new_id}
assert {r[0] for r in candidates(other)} == {foreign}
assert not any(r[0] == legacy for r in rows)
assert set(r[-2:] for r in rows) == {("ta-IN", "தேநீர் குடிக்கும் நேரம்")}
db.execute("INSERT INTO guest_reminder_import(source_id,owner,destination_id) VALUES(?,?,?)", (ids[2], auth_owner, 123))
assert {r[0] for r in candidates(scope)} == {ids[3], new_id}
try:
    db.execute("INSERT INTO guest_reminder_import(source_id,owner,destination_id) VALUES(?,?,?)", (ids[2], "different", 124))
except sqlite3.IntegrityError:
    pass
else:
    raise AssertionError("a consumed guest row could be copied to a different account")
assert db.execute("SELECT COUNT(*) FROM personal_reminder_outbox WHERE owner='guest'").fetchone() == (0,)
print("PASS: v12 additive schema, crash recovery, idempotent receipts, monotonic five saves, guest import isolation")
