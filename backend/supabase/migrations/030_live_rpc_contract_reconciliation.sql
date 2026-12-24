-- 030_live_rpc_contract_reconciliation.sql
-- Source reconciliation of already-installed production RPCs (catalog read 2026-12-24).
-- Six Android-facing functions and their five direct private implementations.
-- Not a fresh-install baseline: existing schemas, tables and older implementation
-- helpers must be present. No customer data, icon bytes, device tokens or credentials.
-- Do NOT run against the live project: these exact functions are already installed.
-- On an authorized baselined restore, abort rather than overwrite a different contract.
-- Historical live migrations: pingmee_task_icon_catalog_table,
-- pingmee_seed_task_icons_and_read_rpc, pingmee_live_personal_task_records_no_snapshot,
-- pingmee_build100_task_utility_sync_account_request, personal_reminder_announcement_v4,
-- personal_fitness_category_020. The complete older base schema is not reconstructed here.

begin;

do $preflight$
declare item record; found_oid oid; tbl text;
begin
  if current_user <> 'postgres' then
    raise exception 'Restore requires the original postgres owner';
  end if;
  foreach tbl in array array['public.task_reminders', 'public.profiles', 'pingmee_account_private.deletion_requests', 'pingmee_push_private.device_installations', 'pingmee_v2.personal_alarm_metadata_v4', 'pingmee_v2.personal_mutation_receipts_v4', 'public.pingmee_task_icons'] loop
    if to_regclass(tbl) is null then
      raise exception 'Missing authorized base relation: %', tbl;
    end if;
    if not exists (select 1 from pg_class where oid=to_regclass(tbl)
        and relrowsecurity and pg_get_userbyid(relowner)='postgres') then
      raise exception 'Baseline relation owner or RLS differs: %', tbl;
    end if;
  end loop;

  -- These older helpers belong to the established baseline; never replace them here.
  for item in select * from (values
    ('pingmee_account_private.active_deletion_actor()', '5171603a20a03fd0472a1125689950b5'),
    ('pingmee_v2.current_profile_id()', '91397999453e6868b36996cb3dfff45a'),
    ('pingmee_v2.validate_personal_alarm_v4(jsonb, text, text, bigint)', '54e765cf412ce7c356940a84c22cd1e7'),
    ('pingmee_v2.write_personal_task(uuid, bigint, uuid, text, jsonb)', 'f72c5cf3e215a1bcedddcc60a458677f')
  ) as v(signature, expected_hash) loop
    found_oid := to_regprocedure(item.signature);
    if found_oid is null or md5(replace(pg_get_functiondef(found_oid), chr(13), '')) <> item.expected_hash then
      raise exception 'Missing or different baseline helper: %', item.signature;
    end if;
  end loop;

  for item in select * from (values
    ('pingmee_account_private.deletion_status()', '99248416878191b5adfb3d32fba56735'),
    ('pingmee_push_private.register_device(uuid, text)', '4f4668116fbffa79ad8e7b1ed19d2572'),
    ('pingmee_push_private.unregister_device(uuid)', 'fde07f1b8374a234d9d549e076701f55'),
    ('pingmee_v2.read_personal_tasks_v4(uuid, integer)', '5c389773130116c9e2817a81cde90d96'),
    ('pingmee_v2.write_personal_task_v4(uuid, bigint, uuid, text, jsonb)', '398621562402901d95953a84e8a87c16'),
    ('public.pingmee_account_deletion_status()', '67c3164dfbf1471e8e7ea7f70b97fe8e'),
    ('public.pingmee_read_personal_tasks_v4(uuid, integer)', 'ac544ec806352c35f60381e8492e77cd'),
    ('public.pingmee_register_push_device(uuid, text)', 'c51fc1a36ebc10d4725f75b71234137a'),
    ('public.pingmee_task_icon_catalog()', 'e54ba4a4be6652ce664a81a3facef728'),
    ('public.pingmee_unregister_push_device(uuid)', '029c5263ed53ee3add47eeb90b422501'),
    ('public.pingmee_write_personal_task_v4(uuid, bigint, uuid, text, jsonb)', '79109d38842ed125db422e21003dc309')
  ) as v(signature, expected_hash) loop
    found_oid := to_regprocedure(item.signature);
    if found_oid is not null and (
      md5(replace(pg_get_functiondef(found_oid), chr(13), '')) <> item.expected_hash
      or (select pg_get_userbyid(proowner) from pg_proc where oid = found_oid) <> 'postgres'
    ) then
      raise exception 'RPC differs from captured live contract: %', item.signature;
    end if;
  end loop;
