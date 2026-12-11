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
DECLARE who bigint:=pingmee_v2.current_profile_id(); h bytea; prior pingmee_v2.personal_mutation_receipts_v4%ROWTYPE; response jsonb; rev bigint; a jsonb; old_alarm jsonb; ev text; st text; due bigint;
BEGIN
 IF who IS NULL OR auth.uid() IS NULL THEN RAISE insufficient_privilege; END IF;
 IF p_id IS NULL OR p_mutation IS NULL OR p_revision IS NULL OR p_revision<0 OR p_operation IS NULL OR p_operation NOT IN ('save','delete') OR (p_operation='delete' AND (p_task IS NOT NULL OR p_revision=0)) OR (p_operation='save' AND (jsonb_typeof(p_task) IS DISTINCT FROM 'object' OR octet_length(p_task::text)>8192)) THEN RAISE invalid_parameter_value; END IF;
 h:=sha256(convert_to(jsonb_build_array(p_id,p_revision,p_operation,p_task)::text,'UTF8'));
 PERFORM pg_advisory_xact_lock(hashtextextended('personal-v4:receipt:'||who||':'||p_mutation,0));
 SELECT * INTO prior FROM pingmee_v2.personal_mutation_receipts_v4 WHERE user_id=who AND mutation_id=p_mutation;
 IF FOUND THEN
  IF prior.request_hash<>h THEN RAISE invalid_parameter_value; END IF;
  RETURN jsonb_build_object('ok',true,'revision',prior.revision,'mutation_id',p_mutation,'receipt_version',4,'owner',auth.uid(),'record_id',p_id,'operation',p_operation);
 END IF;
 -- Use the same record lock as V3. A legacy V3 receipt without a payload hash cannot
 -- be promoted to a V4 receipt (the original payload is not provable).
 PERFORM pg_advisory_xact_lock(hashtextextended('pingmee-personal-task:'||p_id::text,0));
 IF EXISTS(SELECT 1 FROM public.task_reminders t WHERE t.reminder_id=p_id AND t.sender_user_id=who AND t.recipient_user_id=who AND t.family_id IS NULL AND t.mobile_last_mutation_id=p_mutation) THEN
  RETURN jsonb_build_object('ok',false,'conflict',true);
 END IF;
 IF p_operation='save' THEN
  st:=p_task->>'state'; ev:=coalesce(p_task->>'event',''); due:=(p_task->>'due')::bigint;
  IF p_task ? 'alarm' THEN a:=pingmee_v2.validate_personal_alarm_v4(p_task->'alarm',st,ev,due);
  ELSE
   SELECT x.alarm INTO old_alarm FROM pingmee_v2.personal_alarm_metadata_v4 x WHERE x.reminder_id=p_id AND x.user_id=who;
   a:=jsonb_build_object('mode',false,'voice',false,'spoken_type',false,'full_screen',true,'followup_at',0,'snoozed_until',0);
   IF ev='' AND old_alarm IS NOT NULL THEN a:=old_alarm||jsonb_build_object('followup_at',0,'snoozed_until',0); END IF;
   a:=pingmee_v2.validate_personal_alarm_v4(a,st,ev,due);
  END IF;
 END IF;
 response:=pingmee_v2.write_personal_task(p_id,p_revision,p_mutation,p_operation,p_task);
 IF response->'ok' IS DISTINCT FROM 'true'::jsonb THEN RETURN response; END IF;
 rev:=(response->>'revision')::bigint;
 IF rev IS NULL OR rev<>p_revision+1 THEN RAISE EXCEPTION 'Invalid task revision'; END IF;
 IF p_operation='save' THEN
  INSERT INTO pingmee_v2.personal_alarm_metadata_v4(reminder_id,user_id,task_revision,delivery_state,alarm) VALUES(p_id,who,rev,st,a)
  ON CONFLICT(reminder_id) DO UPDATE SET task_revision=excluded.task_revision,delivery_state=excluded.delivery_state,alarm=excluded.alarm
  WHERE personal_alarm_metadata_v4.user_id=who;
  IF NOT FOUND THEN RAISE insufficient_privilege; END IF;
 ELSE
  DELETE FROM pingmee_v2.personal_alarm_metadata_v4 WHERE reminder_id=p_id AND user_id=who;
 END IF;
 INSERT INTO pingmee_v2.personal_mutation_receipts_v4(user_id,mutation_id,request_hash,revision) VALUES(who,p_mutation,h,rev);
 RETURN jsonb_build_object('ok',true,'revision',rev,'mutation_id',p_mutation,'receipt_version',4,'owner',auth.uid(),'record_id',p_id,'operation',p_operation);
END $function$;
