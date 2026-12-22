-- Staging only. Adds explicit 1-to-1 acceptance without changing delivery or legacy alarms.
-- Existing occurrences are not backfilled. New eligible occurrences/revisions start pending.
begin;
create schema pingmee_family_acceptance_private;
revoke all on schema pingmee_family_acceptance_private from public, anon, authenticated, service_role;

create table pingmee_family_acceptance_private.responses (
    reminder_id uuid not null references public.task_reminders(reminder_id) on delete cascade,
    revision bigint not null check (revision > 0),
    due_at timestamptz not null,
    sender_auth_id uuid not null references auth.users(id) on delete cascade,
    recipient_auth_id uuid not null references auth.users(id) on delete cascade,
    acceptance_status text not null default 'pending'
        check (acceptance_status in ('pending', 'accepted', 'rejected')),
    responded_at timestamptz,
    primary key (reminder_id, revision, due_at),
    check (sender_auth_id <> recipient_auth_id),
    check ((acceptance_status = 'pending') = (responded_at is null))
);
create index responses_sender_auth_id_idx
 on pingmee_family_acceptance_private.responses(sender_auth_id);
create index responses_recipient_auth_id_idx
 on pingmee_family_acceptance_private.responses(recipient_auth_id);
alter table pingmee_family_acceptance_private.responses enable row level security;
revoke all on table pingmee_family_acceptance_private.responses from public, anon, authenticated, service_role;

create function pingmee_family_acceptance_private.init_response() returns trigger
language plpgsql security definer set search_path = '' as $$
begin
    -- assign_multi first creates a provisional row, then labels it a bundle participant
    -- in the same transaction. Never persist an acceptance prompt for that participant.
    if tg_op = 'UPDATE' and (new.family_bundle_id is not null
        or new.family_bundle_series_id is not null or new.family_role is distinct from 'assignee') then
        delete from pingmee_family_acceptance_private.responses
         where reminder_id = new.reminder_id and acceptance_status = 'pending';
        return new;
    end if;
    if new.family_id is null or new.deleted_at is not null
        or new.status is distinct from 'active' or new.due_at <= clock_timestamp()
        or new.sender_user_id is null or new.recipient_user_id is null
        or new.sender_user_id = new.recipient_user_id
        or new.family_bundle_id is not null or new.family_bundle_series_id is not null
        or new.family_role is distinct from 'assignee' then
        return new;
    end if;
    if tg_op = 'UPDATE' then
        -- No legacy backfill from recipient delivery receipts, status noise, or unchanged revisions.
        if new.revision is not distinct from old.revision then
            return new;
        end if;
    end if;
    insert into pingmee_family_acceptance_private.responses (
        reminder_id, revision, due_at, sender_auth_id, recipient_auth_id
    )
    select new.reminder_id, new.revision, new.due_at, sender.uuid, recipient.uuid
    from public.profiles sender
    join auth.users su on su.id = sender.uuid and su.deleted_at is null and su.is_anonymous is false
    join public.profiles recipient on recipient.user_id = new.recipient_user_id
    join auth.users ru on ru.id = recipient.uuid and ru.deleted_at is null and ru.is_anonymous is false
    where sender.user_id = new.sender_user_id
    on conflict (reminder_id, revision, due_at) do nothing;
    return new;
end;
$$;
revoke all on function pingmee_family_acceptance_private.init_response() from public, anon, authenticated, service_role;
create trigger pingmee_zz_family_acceptance_init
after insert or update of revision, due_at, family_bundle_id, family_bundle_series_id, family_role
on public.task_reminders
for each row execute function pingmee_family_acceptance_private.init_response();

create function public.pingmee_family_acceptance_v1(
    p_id uuid,
    p_revision bigint,
    p_action text default 'read'
) returns jsonb
language plpgsql security definer set search_path = '' as $$
declare
    actor uuid := auth.uid();
    target_group uuid;
    target pingmee_family_acceptance_private.responses%rowtype;
    desired text;
