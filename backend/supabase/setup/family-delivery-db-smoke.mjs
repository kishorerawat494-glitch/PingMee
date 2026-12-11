// Disposable PGlite contract test; no project connection or FCM call is made.
import { readFile } from "node:fs/promises";
import { pathToFileURL } from "node:url";
import assert from "node:assert/strict";
const { PGlite }=await import(pathToFileURL(process.argv[2]).href);
const db=new PGlite();
const sql=await readFile(new URL("../migrations/008_family_delivery.sql",import.meta.url),"utf8");
const group="11111111-1111-1111-1111-111111111111", id="22222222-2222-2222-2222-222222222222";
const id2="33333333-3333-3333-3333-333333333333";
const call=async (who,a,args={})=>(await db.query("SELECT set_config('test.profile',$1,false)",[String(who)]),
 (await db.query("SELECT public.pingmee_family_app_v2($1,$2::jsonb) AS r",[a,JSON.stringify(args)])).rows[0].r);
const outbox=async ()=>(await db.query("SELECT event_id FROM pingmee_push_private.assignment_outbox WHERE task_id=$1",[id])).rows[0]?.event_id;
try{
 await db.exec(`
 CREATE ROLE anon; CREATE ROLE authenticated; CREATE ROLE service_role;
 CREATE SCHEMA pingmee_v2; GRANT USAGE ON SCHEMA pingmee_v2 TO authenticated;
 CREATE SCHEMA pingmee_push_private;
 CREATE FUNCTION pingmee_v2.current_profile_id() RETURNS bigint LANGUAGE sql AS $$ SELECT nullif(current_setting('test.profile',true),'')::bigint $$;
 CREATE TABLE public.family_groups(family_id uuid PRIMARY KEY);
 CREATE TABLE public.family_members(family_id uuid,relative_id bigint,status text,PRIMARY KEY(family_id,relative_id));
 CREATE TABLE public.family_reminder_permissions(family_id uuid,sender_user_id bigint,recipient_user_id bigint,revoked_at timestamptz,PRIMARY KEY(family_id,sender_user_id,recipient_user_id));
 CREATE TABLE public.family_relationships(family_id uuid,viewer_user_id bigint,relative_user_id bigint,relation_type text,PRIMARY KEY(family_id,viewer_user_id,relative_user_id));
 CREATE TABLE public.profiles(user_id bigint PRIMARY KEY,uuid uuid,display_name text);
 CREATE TABLE public.task_reminders(reminder_id uuid PRIMARY KEY,family_id uuid,sender_user_id bigint,recipient_user_id bigint,
   title text,notes text,deleted_at timestamptz,status text,family_kind text,due_at timestamptz,time_zone text,
   revision bigint,family_delivery text,updated_at timestamptz,completed_at timestamptz);
 ALTER TABLE public.task_reminders ENABLE ROW LEVEL SECURITY;
 REVOKE ALL ON public.task_reminders FROM PUBLIC,anon,authenticated;
 CREATE TABLE pingmee_push_private.assignment_outbox(event_id uuid DEFAULT gen_random_uuid(),task_id uuid UNIQUE,recipient uuid,expires_at timestamptz);
 CREATE FUNCTION pingmee_v2.family_app_ws02_legacy(action text,args jsonb) RETURNS jsonb LANGUAGE sql AS $$ SELECT jsonb_build_object('action',action) $$;
 CREATE FUNCTION pingmee_v2.family_ws02(action text,args jsonb) RETURNS jsonb LANGUAGE sql AS $$ SELECT pingmee_v2.family_app_ws02_legacy(action,args) $$;
 CREATE FUNCTION pingmee_v2.family_app(action text,args jsonb) RETURNS jsonb LANGUAGE sql AS $$ SELECT pingmee_v2.family_ws02(action,args) $$;
 CREATE FUNCTION public.pingmee_family_app_v2(action text,args jsonb DEFAULT '{}'::jsonb) RETURNS jsonb LANGUAGE sql AS $$ SELECT pingmee_v2.family_ws02(action,args) $$;
 CREATE FUNCTION pingmee_push_private.queue_changed_family_assignment() RETURNS trigger LANGUAGE plpgsql SECURITY DEFINER SET search_path TO '' AS $$
 BEGIN
  IF NEW.family_id IS NOT NULL AND NEW.sender_user_id<>NEW.recipient_user_id AND (
   (NEW.status IN ('cancelled','done','declined') AND OLD.status IS DISTINCT FROM NEW.status) OR
   (OLD.deleted_at IS DISTINCT FROM NEW.deleted_at AND NEW.deleted_at IS NOT NULL) OR
   (NEW.status='active' AND NEW.deleted_at IS NULL AND NEW.due_at>statement_timestamp() AND
    ROW(OLD.due_at,OLD.time_zone,OLD.revision) IS DISTINCT FROM ROW(NEW.due_at,NEW.time_zone,NEW.revision))) THEN
   DELETE FROM pingmee_push_private.assignment_outbox o WHERE o.task_id=NEW.reminder_id;
   INSERT INTO pingmee_push_private.assignment_outbox(task_id,recipient,expires_at)
   SELECT NEW.reminder_id,p.uuid,CASE WHEN NEW.status='active' AND NEW.deleted_at IS NULL THEN least(NEW.due_at,statement_timestamp()+interval '1 day') ELSE statement_timestamp()+interval '1 day' END
   FROM public.profiles p WHERE p.user_id=NEW.recipient_user_id;
  END IF;
  RETURN NEW;
 END $$;
 CREATE TRIGGER pingmee_ws02_family_change_signal AFTER UPDATE OF due_at,time_zone,status,deleted_at,revision ON public.task_reminders
 FOR EACH ROW EXECUTE FUNCTION pingmee_push_private.queue_changed_family_assignment();
 `);
 await db.exec(sql);
 await db.exec(`
 INSERT INTO public.family_groups VALUES('${group}');
 INSERT INTO public.family_members VALUES('${group}',1,'active'),('${group}',2,'active'),('${group}',3,'active');
 INSERT INTO public.profiles VALUES(1,gen_random_uuid(),'Sender'),(2,gen_random_uuid(),'Recipient'),(3,gen_random_uuid(),'Other');
 INSERT INTO public.family_reminder_permissions VALUES('${group}',1,2,NULL);
 INSERT INTO public.family_relationships VALUES('${group}',1,2,'daughter'),('${group}',2,1,'mother');
 INSERT INTO public.task_reminders(reminder_id,family_id,sender_user_id,recipient_user_id,title,notes,status,family_kind,due_at,time_zone,revision,family_delivery)
 VALUES ('${id}','${group}',1,2,'Original','','active','reminder','2040-01-01T10:00:00+05:30','Asia/Kolkata',1,'sync_pending'),
 ('${id2}','${group}',1,2,'Second','','active','reminder','2040-01-01T00:00:00Z','UTC',1,'sync_pending');
 SET timezone TO 'Asia/Kolkata';
 SET ROLE authenticated;
 `);
 const rows=await call(2,"list_alarm_tasks"), first=rows[0], taskKey=first.task_key;
 assert.equal(rows.length,2);assert.equal(first.id,id);
 assert.equal(first.due_at,"2040-01-01T04:30:00+00:00");
 assert.equal(first.sender_relation,"mother");assert.equal(first.sender_name,"Sender");assert.equal(first.recipient_relation,null);
 assert.equal((await call(1,"list_tasks")).find(t=>t.id===id).recipient_relation,"daughter");
 assert.deepEqual(await call(3,"list_tasks"),[]);
 assert.deepEqual(await call(1,"list_alarm_tasks"),[]);
 assert.equal((await call(2,"list_alarm_tasks",{after_id:id}))[0].id,id2);
 assert.deepEqual(await call(3,"get_task",{id,task_key:taskKey}),[]);
 assert.deepEqual(await call(3,"delivery",{id,task_key:taskKey,revision:1,delivery:"scheduled",schedule_mode:"exact"}),{ok:true,applied:false});
 await assert.rejects(call(2,"edit",{id,task_key:taskKey,revision:1,title:"Unauthorized"}));
 await assert.rejects(call(1,"reschedule",{id,task_key:taskKey,revision:1,due_at:"2040-01-02T08:30:00",time_zone:"UTC"}));
 const delivery={id,task_key:taskKey,revision:1,delivery:"scheduled",schedule_mode:"inexact"};
 assert.equal((await call(2,"delivery",delivery)).applied,true);
 const replay=await call(2,"delivery",delivery);
 assert.deepEqual(replay,{ok:true,applied:false,revision:1,delivery:"scheduled",schedule_mode:"inexact"});
 const legacy={...delivery};delete legacy.schedule_mode;
 assert.equal((await call(2,"delivery",legacy)).schedule_mode,"inexact");
 await db.exec("RESET ROLE");assert.equal(await outbox(),undefined);await db.exec("SET ROLE authenticated");
 const edit=await call(1,"edit",{id,task_key:taskKey,revision:1,title:"Revised",notes:"Note"});
 assert.deepEqual(edit,{ok:true,applied:true,revision:2});
 await db.exec("RESET ROLE");const updateSignal=await outbox();assert.ok(updateSignal);await db.exec("SET ROLE authenticated");
 assert.equal((await call(2,"get_task",{id,task_key:taskKey}))[0].schedule_mode,null);
 assert.deepEqual(await call(2,"delivery",delivery),{ok:true,applied:false});
 await assert.rejects(call(1,"cancel",{id,task_key:taskKey,revision:1}));
 assert.deepEqual(await call(1,"cancel",{id,task_key:taskKey,revision:2}),{ok:true,applied:true,revision:3});
 await db.exec("RESET ROLE");assert.notEqual(await outbox(),updateSignal);await db.exec("SET ROLE authenticated");
 assert.equal((await call(2,"list_alarm_tasks")).length,1);
 await assert.rejects(db.query("SELECT pingmee_v2.family_ws02_before_delivery_v3('delivery','{}')"));
 await db.exec("RESET ROLE");
 await db.exec(`UPDATE public.family_reminder_permissions SET revoked_at=statement_timestamp() WHERE family_id='${group}'; SET ROLE authenticated;`);
 const second=rows[1];
 assert.deepEqual(await call(2,"list_alarm_tasks"),[]);
 assert.deepEqual(await call(2,"delivery",{...delivery,id:id2,task_key:second.task_key}),{ok:true,applied:false});
 assert.deepEqual(await call(2,"alarm_done",{id:id2,task_key:second.task_key,revision:1}),{ok:true,applied:false});
 await db.exec("RESET ROLE; SET ROLE anon");
 await assert.rejects(call(2,"list_alarm_tasks"));
 console.log("PASS: Family owner/consent/read/revision, directional relation, UTC, schedule replay, old client mode, generic update/cancel outbox and grants");
} finally {await db.close();}
