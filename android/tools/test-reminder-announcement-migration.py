"""Run the production v8 SQL and v11 trigger rewrite against an in-memory SQLite v10 fixture."""
from pathlib import Path
import re
import sqlite3
root = Path(__file__).resolve().parents[1] / "app/src/main/java/com/pingmee/app/feature/reminder/data"
schema = (root / "PersonalReminderSchema.java").read_text()
store = (root / "ReminderStore.java").read_text()
outbox = (root / "PersonalReminderOutbox.java").read_text()
conflict = (root / "PersonalReminderConflict.java").read_text()

def const(source, name):
    return re.search(r'\b'+name+r'\s*=\s*"([^"]+)"',source)[1]

db = sqlite3.connect(":memory:")
db.execute(re.search(r'd.execSQL\("(CREATE TABLE IF NOT EXISTS reminders .*?)"\)',store)[1])
old = re.findall(r'^\s+"([^"]+)",?$',schema.split("String[] MIGRATION = {",1)[1].split("};",1)[0],re.M)
for stmt in old:
    db.execute(stmt)
db.execute(const(schema,"ALARM_RECEIPT_SQL"))
owner = "11111111-1111-4111-8111-111111111111"
db.execute("INSERT INTO reminders(title,due,owner,cloud_id) VALUES('old',100,?, 'existing')",(owner,))
db.execute("INSERT INTO alarm_schedule_receipt VALUES(1,?,1,100,'exact',1)",(owner,))
db.execute("PRAGMA user_version=10")
rewrites = re.findall(r'\.replace\("([^"]+)","([^"]+)"\)',schema.split("String voiceTrigger",1)[1].split("static void migrateVoice",1)[0])
assert len(rewrites)==4
for round in range(2):
    for table in ("reminders","personal_reminder_outbox","personal_reminder_conflict_archive"):
        for name, definition in (("language","LANGUAGE_COLUMN"),("announcement_text","ANNOUNCEMENT_COLUMN")):
            if name not in {r[1] for r in db.execute(f"PRAGMA table_info({table})")}:
                db.execute("ALTER TABLE "+table+const(schema,definition))
    for stmt in (s for s in old if s.startswith("CREATE TRIGGER reminder_outbox_")):
        db.execute("DROP TRIGGER IF EXISTS "+stmt.split()[2])
        for a,b in rewrites:
            stmt=stmt.replace(a,b)
        db.execute(stmt)
db.execute("PRAGMA user_version=11")
assert db.execute("SELECT id,title,language,announcement_text FROM reminders").fetchone()==(1,"old","","")
assert db.execute("SELECT mode FROM alarm_schedule_receipt").fetchone()==("exact",)
assert db.execute("SELECT language,announcement_text FROM personal_reminder_outbox").fetchone()==("","")
db.execute("INSERT INTO reminders(title,due,owner,cloud_id,language,announcement_text) VALUES('tea',450,?,'new','ta-IN','தேநீர் குடிக்கும் நேரம்')",(owner,))
db.execute("UPDATE reminders SET language='ja-JP',announcement_text='お茶を飲む時間です。' WHERE cloud_id='new'")
db.execute(const(conflict,"ARCHIVE"),("resolution",800,owner,"new"))
assert db.execute("SELECT language FROM personal_reminder_conflict_archive ORDER BY seq").fetchall()==[("ta-IN",),("ja-JP",)]
db.execute(const(conflict,"COPY"),("copied",owner,"new"))
assert db.execute("SELECT announcement_text FROM reminders WHERE cloud_id='copied'").fetchone()==("お茶を飲む時間です。",)
db.execute("DELETE FROM reminders WHERE cloud_id='new'")
assert db.execute("SELECT operation,language FROM personal_reminder_outbox WHERE cloud_id='new' ORDER BY seq").fetchall()==[("save","ta-IN"),("save","ja-JP"),("delete","ja-JP")]
assert db.execute("SELECT cloud_id FROM personal_reminder_tombstones").fetchone()==("new",)
assert db.execute(const(outbox,"NEXT"),(owner,"999999")).fetchone()[-2:]==("","")
print("PASS: additive v10 fixture, idempotent rewrite, receipts, outbox, archive, copy and delete")