begin
    if p_id is null or p_revision is null or p_revision < 1
        or p_action is null or p_action not in ('read', 'accept', 'reject') then
        raise invalid_parameter_value;
    end if;
    if actor is null or coalesce(auth.jwt()->>'is_anonymous', 'false') = 'true'
        or not exists (
            select 1 from auth.users u where u.id = actor and u.deleted_at is null and u.is_anonymous is false
        ) then
        raise insufficient_privilege;
    end if;

    if p_action <> 'read' then
        -- Match the existing Family mutation lock order: group first, then task/current role.
        select t.family_id into target_group
        from public.task_reminders t
        join public.profiles p on p.user_id = t.recipient_user_id and p.uuid = actor
        where t.reminder_id = p_id and t.revision = p_revision and t.family_id is not null;
        if not found then raise insufficient_privilege; end if;
        perform 1 from public.family_groups f where f.family_id = target_group for update;
        if not found then raise insufficient_privilege; end if;
        perform 1
        from public.task_reminders t
        join public.family_members sm on sm.family_id = t.family_id and sm.relative_id = t.sender_user_id
        join public.family_members rm on rm.family_id = t.family_id and rm.relative_id = t.recipient_user_id
        join public.family_reminder_permissions k on k.family_id = t.family_id
            and k.sender_user_id = t.sender_user_id and k.recipient_user_id = t.recipient_user_id
        where t.reminder_id = p_id and t.family_id = target_group and t.revision = p_revision
        for update of t for share of sm, rm, k;
        if not found then raise insufficient_privilege; end if;
    end if;

    select r.* into target
    from pingmee_family_acceptance_private.responses r
    join public.task_reminders t on t.reminder_id = r.reminder_id and t.revision = r.revision and t.due_at = r.due_at
    join public.family_groups f on f.family_id = t.family_id
    join public.profiles sp on sp.user_id = t.sender_user_id and sp.uuid = r.sender_auth_id
    join public.profiles rp on rp.user_id = t.recipient_user_id and rp.uuid = r.recipient_auth_id
    join auth.users su on su.id = sp.uuid and su.deleted_at is null and su.is_anonymous is false
    join auth.users ru on ru.id = rp.uuid and ru.deleted_at is null and ru.is_anonymous is false
    join public.family_members sm on sm.family_id = t.family_id and sm.relative_id = t.sender_user_id and sm.status = 'active'
    join public.family_members rm on rm.family_id = t.family_id and rm.relative_id = t.recipient_user_id and rm.status = 'active'
    join public.family_reminder_permissions k on k.family_id = t.family_id and k.sender_user_id = t.sender_user_id
        and k.recipient_user_id = t.recipient_user_id and k.revoked_at is null
    where r.reminder_id = p_id and r.revision = p_revision
        and t.deleted_at is null and t.status = 'active' and t.due_at > clock_timestamp()
        and t.family_bundle_id is null and t.family_bundle_series_id is null and t.family_role = 'assignee'
        and (r.recipient_auth_id = actor or (p_action = 'read' and r.sender_auth_id = actor));

    if not found then
        if p_action = 'read' then return 'null'::jsonb; end if;
        raise insufficient_privilege;
    end if;
    if p_action <> 'read' then
        desired := case p_action when 'accept' then 'accepted' else 'rejected' end;
        if target.acceptance_status = 'pending' then
            update pingmee_family_acceptance_private.responses r
            set acceptance_status = desired, responded_at = clock_timestamp()
            where r.reminder_id = target.reminder_id and r.revision = target.revision and r.due_at = target.due_at
                and r.recipient_auth_id = actor and r.acceptance_status = 'pending'
            returning r.* into target;
            if not found then raise serialization_failure; end if;
        elsif target.acceptance_status <> desired then
            raise exception 'Acceptance already decided' using errcode = '55000';
        end if;
    end if;
    return jsonb_build_object(
        'id', target.reminder_id, 'revision', target.revision,
        'due_at', target.due_at, 'acceptance_status', target.acceptance_status
    );
end;
$$;
revoke all on function public.pingmee_family_acceptance_v1(uuid, bigint, text)
 from public, anon, authenticated, service_role;
grant execute on function public.pingmee_family_acceptance_v1(uuid, bigint, text) to authenticated;
commit;
