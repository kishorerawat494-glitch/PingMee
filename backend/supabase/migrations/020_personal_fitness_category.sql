-- Additive migration: preserve 'fitness' category in read_personal_tasks_v4 fallback.
-- Safe to re-run; preserves existing signature, SECURITY DEFINER, search_path, and grants.
begin;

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

commit;
