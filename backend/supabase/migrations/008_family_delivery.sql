BEGIN;

-- Requires the deployed WS02 task/consent/push contract. Roll back on a drifted baseline.
DO $$
BEGIN
 IF to_regprocedure('pingmee_v2.family_ws02(text,jsonb)') IS NULL
 OR to_regprocedure('pingmee_v2.family_app_ws02_legacy(text,jsonb)') IS NULL
 OR to_regprocedure('pingmee_v2.current_profile_id()') IS NULL
 OR to_regprocedure('pingmee_push_private.queue_changed_family_assignment()') IS NULL
 OR NOT EXISTS(SELECT 1 FROM pg_catalog.pg_trigger
 WHERE tgrelid='public.task_reminders'::regclass AND tgname='pingmee_ws02_family_change_signal' AND tgenabled IN ('O','A')
 AND tgfoid='pingmee_push_private.queue_changed_family_assignment()'::regprocedure)
 THEN RAISE EXCEPTION 'Phase 2D requires deployed Family WS02 and its outbox trigger'; END IF;
END $$;

ALTER TABLE public.task_reminders ADD COLUMN family_schedule_mode text,
 ADD CONSTRAINT family_schedule_mode_ck CHECK(family_schedule_mode IS NULL OR
 (family_id IS NOT NULL AND family_delivery='scheduled' AND family_schedule_mode IN ('exact','inexact'))) NOT VALID;
ALTER TABLE public.task_reminders VALIDATE CONSTRAINT family_schedule_mode_ck;

-- Keep previous group/invite/membership behavior without making it a public bypass.
ALTER FUNCTION pingmee_v2.family_ws02(text,jsonb) RENAME TO family_ws02_before_delivery_v3;
REVOKE ALL ON FUNCTION pingmee_v2.family_ws02_before_delivery_v3(text,jsonb) FROM PUBLIC,anon,authenticated,service_role;
REVOKE ALL ON FUNCTION pingmee_v2.family_app_ws02_legacy(text,jsonb) FROM PUBLIC,anon,authenticated,service_role;

CREATE FUNCTION pingmee_v2.family_ws02(action text,args jsonb)
RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path TO '' SET timezone TO 'UTC'
AS $function$
DECLARE
 me bigint := pingmee_v2.current_profile_id();
 rid uuid; wanted_rev bigint; action_group uuid; r public.task_reminders%ROWTYPE; now_at timestamptz := statement_timestamp();
 d text; mode text; saved_status text; id_text text; due timestamptz; zone text; title_value text; notes_value text;
 task jsonb; applied boolean;
