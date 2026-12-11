-- Additive Phase 2B migration. Read/update only the verified V4 personal-reminder RPCs.
-- Apply only after the authorized V4 baseline; no owner/RLS/public wrapper grants are changed.
begin;
do $phase2b$
begin
  IF to_regprocedure('pingmee_v2.read_personal_tasks_v4(uuid,integer)') IS NULL OR
    md5(rtrim(pg_get_functiondef(to_regprocedure('pingmee_v2.read_personal_tasks_v4(uuid,integer)')),chr(10)||chr(13)||' ')) NOT IN
      ('9897a92e25292a291ad614bba9ee2536','161507edbe5dca979d0ef3b9362e7789')
    THEN RAISE EXCEPTION 'Unexpected read_personal_tasks_v4(uuid,integer) definition; compare the installed V4 baseline before applying'; END IF;
  IF to_regprocedure('pingmee_v2.write_personal_task_v4(uuid,bigint,uuid,text,jsonb)') IS NULL OR
    md5(rtrim(pg_get_functiondef(to_regprocedure('pingmee_v2.write_personal_task_v4(uuid,bigint,uuid,text,jsonb)')),chr(10)||chr(13)||' ')) NOT IN
      ('98d1d4ad474c7368e55589ab29d1c17c','704e8c36729facb9511c44324051dbae')
    THEN RAISE EXCEPTION 'Unexpected write_personal_task_v4(uuid,bigint,uuid,text,jsonb) definition; compare the installed V4 baseline before applying'; END IF;
end
$phase2b$;

alter table public.task_reminders add column if not exists announcement_language text not null default '';
alter table public.task_reminders add column if not exists announcement_text text not null default '';
alter table pingmee_v2.personal_mutation_receipts_v4 add column if not exists announcement_confirmed boolean not null default false;

do $phase2b$
begin
  if not exists (select 1 from pg_constraint where conrelid='public.task_reminders'::regclass and conname='personal_announcement_bounds') then
    alter table public.task_reminders add constraint personal_announcement_bounds check (
      (announcement_language='' and announcement_text='')
      or (family_id IS NULL AND sender_user_id=recipient_user_id
          AND length(announcement_language)<=56
          AND announcement_language~'^[A-Za-z]{2,8}(-[A-Za-z0-9]{1,8}){0,7}$'
          AND length(announcement_text) BETWEEN 1 AND 240 AND btrim(announcement_text)<>'' AND announcement_text!~'[[:cntrl:]]')
    );
  end if;
end
$phase2b$;

CREATE OR REPLACE FUNCTION pingmee_v2.read_personal_tasks_v4(p_after uuid, p_limit integer)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO ''
AS $function$
DECLARE who bigint:=pingmee_v2.current_profile_id(); lim int:=greatest(1,least(coalesce(p_limit,100),100)); result jsonb;
BEGIN
 IF who IS NULL OR auth.uid() IS NULL THEN RAISE insufficient_privilege; END IF;
 WITH visible AS MATERIALIZED (
  SELECT t.reminder_id AS id,CASE WHEN t.deleted_at IS NOT NULL THEN
   jsonb_build_object('id',t.reminder_id,'revision',t.revision,'deleted',true)
  ELSE jsonb_build_object('id',t.reminder_id,'revision',t.revision,'deleted',false,'title',t.title,'notes',coalesce(t.notes,''),
   'due',(extract(epoch FROM t.due_at)*1000)::bigint,'anchor',(extract(epoch FROM coalesce(t.mobile_anchor,t.due_at))*1000)::bigint,
   'zone',coalesce(t.time_zone,'UTC'),'state',CASE WHEN t.status='done' THEN 'done' WHEN x.task_revision=t.revision THEN x.delivery_state ELSE 'pending' END,
   'priority',coalesce(t.mobile_priority,CASE WHEN 'urgent'=ANY(t.reminder_type) THEN 'Urgent' WHEN 'important'=ANY(t.reminder_type) THEN 'Important' ELSE 'Normal' END),
   'category',coalesce(t.mobile_category,CASE WHEN t.category IN ('personal','work','health','study','bills','other') THEN initcap(t.category) ELSE 'Other' END),
   'repeat',CASE WHEN initcap(coalesce(t.repeat_rule,'once')) IN ('Once','Daily','Weekly','Monthly','Yearly') THEN initcap(coalesce(t.repeat_rule,'once')) ELSE 'Once' END,
   'event',coalesce(t.mobile_event,''),'advance',coalesce(t.mobile_advance,0),
   'language',t.announcement_language,'announcement_text',t.announcement_text,
   'alarm',CASE WHEN x.task_revision=t.revision THEN x.alarm
    WHEN x.alarm IS NOT NULL AND coalesce(t.mobile_event,'')='' THEN x.alarm||jsonb_build_object('followup_at',0,'snoozed_until',0)
    ELSE jsonb_build_object('mode',false,'voice',false,'spoken_type',false,'full_screen',true,'followup_at',0,'snoozed_until',0) END) END AS body
  FROM public.task_reminders t LEFT JOIN pingmee_v2.personal_alarm_metadata_v4 x ON x.reminder_id=t.reminder_id AND x.user_id=who WHERE t.sender_user_id=who AND t.recipient_user_id=who AND t.family_id IS NULL AND (t.deleted_at IS NOT NULL OR t.due_at IS NOT NULL)
 ), snapshot AS (
  SELECT encode(sha256(convert_to(coalesce(string_agg(encode(sha256(convert_to(body::text,'UTF8')),'hex'),'' ORDER BY id),''),'UTF8')),'hex') AS token FROM visible
 ), windowed AS (SELECT id,body FROM visible WHERE p_after IS NULL OR id>p_after ORDER BY id LIMIT lim+1),
 page AS (SELECT id,body FROM windowed ORDER BY id LIMIT lim)
 SELECT jsonb_build_object('tasks',coalesce((SELECT jsonb_agg(body ORDER BY id) FROM page),'[]'::jsonb),'snapshot_token',(SELECT token FROM snapshot),
 'complete',(SELECT count(*) FROM windowed)<=lim,'next_cursor',CASE WHEN (SELECT count(*) FROM windowed)>lim THEN (SELECT id FROM page ORDER BY id DESC LIMIT 1) ELSE NULL END) INTO result;
 RETURN result;
