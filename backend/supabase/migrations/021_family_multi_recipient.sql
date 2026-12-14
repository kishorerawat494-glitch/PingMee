-- 021_family_multi_recipient.sql
-- Multi-recipient Family Reminders (Assigned To + Also Notify, Completion Modes,
-- Auto-clear on "any_one" completion, and Recipient / Completed-By names).
begin;

alter table public.task_reminders
  add column if not exists family_bundle_id uuid,
  add column if not exists family_bundle_series_id uuid,
  add column if not exists family_role text not null default 'assignee',
  add column if not exists family_completion_mode text not null default 'any_one',
  add column if not exists completed_by_user_id bigint references public.profiles(user_id) on delete set null;

do $$
begin
  if not exists (
    select 1 from pg_constraint
    where conname = 'pingmee_family_role_ck'
      and conrelid = 'public.task_reminders'::regclass
  ) then
    alter table public.task_reminders
      add constraint pingmee_family_role_ck
      check (family_role in ('assignee', 'notify'));
  end if;

  if not exists (
    select 1 from pg_constraint
    where conname = 'pingmee_family_completion_mode_ck'
      and conrelid = 'public.task_reminders'::regclass
  ) then
    alter table public.task_reminders
      add constraint pingmee_family_completion_mode_ck
      check (family_completion_mode in ('any_one', 'everyone'));
  end if;
end $$;

create index if not exists idx_task_reminders_family_bundle
  on public.task_reminders (family_bundle_id)
  where family_bundle_id is not null;

-- Give each recurring occurrence a separate bundle, shared by participants at that due time.
-- Preserve the stable series identifier for independently advanced participants.
create or replace function pingmee_v2.advance_family_occurrences(me bigint) returns void
language plpgsql security definer set search_path='' as $$
declare
  t public.task_reminders;
  now_at timestamptz := statement_timestamp();
  g uuid;
  local_now timestamp;
  step interval;
  n integer;
  next_due timestamptz;
  next_id uuid;
begin
  for g in
    select distinct a.family_id from public.task_reminders a
    where me in (a.sender_user_id, a.recipient_user_id)
      and a.family_anchor is not null
      and a.family_next is null
      and a.deleted_at is null
      and (
        a.status = 'done'
        or (
          a.status = 'active'
          and not exists (
            select 1 from public.task_reminders parent
            where parent.family_next = a.reminder_id
              and parent.status = 'active'
              and parent.deleted_at is null
              and parent.due_at > now_at
          )
        )
      )
    order by a.family_id
  loop
    perform 1 from public.family_groups where family_id = g for update;
    for t in
      select a.* from public.task_reminders a
      join public.family_members s on s.family_id = g and s.relative_id = a.sender_user_id and s.status = 'active'
      join public.family_members b on b.family_id = g and b.relative_id = a.recipient_user_id and b.status = 'active'
      join public.family_reminder_permissions p on p.family_id = g
        and p.sender_user_id = a.sender_user_id
        and p.recipient_user_id = a.recipient_user_id
        and p.revoked_at is null
      where a.family_id = g
        and me in (a.sender_user_id, a.recipient_user_id)
        and a.family_anchor is not null
        and a.family_next is null
        and a.deleted_at is null
        and (
          a.status = 'done'
          or (
            a.status = 'active'
            and not exists (
              select 1 from public.task_reminders parent
              where parent.family_next = a.reminder_id
                and parent.status = 'active'
                and parent.deleted_at is null
                and parent.due_at > now_at
            )
          )
        )
      order by a.reminder_id for update of a
    loop
      local_now := greatest(t.due_at, now_at) at time zone t.time_zone;
      step := case t.repeat_rule
        when 'Daily' then interval '1 day'
        when 'Weekly' then interval '1 week'
        when 'Monthly' then interval '1 month'
        else interval '1 year'
      end;
      n := greatest(1, case t.repeat_rule
        when 'Daily' then local_now::date - t.family_anchor::date
        when 'Weekly' then (local_now::date - t.family_anchor::date) / 7
        when 'Monthly' then (extract(year from local_now) - extract(year from t.family_anchor))::int * 12
          + (extract(month from local_now) - extract(month from t.family_anchor))::int
        else (extract(year from local_now) - extract(year from t.family_anchor))::int
      end);
      loop
        next_due := (t.family_anchor + n * step) at time zone t.time_zone;
        exit when next_due > greatest(t.due_at, now_at);
        n := n + 1;
      end loop;
      next_id := gen_random_uuid();
      insert into public.task_reminders (
        reminder_id, family_id, sender_user_id, recipient_user_id, title, notes,
        due_at, time_zone, reminder_type, category, repeat_rule, input_method,
        family_kind, family_anchor, family_delivery,
        family_announcement_text, family_announcement_language,
        family_bundle_id, family_bundle_series_id, family_role, family_completion_mode
      )
      values (
        next_id, g, t.sender_user_id, t.recipient_user_id, t.title, t.notes,
        next_due, t.time_zone, t.reminder_type, t.category, t.repeat_rule, t.input_method,
        t.family_kind, t.family_anchor, 'sync_pending',
        t.family_announcement_text, t.family_announcement_language,
        case when t.family_bundle_series_id is not null then
          md5('pingmee-family-occurrence-v1:' || t.family_bundle_series_id::text || ':' ||
              extract(epoch from next_due)::text)::uuid
        end, t.family_bundle_series_id, t.family_role, t.family_completion_mode
      );
      update public.task_reminders set family_next = next_id where reminder_id = t.reminder_id;
    end loop;
  end loop;