end
$preflight$;

-- Direct private implementations (security-definer and empty search_path as installed).
CREATE OR REPLACE FUNCTION pingmee_account_private.deletion_status()
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO ''
AS $function$
DECLARE actor uuid:=pingmee_account_private.active_deletion_actor(); receipt pingmee_account_private.deletion_requests;
BEGIN
 SELECT * INTO receipt FROM pingmee_account_private.deletion_requests WHERE user_id=actor;
 IF NOT FOUND THEN RETURN NULL; END IF;
 RETURN pg_catalog.jsonb_build_object('request_id',receipt.request_id,'status',receipt.status,'requested_at',receipt.requested_at);
END $function$;

CREATE OR REPLACE FUNCTION pingmee_push_private.register_device(p_installation uuid, p_token text)
 RETURNS void
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO ''
AS $function$
declare actor uuid := auth.uid();
begin
 if actor is null or coalesce(auth.jwt()->>'is_anonymous','false')='true' then
   raise insufficient_privilege using message='Account required';
 end if;
 if p_installation is null or p_token is null or length(p_token) not between 24 and 4096
    or p_token !~ '^[A-Za-z0-9_:.-]+$' then
   raise invalid_parameter_value using message='Invalid installation';
 end if;
 perform pg_catalog.pg_advisory_xact_lock(pg_catalog.hashtextextended(actor::text,7092026));
 if not exists (select 1 from pingmee_push_private.device_installations d
   where d.user_id=actor and d.installation_id=p_installation) and
   (select count(*) from pingmee_push_private.device_installations d where d.user_id=actor)>=10 then
   raise program_limit_exceeded using message='Installation limit';
 end if;
 -- A Firebase token cannot be reassigned across accounts.
 insert into pingmee_push_private.device_installations(user_id,installation_id,fcm_token)
   values(actor,p_installation,p_token)
 on conflict (user_id,installation_id) do update
   set fcm_token=excluded.fcm_token,updated_at=statement_timestamp();
exception when unique_violation then
 raise check_violation using message='Refresh the device registration';
end
$function$;

CREATE OR REPLACE FUNCTION pingmee_push_private.unregister_device(p_installation uuid)
 RETURNS void
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO ''
AS $function$
declare actor uuid := auth.uid();
begin
 if actor is null or coalesce(auth.jwt()->>'is_anonymous','false')='true' then
   raise insufficient_privilege using message='Account required';
 end if;
 delete from pingmee_push_private.device_installations
 where user_id=actor and installation_id=p_installation;
end
$function$;

CREATE OR REPLACE FUNCTION pingmee_v2.read_personal_tasks_v4(p_after uuid, p_limit integer)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO ''
AS $function$
DECLARE
  who bigint := pingmee_v2.current_profile_id();
  lim int := greatest(1, least(coalesce(p_limit, 100), 100));
  result jsonb;
