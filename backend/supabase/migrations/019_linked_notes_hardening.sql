-- 019_linked_notes_hardening.sql
-- Additive hardening migration for Notes & To-do linked_note RPCs (builds on 011_linked_notes.sql).
-- Resolves:
--   1. Raises JSON payload cap from 8,192 to 16,384 bytes so 100-item multi-byte Unicode/Hindi/emoji checklists do not fail with HTTP 400.
--   2. Requires `title` to be a non-null JSON string <= 120 chars (fixes NULL length() bypass).
--   3. Rejects carriage return (chr(13)) in checklist item text so content and checklist_items cannot desync.
--   4. Explicitly restricts EXECUTE permissions on public wrapper RPCs to `authenticated` only.

begin;

create or replace function pingmee_v2.write_linked_note(p_op text, p_data jsonb)
returns jsonb
language plpgsql
security definer
set search_path = ''
set timezone = 'UTC'
as $$
declare
  who bigint := pingmee_v2.current_profile_id();
  rid uuid := (p_data->>'id')::uuid;
  mid uuid := (p_data->>'mutation_id')::uuid;
  prior public.quick_notes%rowtype;
  expected timestamptz := (p_data->>'expected_updated_at')::timestamptz;
  stamp timestamptz;
  h bytea;
  seen bytea;
  linked uuid;
  kind text;
  body text;
  items jsonb;
  entry jsonb;
begin
  if p_op is null
    or p_op not in ('save_linked_note', 'delete_linked_note')
    or rid is null
    or mid is null
    or jsonb_typeof(p_data) is distinct from 'object'
    or octet_length(p_data::text) > 16384
  then
    raise invalid_parameter_value;
  end if;

  h := sha256(convert_to(jsonb_build_array(p_op, p_data)::text, 'UTF8'));
  perform pg_advisory_xact_lock(hashtextextended('utility-v3:mutation:' || who || ':' || mid, 0));

  select request_hash, acknowledged_at
    into seen, stamp
    from pingmee_v2.utility_mutation_receipts_v3
   where user_id = who and mutation_id = mid;

  if found then
    if seen <> h then
      raise invalid_parameter_value;
    end if;
  else
    perform pg_advisory_xact_lock(hashtextextended('utility-v3:record:note:' || rid, 0));
    select * into prior from public.quick_notes where id = rid and user_id = who for update;

    if prior.updated_at is distinct from expected
      or prior.deleted_at is not null
      or (prior.id is null and p_op = 'delete_linked_note')
      or exists (
        select 1 from pingmee_v2.utility_tombstones_v3
         where user_id = who and kind = 'note' and record_id = rid
      )
    then
      return jsonb_build_object('ok', false, 'conflict', true);
    end if;

    stamp := greatest(clock_timestamp(), prior.updated_at + interval '1 microsecond');

    if p_op = 'delete_linked_note' then
      update public.quick_notes
         set updated_at = stamp, deleted_at = stamp
       where id = rid and user_id = who;
      insert into pingmee_v2.utility_tombstones_v3(user_id, kind, record_id, deleted_at)
      values (who, 'note', rid, stamp);
    else
      linked := (p_data->>'reminder_id')::uuid;
      if linked is not null then
        perform 1
          from public.task_reminders
         where reminder_id = linked
           and sender_user_id = who
           and recipient_user_id = who
           and family_id is null
           and deleted_at is null
         for share;
        if not found then
          return jsonb_build_object('ok', false, 'link_unavailable', true);
        end if;
      end if;

      kind := p_data->>'note_type';
      body := p_data->>'content';
      items := nullif(p_data->'checklist_items', 'null'::jsonb);

      if kind is null
        or kind not in ('note', 'checklist')
        or jsonb_typeof(p_data->'title') is distinct from 'string'
        or char_length(p_data->>'title') > 120
        or jsonb_typeof(p_data->'content') is distinct from 'string'
        or char_length(btrim(body)) < 1
        or char_length(body) > 500
        or (kind = 'note' and items is not null)
      then
        raise invalid_parameter_value;
      end if;

      if kind = 'checklist' then
        if jsonb_typeof(items) is distinct from 'array'
          or jsonb_array_length(items) not between 1 and 100
        then
          raise invalid_parameter_value;
        end if;

        for entry in select value from jsonb_array_elements(items) loop
          if jsonb_typeof(entry->'text') is distinct from 'string'
            or length(btrim(entry->>'text')) = 0
            or jsonb_typeof(entry->'checked') is distinct from 'boolean'
            or position(chr(10) in entry->>'text') > 0
            or position(chr(13) in entry->>'text') > 0
            or (entry - 'text' - 'checked') <> '{}'::jsonb
          then
            raise invalid_parameter_value;
          end if;
        end loop;

        if body is distinct from (
          select string_agg(e->>'text', chr(10) order by ord)
            from jsonb_array_elements(items) with ordinality as a(e, ord)
        ) then
          raise invalid_parameter_value;
        end if;
      end if;

      insert into public.quick_notes as q(id, user_id, title, content, note_type, checklist_items, reminder_id, updated_at)
      values (rid, who, p_data->>'title', body, kind, items, linked, stamp)
      on conflict (id) do update
        set title = excluded.title,
            content = excluded.content,
            note_type = excluded.note_type,
            checklist_items = excluded.checklist_items,
            reminder_id = excluded.reminder_id,
            updated_at = stamp
      where q.user_id = who and q.deleted_at is null and q.updated_at = expected;

      if not found then
        return jsonb_build_object('ok', false, 'conflict', true);
      end if;
    end if;

    insert into pingmee_v2.utility_mutation_receipts_v3(user_id, mutation_id, request_hash, acknowledged_at)
    values (who, mid, h, stamp);
  end if;

  return jsonb_build_object(
    'ok', true,
    'receipt_version', 3,
    'owner', auth.uid(),
    'record_id', rid,
    'mutation_id', mid,
    'operation', p_op,
    'updated_at', stamp
  );
end
$$;

revoke all on function pingmee_v2.write_linked_note(text, jsonb) from public, anon, authenticated, service_role;
grant execute on function pingmee_v2.write_linked_note(text, jsonb) to authenticated;

revoke all on function public.pingmee_read_mobile_utilities_v3(text, uuid, integer) from public, anon, authenticated, service_role;
grant execute on function public.pingmee_read_mobile_utilities_v3(text, uuid, integer) to authenticated;

revoke all on function public.pingmee_mobile_utility_mutation_v3(text, jsonb) from public, anon, authenticated, service_role;
grant execute on function public.pingmee_mobile_utility_mutation_v3(text, jsonb) to authenticated;

commit;