BEGIN
 IF action IS NULL OR pg_catalog.jsonb_typeof(args) IS DISTINCT FROM 'object' OR pg_catalog.octet_length(args::text)>8192
 THEN RAISE invalid_parameter_value; END IF;
 IF action IN ('list_alarm_tasks','list_tasks','get_task','task_info') THEN
  IF action='list_alarm_tasks' THEN rid:=nullif(args->>'after_id','')::uuid;
  ELSIF action IN ('get_task','task_info') THEN
   rid:=(args->>'id')::uuid;
   IF rid IS NULL OR coalesce(args->>'task_key','') !~ '^[0-9a-f]{64}$' THEN RAISE invalid_parameter_value; END IF;
  END IF;
  SELECT coalesce(
    CASE WHEN action='list_alarm_tasks' THEN jsonb_agg(to_jsonb(q) ORDER BY q.id)
         ELSE jsonb_agg(to_jsonb(q) ORDER BY q.due_at,q.id) END,'[]'::jsonb)
  INTO task
  FROM (
   SELECT a.reminder_id AS id,a.title,coalesce(a.notes,'') AS notes,a.family_kind AS kind,a.due_at,a.time_zone,a.status,a.revision,
      CASE WHEN action='list_tasks' AND a.family_delivery='sync_pending' AND a.status='active' AND a.due_at<=now_at THEN 'overdue' ELSE a.family_delivery END AS delivery,
      a.family_schedule_mode AS schedule_mode,
      encode(sha256(convert_to(a.reminder_id::text||a.family_id::text,'UTF8')),'hex') AS task_key,
      CASE WHEN a.sender_user_id=me THEN 'sent' ELSE 'received' END AS direction,
      nullif(btrim(p.display_name),'') AS sender_name,
      CASE WHEN me=a.recipient_user_id THEN rel.relation_type END AS sender_relation,
      CASE WHEN me=a.sender_user_id THEN rel.relation_type END AS recipient_relation,
      3 AS relation_version
   FROM public.task_reminders a
   JOIN public.family_members s ON s.family_id=a.family_id AND s.relative_id=a.sender_user_id AND s.status='active'
   JOIN public.family_members b ON b.family_id=a.family_id AND b.relative_id=a.recipient_user_id AND b.status='active'
   JOIN public.family_reminder_permissions k ON k.family_id=a.family_id AND k.sender_user_id=a.sender_user_id AND k.recipient_user_id=a.recipient_user_id
        AND (k.revoked_at IS NULL OR (a.status IN ('cancelled','done','declined') AND action<>'list_alarm_tasks'))
   JOIN public.profiles p ON p.user_id=a.sender_user_id
   LEFT JOIN public.family_relationships rel ON rel.family_id=a.family_id AND rel.viewer_user_id=me
        AND rel.relative_user_id=CASE WHEN a.recipient_user_id=me THEN a.sender_user_id ELSE a.recipient_user_id END
   WHERE a.family_id IS NOT NULL AND a.deleted_at IS NULL AND a.sender_user_id<>a.recipient_user_id
    AND CASE WHEN action='list_alarm_tasks' THEN
          a.recipient_user_id=me AND a.status='active' AND (rid IS NULL OR a.reminder_id>rid)
         WHEN action IN ('get_task','task_info') THEN
          me IN (a.sender_user_id,a.recipient_user_id) AND a.reminder_id=rid
          AND encode(sha256(convert_to(a.reminder_id::text||a.family_id::text,'UTF8')),'hex')=args->>'task_key'
         ELSE me IN (a.sender_user_id,a.recipient_user_id) END
   ORDER BY CASE WHEN action='list_alarm_tasks' THEN NULL ELSE a.due_at END DESC,a.reminder_id
   LIMIT CASE WHEN action='list_alarm_tasks' THEN 100 WHEN action='list_tasks' THEN 500 ELSE 1 END
  ) q;
  IF action='task_info' THEN
   IF jsonb_array_length(task)=0 THEN RAISE insufficient_privilege USING MESSAGE='Task unavailable'; END IF;
   RETURN jsonb_build_object('set_by',coalesce(task->0->>'sender_name','Family member'),'kind',task->0->'kind',
     'relation',task->0->'sender_relation','sender_relation',task->0->'sender_relation',
     'recipient_relation',task->0->'recipient_relation','relation_version',3);
  END IF;
  RETURN task;
 END IF;
 IF action IN ('assign','edit','reschedule') AND (action<>'edit' OR args ? 'due_at') THEN
  IF jsonb_typeof(args->'due_at') IS DISTINCT FROM 'string'
   OR (args->>'due_at') !~ '^[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}([.][0-9]{1,9})?(Z|[+-][0-9]{2}:[0-9]{2})$'
  THEN RAISE invalid_parameter_value; END IF;
  due:=(args->>'due_at')::timestamptz;
  zone:=args->>'time_zone';
  IF NOT isfinite(due) OR due<=now_at OR NOT EXISTS(SELECT 1 FROM pg_catalog.pg_timezone_names WHERE name=zone)
  THEN RAISE invalid_parameter_value; END IF;
 ELSIF action='edit' AND args ? 'time_zone' THEN RAISE invalid_parameter_value;
 END IF;
 IF action NOT IN ('delivery','alarm_done','done','decline','cancel','edit','reschedule') THEN
  RETURN pingmee_v2.family_ws02_before_delivery_v3(action,args);
 END IF;
 rid:=(args->>'id')::uuid;
 id_text:=args->>'task_key';
 wanted_rev:=(args->>'revision')::bigint;
 IF rid IS NULL OR wanted_rev IS NULL OR wanted_rev<1 OR coalesce(id_text,'') !~ '^[0-9a-f]{64}$'
 THEN RAISE invalid_parameter_value; END IF;
 IF action='delivery' THEN
  d:=args->>'delivery'; mode:=args->>'schedule_mode';
  IF d IS NULL OR d NOT IN ('scheduled','alerts_off','overdue') OR
     mode IS NOT NULL AND (mode NOT IN ('exact','inexact') OR d<>'scheduled')
  THEN RAISE invalid_parameter_value; END IF;
 END IF;
 -- Serialize against the same group lock used by Family membership/consent actions.
 SELECT x.family_id INTO action_group FROM public.task_reminders x
  WHERE x.reminder_id=rid AND x.family_id IS NOT NULL AND x.deleted_at IS NULL
  AND x.sender_user_id<>x.recipient_user_id AND (
   (action IN ('cancel','edit','reschedule') AND x.sender_user_id=me) OR
   (action IN ('delivery','alarm_done','done','decline') AND x.recipient_user_id=me))
  AND encode(sha256(convert_to(x.reminder_id::text||x.family_id::text,'UTF8')),'hex')=id_text;
 IF FOUND THEN
  PERFORM 1 FROM public.family_groups f WHERE f.family_id=action_group FOR UPDATE;
  SELECT x.* INTO r FROM public.task_reminders x WHERE x.reminder_id=rid AND x.family_id=action_group
   AND x.deleted_at IS NULL
   AND ((action IN ('cancel','edit','reschedule') AND x.sender_user_id=me) OR
        (action IN ('delivery','alarm_done','done','decline') AND x.recipient_user_id=me))
   AND EXISTS(SELECT 1 FROM public.family_members f WHERE f.family_id=x.family_id AND f.relative_id=x.sender_user_id AND f.status='active')
   AND EXISTS(SELECT 1 FROM public.family_members f WHERE f.family_id=x.family_id AND f.relative_id=x.recipient_user_id AND f.status='active')
   AND EXISTS(SELECT 1 FROM public.family_reminder_permissions p WHERE p.family_id=x.family_id AND p.sender_user_id=x.sender_user_id AND p.recipient_user_id=x.recipient_user_id AND p.revoked_at IS NULL)
  FOR UPDATE OF x;
 END IF;
 IF r.reminder_id IS NULL OR r.status<>'active' OR r.revision<>wanted_rev THEN
  IF action IN ('delivery','alarm_done') THEN RETURN jsonb_build_object('ok',true,'applied',false); END IF;
  RAISE insufficient_privilege USING MESSAGE='Task unavailable or changed';
 END IF;
 -- Row locks also cover a permission or member changed outside this Family RPC.
 PERFORM 1 FROM public.family_reminder_permissions k
  JOIN public.family_members s ON s.family_id=k.family_id AND s.relative_id=k.sender_user_id
  JOIN public.family_members b ON b.family_id=k.family_id AND b.relative_id=k.recipient_user_id
  WHERE k.family_id=r.family_id AND k.sender_user_id=r.sender_user_id AND k.recipient_user_id=r.recipient_user_id
   AND k.revoked_at IS NULL AND s.status='active' AND b.status='active'
  FOR SHARE OF k,s,b;
 IF NOT FOUND THEN
  IF action IN ('delivery','alarm_done') THEN RETURN jsonb_build_object('ok',true,'applied',false); END IF;
  RAISE insufficient_privilege USING MESSAGE='Task unavailable or changed';
 END IF;
 IF action='delivery' THEN
  IF (d='overdue' AND r.due_at>now_at) OR (d='scheduled' AND r.due_at<=now_at) THEN
   RETURN jsonb_build_object('ok',true,'applied',false);
  END IF;
  -- An old client without schedule mode must not erase a current device's exactness.
  IF d='scheduled' AND mode IS NULL AND r.family_delivery=d THEN mode:=r.family_schedule_mode; END IF;
  applied:=ROW(r.family_delivery,r.family_schedule_mode) IS DISTINCT FROM ROW(d,mode);
  IF applied THEN
   UPDATE public.task_reminders SET family_delivery=d,family_schedule_mode=mode,updated_at=now_at WHERE reminder_id=rid;
  END IF;
  RETURN jsonb_build_object('ok',true,'applied',applied,'revision',wanted_rev,'delivery',d,'schedule_mode',mode);
 END IF;
 IF action IN ('cancel','done','decline','alarm_done') THEN
  saved_status:=CASE action WHEN 'cancel' THEN 'cancelled' WHEN 'decline' THEN 'declined' ELSE 'done' END;
  UPDATE public.task_reminders SET status=saved_status,completed_at=CASE WHEN saved_status='done' THEN now_at END,
   family_schedule_mode=NULL,revision=revision+1,updated_at=now_at WHERE reminder_id=rid;
  RETURN jsonb_build_object('ok',true,'applied',true,'revision',wanted_rev+1);
 END IF;
 IF (args ? 'title' AND jsonb_typeof(args->'title') IS DISTINCT FROM 'string')
 OR (args ? 'notes' AND jsonb_typeof(args->'notes') IS DISTINCT FROM 'string')
 THEN RAISE invalid_parameter_value; END IF;
 title_value:=coalesce(btrim(args->>'title'),r.title);
 notes_value:=coalesce(args->>'notes',r.notes,'');
 IF char_length(title_value) NOT BETWEEN 1 AND 120 OR char_length(notes_value)>1000 THEN RAISE invalid_parameter_value; END IF;
 due:=coalesce(due,r.due_at); zone:=coalesce(zone,r.time_zone);
 IF due<=now_at THEN RAISE invalid_parameter_value; END IF;
 IF ROW(title_value,notes_value,due,zone) IS NOT DISTINCT FROM ROW(r.title,coalesce(r.notes,''),r.due_at,r.time_zone)
 THEN RETURN jsonb_build_object('ok',true,'applied',false,'revision',wanted_rev); END IF;
 -- WS02 trigger sees revision change even on a title/notes-only edit. The FCM worker
 -- still emits only the generic family_sync signal and no task or relation data.
 UPDATE public.task_reminders SET title=title_value,notes=notes_value,due_at=due,time_zone=zone,
  family_delivery='sync_pending',family_schedule_mode=NULL,revision=revision+1,updated_at=now_at
 WHERE reminder_id=rid;
 RETURN jsonb_build_object('ok',true,'applied',true,'revision',wanted_rev+1);
END $function$;

REVOKE ALL ON FUNCTION pingmee_v2.family_ws02(text,jsonb) FROM PUBLIC,anon,authenticated,service_role;
GRANT EXECUTE ON FUNCTION pingmee_v2.family_ws02(text,jsonb) TO authenticated;
CREATE OR REPLACE FUNCTION pingmee_v2.family_app(action text,args jsonb)
 RETURNS jsonb LANGUAGE sql SET search_path TO '' AS $$ SELECT pingmee_v2.family_ws02(action,args) $$;
CREATE OR REPLACE FUNCTION public.pingmee_family_app_v2(action text,args jsonb DEFAULT '{}'::jsonb)
 RETURNS jsonb LANGUAGE sql SET search_path TO '' AS $$ SELECT pingmee_v2.family_ws02(action,args) $$;
REVOKE ALL ON FUNCTION public.pingmee_family_app_v2(text,jsonb) FROM PUBLIC,anon,authenticated,service_role;
GRANT EXECUTE ON FUNCTION public.pingmee_family_app_v2(text,jsonb) TO authenticated;
COMMIT;