BEGIN
  IF who IS NULL OR auth.uid() IS NULL THEN
    RAISE insufficient_privilege;
  END IF;

  WITH visible AS MATERIALIZED (
    SELECT
      t.reminder_id AS id,
      CASE
        WHEN t.deleted_at IS NOT NULL THEN
          jsonb_build_object('id', t.reminder_id, 'revision', t.revision, 'deleted', true)
        ELSE
          jsonb_build_object(
            'id', t.reminder_id,
            'revision', t.revision,
            'deleted', false,
            'title', t.title,
            'notes', coalesce(t.notes, ''),
            'due', (extract(epoch FROM t.due_at) * 1000)::bigint,
            'anchor', (extract(epoch FROM coalesce(t.mobile_anchor, t.due_at)) * 1000)::bigint,
            'zone', coalesce(t.time_zone, 'UTC'),
            'state', CASE
              WHEN t.status = 'done' THEN 'done'
              WHEN x.task_revision = t.revision THEN x.delivery_state
              ELSE 'pending'
            END,
            'priority', coalesce(
              t.mobile_priority,
              CASE
                WHEN 'urgent' = ANY(t.reminder_type) THEN 'Urgent'
                WHEN 'important' = ANY(t.reminder_type) THEN 'Important'
                ELSE 'Normal'
              END
            ),
            'category', coalesce(
              t.mobile_category,
              CASE
                WHEN t.category IN ('personal', 'work', 'health', 'fitness', 'study', 'bills', 'other')
                  THEN initcap(t.category)
                ELSE 'Other'
              END
            ),
            'repeat', CASE
              WHEN initcap(coalesce(t.repeat_rule, 'once')) IN ('Once', 'Daily', 'Weekly', 'Monthly', 'Yearly')
                THEN initcap(coalesce(t.repeat_rule, 'once'))
              ELSE 'Once'
            END,
            'event', coalesce(t.mobile_event, ''),
            'advance', coalesce(t.mobile_advance, 0),
            'language', t.announcement_language,
            'announcement_text', t.announcement_text,
            'alarm', CASE
              WHEN x.task_revision = t.revision THEN x.alarm
              WHEN x.alarm IS NOT NULL AND coalesce(t.mobile_event, '') = '' THEN
                x.alarm || jsonb_build_object('followup_at', 0, 'snoozed_until', 0)
              ELSE jsonb_build_object(
                'mode', false,
                'voice', false,
                'spoken_type', false,
                'full_screen', true,
                'followup_at', 0,
                'snoozed_until', 0
              )
            END
          )
      END AS body
    FROM public.task_reminders t
    LEFT JOIN pingmee_v2.personal_alarm_metadata_v4 x
      ON x.reminder_id = t.reminder_id AND x.user_id = who
    WHERE t.sender_user_id = who
      AND t.recipient_user_id = who
      AND t.family_id IS NULL
      AND (t.deleted_at IS NOT NULL OR t.due_at IS NOT NULL)
  ),
  snapshot AS (
    SELECT encode(
      sha256(convert_to(coalesce(string_agg(encode(sha256(convert_to(body::text, 'UTF8')), 'hex'), '' ORDER BY id), ''), 'UTF8')),
      'hex'
    ) AS token
    FROM visible
  ),
  windowed AS (
    SELECT id, body
    FROM visible
    WHERE p_after IS NULL OR id > p_after
    ORDER BY id
    LIMIT lim + 1
  ),
  page AS (
    SELECT id, body
    FROM windowed
    ORDER BY id
    LIMIT lim
  )
  SELECT jsonb_build_object(
    'tasks', coalesce((SELECT jsonb_agg(body ORDER BY id) FROM page), '[]'::jsonb),
    'snapshot_token', (SELECT token FROM snapshot),
    'complete', (SELECT count(*) FROM windowed) <= lim,
    'next_cursor', CASE
      WHEN (SELECT count(*) FROM windowed) > lim THEN (SELECT id FROM page ORDER BY id DESC LIMIT 1)
      ELSE NULL
    END
  ) INTO result;

  RETURN result;
END
$function$;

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

-- Public RPC wrappers (security invoker; intentionally retain existing defaults).
CREATE OR REPLACE FUNCTION public.pingmee_account_deletion_status()
 RETURNS jsonb
 LANGUAGE sql
 SET search_path TO ''
AS $function$ SELECT pingmee_account_private.deletion_status(); $function$;

CREATE OR REPLACE FUNCTION public.pingmee_read_personal_tasks_v4(p_after uuid DEFAULT NULL::uuid, p_limit integer DEFAULT 100)
 RETURNS jsonb
 LANGUAGE sql
 SET search_path TO ''