end $$;

-- Return bundle_id, family_role, completion_mode, recipient_name, and completed_by_name.
create or replace function pingmee_v2.family_announcement_page(p_after uuid, alarm_only boolean) returns jsonb
language plpgsql security definer set search_path='' as $$
declare
  me bigint := pingmee_v2.current_profile_id();
  result jsonb;
begin
  if p_after is null then
    perform pingmee_v2.advance_family_occurrences(me);
  end if;
  select coalesce(jsonb_agg(to_jsonb(page) order by page.id), '[]'::jsonb) into result from (
    select
      a.reminder_id as id,
      a.title,
      coalesce(a.notes, '') as notes,
      a.family_kind as kind,
      a.due_at,
      a.time_zone,
      a.status,
      a.family_announcement_text as announcement_text,
      a.family_announcement_language as announcement_language,
      a.revision,
      coalesce(a.repeat_rule, 'Once') as repeat_rule,
      case
        when not alarm_only and a.status = 'active' and a.family_delivery = 'sync_pending' and a.due_at <= statement_timestamp()
          then 'overdue'
        else a.family_delivery
      end as delivery,
      a.family_schedule_mode as schedule_mode,
      encode(sha256(convert_to(a.reminder_id::text || a.family_id::text, 'UTF8')), 'hex') as task_key,
      case when a.sender_user_id = me then 'sent' else 'received' end as direction,
      nullif(btrim(p.display_name), '') as sender_name,
      case when me = a.recipient_user_id then rel.relation_type end as sender_relation,
      3 as relation_version,
      a.family_bundle_id as bundle_id,
      a.family_role,
      a.family_completion_mode as completion_mode,
      nullif(btrim(rp.display_name), '') as recipient_name,
      nullif(btrim(cb.display_name), '') as completed_by_name
    from public.task_reminders a
    join public.family_members s on s.family_id = a.family_id and s.relative_id = a.sender_user_id and s.status = 'active'
    join public.family_members b on b.family_id = a.family_id and b.relative_id = a.recipient_user_id and b.status = 'active'
    join public.family_reminder_permissions k on k.family_id = a.family_id
      and k.sender_user_id = a.sender_user_id
      and k.recipient_user_id = a.recipient_user_id
      and (k.revoked_at is null or (not alarm_only and a.status in ('cancelled', 'done', 'declined')))
    join public.profiles p on p.user_id = a.sender_user_id
    join public.profiles rp on rp.user_id = a.recipient_user_id
    left join public.profiles cb on cb.user_id = a.completed_by_user_id
    left join public.family_relationships rel on rel.family_id = a.family_id
      and rel.viewer_user_id = me
      and rel.relative_user_id = a.sender_user_id
    where a.family_id is not null
      and a.deleted_at is null
      and a.sender_user_id <> a.recipient_user_id
      and (
        case
          when alarm_only then a.recipient_user_id = me and a.status = 'active'
          else me in (a.sender_user_id, a.recipient_user_id)
            and not pingmee_v2.family_is_preview(a.reminder_id, statement_timestamp())
        end
      )
      and (p_after is null or a.reminder_id > p_after)
    order by a.reminder_id limit 100
  ) page;
  return result;