END $function$;

CREATE OR REPLACE FUNCTION pingmee_v2.write_personal_task_v4(p_id uuid, p_revision bigint, p_mutation uuid, p_operation text, p_task jsonb)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO ''
AS $function$
DECLARE who bigint:=pingmee_v2.current_profile_id(); h bytea; prior pingmee_v2.personal_mutation_receipts_v4%ROWTYPE; response jsonb; rev bigint; a jsonb; old_alarm jsonb; ev text; st text; due bigint; prior_title text; voice_lang text; voice_text text; voice_receipt jsonb;
BEGIN
 IF who IS NULL OR auth.uid() IS NULL THEN RAISE insufficient_privilege; END IF;
 IF p_id IS NULL OR p_mutation IS NULL OR p_revision IS NULL OR p_revision<0 OR p_operation IS NULL OR p_operation NOT IN ('save','delete') OR (p_operation='delete' AND (p_task IS NOT NULL OR p_revision=0)) OR (p_operation='save' AND (jsonb_typeof(p_task) IS DISTINCT FROM 'object' OR octet_length(p_task::text)>8192)) THEN RAISE invalid_parameter_value; END IF;
 h:=sha256(convert_to(jsonb_build_array(p_id,p_revision,p_operation,p_task)::text,'UTF8'));
 PERFORM pg_advisory_xact_lock(hashtextextended('personal-v4:receipt:'||who||':'||p_mutation,0));
 SELECT * INTO prior FROM pingmee_v2.personal_mutation_receipts_v4 WHERE user_id=who AND mutation_id=p_mutation;
 IF FOUND THEN
  IF prior.request_hash<>h THEN RAISE invalid_parameter_value; END IF;
  RETURN jsonb_build_object('ok',true,'revision',prior.revision,'mutation_id',p_mutation,'receipt_version',4,'owner',auth.uid(),'record_id',p_id,'operation',p_operation)
     || CASE WHEN NOT prior.announcement_confirmed THEN '{}'::jsonb ELSE jsonb_build_object('announcement_stored',jsonb_build_object('language',p_task->>'language','announcement_text',p_task->>'announcement_text')) END;
 END IF;
 -- Use the same record lock as V3. A legacy V3 receipt without a payload hash cannot
 -- be promoted to a V4 receipt (the original payload is not provable).
 PERFORM pg_advisory_xact_lock(hashtextextended('pingmee-personal-task:'||p_id::text,0));
 IF EXISTS(SELECT 1 FROM public.task_reminders t WHERE t.reminder_id=p_id AND t.sender_user_id=who AND t.recipient_user_id=who AND t.family_id IS NULL AND t.mobile_last_mutation_id=p_mutation) THEN
  RETURN jsonb_build_object('ok',false,'conflict',true);
 END IF;
 IF p_operation='save' THEN
  st:=p_task->>'state'; ev:=coalesce(p_task->>'event',''); due:=(p_task->>'due')::bigint;
  SELECT t.title INTO prior_title FROM public.task_reminders t
   WHERE t.reminder_id=p_id AND t.sender_user_id=who AND t.recipient_user_id=who AND t.family_id IS NULL;
  IF p_task ? 'language' OR p_task ? 'announcement_text' THEN
   IF jsonb_typeof(p_task->'language') IS DISTINCT FROM 'string'
      OR jsonb_typeof(p_task->'announcement_text') IS DISTINCT FROM 'string' THEN RAISE invalid_parameter_value; END IF;
   voice_lang:=p_task->>'language'; voice_text:=p_task->>'announcement_text';
   IF NOT ((voice_lang='' AND voice_text='') OR
     (ev='' AND length(voice_lang)<=56 AND voice_lang~'^[A-Za-z]{2,8}(-[A-Za-z0-9]{1,8}){0,7}$'
       AND length(voice_text) BETWEEN 1 AND 240 AND btrim(voice_text)<>'' AND voice_text!~'[[:cntrl:]]'))
   THEN RAISE invalid_parameter_value; END IF;
  ELSIF prior_title IS DISTINCT FROM p_task->>'title' OR ev<>'' THEN
   voice_lang:=''; voice_text:='';
  END IF;
  IF p_task ? 'alarm' THEN a:=pingmee_v2.validate_personal_alarm_v4(p_task->'alarm',st,ev,due);
  ELSE
   SELECT x.alarm INTO old_alarm FROM pingmee_v2.personal_alarm_metadata_v4 x WHERE x.reminder_id=p_id AND x.user_id=who;
   a:=jsonb_build_object('mode',false,'voice',false,'spoken_type',false,'full_screen',true,'followup_at',0,'snoozed_until',0);
   IF ev='' AND old_alarm IS NOT NULL THEN a:=old_alarm||jsonb_build_object('followup_at',0,'snoozed_until',0); END IF;
   a:=pingmee_v2.validate_personal_alarm_v4(a,st,ev,due);
  END IF;
 END IF;
 response:=pingmee_v2.write_personal_task(p_id,p_revision,p_mutation,p_operation,p_task - ARRAY['language','announcement_text']);
 IF response->'ok' IS DISTINCT FROM 'true'::jsonb THEN RETURN response; END IF;
 rev:=(response->>'revision')::bigint;
 IF rev IS NULL OR rev<>p_revision+1 THEN RAISE EXCEPTION 'Invalid task revision'; END IF;
 IF p_operation='save' THEN
  INSERT INTO pingmee_v2.personal_alarm_metadata_v4(reminder_id,user_id,task_revision,delivery_state,alarm) VALUES(p_id,who,rev,st,a)
  ON CONFLICT(reminder_id) DO UPDATE SET task_revision=excluded.task_revision,delivery_state=excluded.delivery_state,alarm=excluded.alarm
  WHERE personal_alarm_metadata_v4.user_id=who;
  IF NOT FOUND THEN RAISE insufficient_privilege; END IF;
  IF voice_lang IS NOT NULL THEN
   UPDATE public.task_reminders SET announcement_language=voice_lang,announcement_text=voice_text
    WHERE reminder_id=p_id AND sender_user_id=who AND recipient_user_id=who AND family_id IS NULL AND revision=rev;
   IF NOT FOUND THEN RAISE insufficient_privilege; END IF;
   IF p_task ? 'announcement_text' THEN
    voice_receipt:=jsonb_build_object('language',voice_lang,'announcement_text',voice_text);
   END IF;
  END IF;
 ELSE
  DELETE FROM pingmee_v2.personal_alarm_metadata_v4 WHERE reminder_id=p_id AND user_id=who;
  UPDATE public.task_reminders SET announcement_language='',announcement_text=''
    WHERE reminder_id=p_id AND sender_user_id=who AND recipient_user_id=who AND family_id IS NULL AND revision=rev;
 END IF;
 INSERT INTO pingmee_v2.personal_mutation_receipts_v4(user_id,mutation_id,request_hash,revision,announcement_confirmed) VALUES(who,p_mutation,h,rev,voice_receipt IS NOT NULL);
 RETURN jsonb_build_object('ok',true,'revision',rev,'mutation_id',p_mutation,'receipt_version',4,'owner',auth.uid(),'record_id',p_id,'operation',p_operation)
   || CASE WHEN voice_receipt IS NULL THEN '{}'::jsonb ELSE jsonb_build_object('announcement_stored',voice_receipt) END;
END $function$;

commit;