AS $function$ SELECT pingmee_v2.read_personal_tasks_v4(p_after,p_limit) $function$;

CREATE OR REPLACE FUNCTION public.pingmee_register_push_device(installation_id uuid, fcm_token text)
 RETURNS void
 LANGUAGE sql
 SET search_path TO ''
AS $function$
 select pingmee_push_private.register_device(installation_id,fcm_token);
$function$;

CREATE OR REPLACE FUNCTION public.pingmee_task_icon_catalog()
 RETURNS jsonb
 LANGUAGE sql
 STABLE
 SET search_path TO ''
AS $function$
 select jsonb_build_object(
 'revision', md5(string_agg(icon_key||':'||md5(image_webp),',' order by icon_key collate "C")),
 'icons', coalesce(jsonb_object_agg(icon_key,replace(encode(image_webp,'base64'),chr(10),'')), '{}'::jsonb))
 from public.pingmee_task_icons;
$function$;

CREATE OR REPLACE FUNCTION public.pingmee_unregister_push_device(installation_id uuid)
 RETURNS void
 LANGUAGE sql
 SET search_path TO ''
AS $function$
 select pingmee_push_private.unregister_device(installation_id);
$function$;

CREATE OR REPLACE FUNCTION public.pingmee_write_personal_task_v4(p_id uuid, p_revision bigint, p_mutation uuid, p_operation text, p_task jsonb DEFAULT NULL::jsonb)
 RETURNS jsonb
 LANGUAGE sql
 SET search_path TO ''
AS $function$ SELECT pingmee_v2.write_personal_task_v4(p_id,p_revision,p_mutation,p_operation,p_task) $function$;

-- Explicit original EXECUTE grants. No default PUBLIC execute or new privileges.
alter function pingmee_account_private.deletion_status() owner to postgres;
revoke all on function pingmee_account_private.deletion_status() from public, anon, authenticated, service_role;
grant execute on function pingmee_account_private.deletion_status() to authenticated;

alter function pingmee_push_private.register_device(uuid, text) owner to postgres;
revoke all on function pingmee_push_private.register_device(uuid, text) from public, anon, authenticated, service_role;
grant execute on function pingmee_push_private.register_device(uuid, text) to authenticated;

alter function pingmee_push_private.unregister_device(uuid) owner to postgres;
revoke all on function pingmee_push_private.unregister_device(uuid) from public, anon, authenticated, service_role;
grant execute on function pingmee_push_private.unregister_device(uuid) to authenticated;

alter function pingmee_v2.read_personal_tasks_v4(uuid, integer) owner to postgres;
revoke all on function pingmee_v2.read_personal_tasks_v4(uuid, integer) from public, anon, authenticated, service_role;
grant execute on function pingmee_v2.read_personal_tasks_v4(uuid, integer) to authenticated;

alter function pingmee_v2.write_personal_task_v4(uuid, bigint, uuid, text, jsonb) owner to postgres;
revoke all on function pingmee_v2.write_personal_task_v4(uuid, bigint, uuid, text, jsonb) from public, anon, authenticated, service_role;
grant execute on function pingmee_v2.write_personal_task_v4(uuid, bigint, uuid, text, jsonb) to authenticated;

alter function public.pingmee_account_deletion_status() owner to postgres;
revoke all on function public.pingmee_account_deletion_status() from public, anon, authenticated, service_role;
grant execute on function public.pingmee_account_deletion_status() to authenticated;

alter function public.pingmee_read_personal_tasks_v4(uuid, integer) owner to postgres;
revoke all on function public.pingmee_read_personal_tasks_v4(uuid, integer) from public, anon, authenticated, service_role;
grant execute on function public.pingmee_read_personal_tasks_v4(uuid, integer) to authenticated, service_role;

alter function public.pingmee_register_push_device(uuid, text) owner to postgres;
revoke all on function public.pingmee_register_push_device(uuid, text) from public, anon, authenticated, service_role;
grant execute on function public.pingmee_register_push_device(uuid, text) to service_role, authenticated;