end $$;

-- Multi-recipient wrapper: handles assign_multi + auto-clears sibling alarms on any_one completion.
create or replace function pingmee_v2.family_multi_recipient(action text, args jsonb) returns jsonb
language plpgsql security definer set search_path='' as $$
declare
  me bigint := pingmee_v2.current_profile_id();
  g uuid;
  bundle_uuid uuid;
  rule text;
  comp_mode text;
  part jsonb;
  part_id uuid;
  part_member text;
  part_role text;
  sub_action text;
  sub_args jsonb;
  sub_res jsonb;
  created jsonb := '[]'::jsonb;
  seen_members text[] := array[]::text[];
  seen_ids uuid[] := array[]::uuid[];
  prior_task public.task_reminders;
  existing_count integer;
  member_user_id bigint;
  requested_bundle uuid;
  rid uuid;
  done_row public.task_reminders;
  result jsonb;
begin
  if action is null or jsonb_typeof(args) is distinct from 'object' or octet_length(args::text) > 16384 then
    raise invalid_parameter_value;
  end if;

  if action = 'assign_multi' then
    g := (args->>'group_id')::uuid;
    requested_bundle := coalesce(nullif(args->>'bundle_id', '')::uuid, gen_random_uuid());
    -- Namespace a caller-supplied id by the authenticated sender and family.
    bundle_uuid := md5('pingmee-family-bundle-v1:' || me::text || ':' || g::text || ':' || requested_bundle::text)::uuid;
    rule := coalesce(nullif(args->>'repeat_rule', ''), 'Once');
    comp_mode := coalesce(nullif(args->>'completion_mode', ''), 'any_one');

    if rule not in ('Once', 'Daily', 'Weekly', 'Monthly', 'Yearly') then
      raise invalid_parameter_value;
    end if;
    if comp_mode not in ('any_one', 'everyone') then
      raise invalid_parameter_value;
    end if;
    if jsonb_typeof(args->'participants') is distinct from 'array'
       or jsonb_array_length(args->'participants') not between 1 and 20 then
      raise invalid_parameter_value;
    end if;

    if not exists (select 1 from jsonb_array_elements(args->'participants') p(value)
                   where coalesce(nullif(p.value->>'role', ''), 'assignee') = 'assignee') then
      raise invalid_parameter_value using message = 'At least one assignee is required';
    end if;
    perform 1 from public.family_groups where family_id = g for update;
    if not found or not exists (select 1 from public.family_members m
      where m.family_id=g and m.relative_id=me and m.status='active') then
      raise insufficient_privilege;
    end if;
    select count(*) into existing_count from public.task_reminders t
      where t.family_id=g and t.sender_user_id=me and t.family_bundle_id=bundle_uuid;
    if existing_count <> 0 and existing_count <> jsonb_array_length(args->'participants') then
      raise invalid_parameter_value using message = 'Bundle participant set changed';
    end if;
    sub_action := case when rule = 'Once' then 'assign' else 'assign_series' end;

    for part in select value from jsonb_array_elements(args->'participants') loop
      if jsonb_typeof(part) is distinct from 'object' then
        raise invalid_parameter_value;
      end if;
      part_id := (part->>'id')::uuid;
      part_member := nullif(btrim(coalesce(part->>'member_id', '')), '')::uuid::text;
      part_role := coalesce(nullif(part->>'role', ''), 'assignee');

      if part_id is null or part_member is null or part_role not in ('assignee', 'notify') then
        raise invalid_parameter_value;
      end if;
      if part_member = any(seen_members) or part_id = any(seen_ids) then
        raise invalid_parameter_value;
      end if;
      seen_members := array_append(seen_members, part_member);
      seen_ids := array_append(seen_ids, part_id);

      select p.user_id into member_user_id from public.profiles p
        join public.family_members m on m.relative_id=p.user_id and m.family_id=g and m.status='active'
        where p.uuid=part_member::uuid and p.user_id<>me;
      if not found then raise insufficient_privilege; end if;
      perform 1 from public.family_reminder_permissions k
        where k.family_id=g and k.sender_user_id=me and k.recipient_user_id=member_user_id
          and k.revoked_at is null for share;
      if not found then raise insufficient_privilege; end if;

      select * into prior_task from public.task_reminders t where t.reminder_id=part_id for update;
      if found then
        -- An existing task can only be an exact retry of this bundle, never re-parented.
        if existing_count=0 or prior_task.family_id is distinct from g
           or prior_task.sender_user_id is distinct from me
           or prior_task.recipient_user_id is distinct from member_user_id
           or prior_task.family_bundle_id is distinct from bundle_uuid
           or prior_task.family_bundle_series_id is distinct from bundle_uuid
           or prior_task.family_role is distinct from part_role
           or prior_task.family_completion_mode is distinct from comp_mode
           or prior_task.status<>'active' or prior_task.deleted_at is not null
           or prior_task.family_announcement_text is distinct from nullif(btrim(args->'announcement'->>'text'),'')
           or prior_task.family_announcement_language is distinct from args->'announcement'->>'language' then
          raise invalid_parameter_value using message = 'Bundle or task ID conflict';
        end if;
      elsif existing_count<>0 then
        raise invalid_parameter_value using message = 'Bundle participant set changed';
      end if;

      sub_args := jsonb_build_object(
        'group_id', g::text,
        'member_id', part_member,
        'id', part_id::text,
        'title', args->>'title',
        'notes', coalesce(args->>'notes', ''),
        'kind', 'reminder',
        'due_at', args->>'due_at',
        'time_zone', args->>'time_zone'
      );
      if sub_action = 'assign_series' then
        sub_args := sub_args || jsonb_build_object('repeat_rule', rule);
      end if;
      if args ? 'announcement' and jsonb_typeof(args->'announcement') <> 'null' then
        sub_args := sub_args || jsonb_build_object('announcement', args->'announcement');
      end if;

      sub_res := pingmee_v2.family_with_lookahead(sub_action, sub_args);
      if (sub_res->>'ok')::boolean is not true then
        raise invalid_parameter_value using message = 'Participant assignment unavailable';
      end if;

      update public.task_reminders
      set family_bundle_id = bundle_uuid,
          family_bundle_series_id = bundle_uuid,
          family_role = part_role,
          family_completion_mode = comp_mode
      where reminder_id = part_id
        and family_id = g
        and sender_user_id = me
        and recipient_user_id = member_user_id;
      if not found then raise invalid_parameter_value; end if;

      created := created || jsonb_build_array(
        jsonb_build_object(
          'id', part_id,
          'member_id', part_member,
          'role', part_role,
          'revision', (sub_res->>'revision')::bigint,
          'status', 'active'
        )
      );
    end loop;

    return jsonb_build_object(
      'ok', true,
      'bundle_id', bundle_uuid,
      'completion_mode', comp_mode,
      'created', created
    );
  end if;

  result := pingmee_v2.family_with_lookahead(action, args);

  if action in ('done', 'alarm_done')
     and (result->>'applied')::boolean is true then
    rid := nullif(args->>'id', '')::uuid;
    if rid is not null then
      select * into done_row from public.task_reminders
      where reminder_id = rid and recipient_user_id = me;

      if found and done_row.status = 'done' then
        update public.task_reminders
        set completed_by_user_id = coalesce(completed_by_user_id, me)
        where reminder_id = rid;

        if done_row.family_bundle_id is not null
           and done_row.family_completion_mode = 'any_one'
           and done_row.family_role = 'assignee' then
          update public.task_reminders
          set status = 'done',
              completed_at = statement_timestamp(),
              family_schedule_mode = null,
              completed_by_user_id = me,
              revision = revision + 1,
              updated_at = statement_timestamp()
          where family_bundle_id = done_row.family_bundle_id
            and family_id = done_row.family_id
            and sender_user_id = done_row.sender_user_id
            and due_at = done_row.due_at
            and family_bundle_series_id = done_row.family_bundle_series_id
            and family_completion_mode = 'any_one'
            and reminder_id <> rid
            and status = 'active'
            and deleted_at is null;
        end if;
      end if;
    end if;
  end if;

  return result;
end $$;

revoke all on function pingmee_v2.family_multi_recipient(text, jsonb) from public, anon, authenticated, service_role;
grant execute on function pingmee_v2.family_multi_recipient(text, jsonb) to authenticated;

create or replace function public.pingmee_family_app_v2(action text, args jsonb default '{}'::jsonb)
returns jsonb language sql set search_path='' as $$
  select pingmee_v2.family_multi_recipient(action, args)
$$;

commit;
