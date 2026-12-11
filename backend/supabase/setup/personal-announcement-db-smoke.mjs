// This creates a disposable database. No project connection is made.
import { readFile } from "node:fs/promises";
import { pathToFileURL } from "node:url";
import assert from "node:assert/strict";
const { PGlite } = await import(pathToFileURL(process.argv[2]).href);
const db=new PGlite();
const fixture=await readFile(new URL("./fixtures/phase2b-v4-rpc-baseline.sql",import.meta.url),"utf8");
const migration=await readFile(new URL("../migrations/006_personal_reminder_announcement.sql",import.meta.url),"utf8");
try{
 await db.exec(`
  CREATE SCHEMA auth; CREATE SCHEMA pingmee_v2;
  CREATE FUNCTION auth.uid() RETURNS uuid LANGUAGE sql AS $$SELECT current_setting('test.actor')::uuid$$;
  CREATE FUNCTION pingmee_v2.current_profile_id() RETURNS bigint LANGUAGE sql AS $$SELECT CASE WHEN auth.uid()::text LIKE '11111111-%' THEN 1 ELSE 2 END::bigint$$;
  CREATE TABLE public.task_reminders(reminder_id uuid primary key,sender_user_id bigint,recipient_user_id bigint,family_id bigint,deleted_at timestamptz,revision bigint,title text,notes text,due_at timestamptz,mobile_anchor timestamptz,time_zone text,status text,mobile_priority text,reminder_type text[],mobile_category text,category text,repeat_rule text,mobile_event text,mobile_advance int,mobile_last_mutation_id uuid);
  CREATE TABLE pingmee_v2.personal_alarm_metadata_v4(reminder_id uuid primary key,user_id bigint,task_revision bigint,delivery_state text,alarm jsonb);
  CREATE TABLE pingmee_v2.personal_mutation_receipts_v4(user_id bigint,mutation_id uuid,request_hash bytea,revision bigint,primary key(user_id,mutation_id));
  CREATE FUNCTION pingmee_v2.validate_personal_alarm_v4(a jsonb,st text,ev text,due bigint) RETURNS jsonb LANGUAGE sql AS $$SELECT a$$;
  CREATE FUNCTION pingmee_v2.write_personal_task(p_id uuid,p_revision bigint,p_mutation uuid,p_operation text,p_task jsonb) RETURNS jsonb LANGUAGE plpgsql AS $$
  DECLARE who bigint:=pingmee_v2.current_profile_id();
  BEGIN
   IF p_task ? 'language' OR p_task ? 'announcement_text' THEN RAISE invalid_parameter_value; END IF;
   IF p_revision=0 THEN
    INSERT INTO public.task_reminders(reminder_id,sender_user_id,recipient_user_id,revision,title,due_at,status,mobile_last_mutation_id)
    VALUES(p_id,who,who,1,p_task->>'title',to_timestamp(1000),p_task->>'state',p_mutation) ON CONFLICT DO NOTHING;
   ELSE
    UPDATE public.task_reminders SET revision=revision+1,title=coalesce(p_task->>'title',title),mobile_last_mutation_id=p_mutation,
      deleted_at=CASE WHEN p_operation='delete' THEN now() ELSE deleted_at END
    WHERE reminder_id=p_id AND sender_user_id=who AND recipient_user_id=who AND family_id IS NULL AND revision=p_revision;
   END IF;
   RETURN CASE WHEN FOUND THEN jsonb_build_object('ok',true,'revision',p_revision+1) ELSE jsonb_build_object('ok',false,'conflict',true) END;
  END $$;
 `);
 await db.exec(fixture);
 await db.exec(migration);
 await db.exec(migration);
 const id="aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa";
 const did=x=>x.toString(16).padStart(8,"0")+"-0000-4000-8000-000000000000";
 const actor=async(a)=>db.query("select set_config('test.actor',$1,false)",[a]);
 const save=async(rev,m,task,op="save")=>(await db.query("select pingmee_v2.write_personal_task_v4($1,$2,$3,$4,$5) as x",[id,rev,did(m),op,task===null?null:JSON.stringify(task)])).rows[0].x;
 const read=async()=>(await db.query("select pingmee_v2.read_personal_tasks_v4(null,100) as x")).rows[0].x.tasks;
 const owner="11111111-1111-4111-8111-111111111111",other="22222222-2222-4222-8222-222222222222";
 const old={title:"Tea",due:1000000,state:"pending"}, meta={language:"ta-IN",announcement_text:"தேநீர் குடிக்கும் நேரம்."}, current={...old,...meta};
 await actor(owner);
 assert.deepEqual((await save(0,1,current)).announcement_stored,meta);
 assert.deepEqual((await save(0,1,current)).announcement_stored,meta);
 assert.equal((await read())[0].announcement_text,meta.announcement_text);
 await actor(other);
 assert.deepEqual(await read(),[]);
 assert.equal((await save(1,1,{...current,title:"Unauthorized"})).ok,false);
 await actor(owner);
 await assert.rejects(save(1,2,{...old,language:"ta-IN"}));
 assert.equal((await read())[0].revision,1);
 assert.equal((await save(1,3,old)).revision,2);
 assert.equal((await read())[0].announcement_text,meta.announcement_text);
 assert.equal((await save(2,4,{...old,title:"Lunch"})).revision,3);
 assert.equal((await read())[0].announcement_text,"");
 assert.deepEqual((await save(0,1,current)).announcement_stored,meta); // original receipt, not the newer task
 assert.equal((await save(3,5,null,"delete")).revision,4);
 assert.deepEqual((await read())[0],{id,revision:4,deleted:true});
 console.log("PASS: V4 migration and rerun, persisted receipt/replay, owner isolation, invalid-pair rejection, legacy write/rename, and tombstone");
}finally{await db.close();}