alter function public.pingmee_task_icon_catalog() owner to postgres;
revoke all on function public.pingmee_task_icon_catalog() from public, anon, authenticated, service_role;
grant execute on function public.pingmee_task_icon_catalog() to anon, authenticated, service_role;

alter function public.pingmee_unregister_push_device(uuid) owner to postgres;
revoke all on function public.pingmee_unregister_push_device(uuid) from public, anon, authenticated, service_role;
grant execute on function public.pingmee_unregister_push_device(uuid) to service_role, authenticated;

alter function public.pingmee_write_personal_task_v4(uuid, bigint, uuid, text, jsonb) owner to postgres;
revoke all on function public.pingmee_write_personal_task_v4(uuid, bigint, uuid, text, jsonb) from public, anon, authenticated, service_role;
grant execute on function public.pingmee_write_personal_task_v4(uuid, bigint, uuid, text, jsonb) to authenticated, service_role;

-- Validate function text and effective direct ACLs; normalize only CRLF line endings.
do $verify$
declare item record; found_oid oid; actual_roles text[];
begin
  for item in select * from (values
    ('pingmee_account_private.deletion_status()', '99248416878191b5adfb3d32fba56735', array['authenticated', 'postgres']::text[]),
    ('pingmee_push_private.register_device(uuid, text)', '4f4668116fbffa79ad8e7b1ed19d2572', array['authenticated', 'postgres']::text[]),
    ('pingmee_push_private.unregister_device(uuid)', 'fde07f1b8374a234d9d549e076701f55', array['authenticated', 'postgres']::text[]),
    ('pingmee_v2.read_personal_tasks_v4(uuid, integer)', '5c389773130116c9e2817a81cde90d96', array['authenticated', 'postgres']::text[]),
    ('pingmee_v2.write_personal_task_v4(uuid, bigint, uuid, text, jsonb)', '398621562402901d95953a84e8a87c16', array['authenticated', 'postgres']::text[]),
    ('public.pingmee_account_deletion_status()', '67c3164dfbf1471e8e7ea7f70b97fe8e', array['authenticated', 'postgres']::text[]),
    ('public.pingmee_read_personal_tasks_v4(uuid, integer)', 'ac544ec806352c35f60381e8492e77cd', array['authenticated', 'postgres', 'service_role']::text[]),
    ('public.pingmee_register_push_device(uuid, text)', 'c51fc1a36ebc10d4725f75b71234137a', array['authenticated', 'postgres', 'service_role']::text[]),
    ('public.pingmee_task_icon_catalog()', 'e54ba4a4be6652ce664a81a3facef728', array['anon', 'authenticated', 'postgres', 'service_role']::text[]),
    ('public.pingmee_unregister_push_device(uuid)', '029c5263ed53ee3add47eeb90b422501', array['authenticated', 'postgres', 'service_role']::text[]),
    ('public.pingmee_write_personal_task_v4(uuid, bigint, uuid, text, jsonb)', '79109d38842ed125db422e21003dc309', array['authenticated', 'postgres', 'service_role']::text[])
  ) as v(signature, expected_hash, expected_roles) loop
    found_oid := to_regprocedure(item.signature);
    if found_oid is null or md5(replace(pg_get_functiondef(found_oid), chr(13), '')) <> item.expected_hash then
      raise exception 'RPC definition parity failed: %', item.signature;
    end if;
    select array_agg(case when a.grantee=0 then 'PUBLIC' else pg_get_userbyid(a.grantee)::text end order by case when a.grantee=0 then 'PUBLIC' else pg_get_userbyid(a.grantee)::text end)
      into actual_roles
      from pg_proc p cross join lateral aclexplode(coalesce(p.proacl, acldefault('f', p.proowner))) a
      where p.oid=found_oid and a.privilege_type='EXECUTE';
    if actual_roles is distinct from item.expected_roles then
      raise exception 'RPC permission parity failed: %', item.signature;
    end if;
  end loop;
end
$verify$;

commit;
