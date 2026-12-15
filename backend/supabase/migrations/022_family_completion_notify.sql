-- 022_family_completion_notify.sql
-- Notify both recipient and sender (creator) via realtime signal and push outbox
-- when a family reminder is completed ('done') or declined ('declined').
begin;

-- Allow one outbox row per (task_id, recipient) so both assignee and sender
-- can receive a generic family_sync push for the same task_id.
do $$
declare
  con_name text;
  idx_name text;
begin
  for con_name in
    select c.conname
    from pg_catalog.pg_constraint c
    join pg_catalog.pg_class t on t.oid = c.conrelid
    join pg_catalog.pg_namespace n on n.oid = t.relnamespace
    where n.nspname = 'pingmee_push_private'
      and t.relname = 'assignment_outbox'
      and c.contype = 'u'
      and array_length(c.conkey, 1) = 1
      and exists (
        select 1
        from pg_catalog.pg_attribute a
        where a.attrelid = t.oid
          and a.attnum = c.conkey[1]
          and a.attname = 'task_id'
      )
  loop
    execute format('alter table pingmee_push_private.assignment_outbox drop constraint %I', con_name);
  end loop;

  for idx_name in
    select i.relname
    from pg_catalog.pg_index ix
    join pg_catalog.pg_class t on t.oid = ix.indrelid
    join pg_catalog.pg_namespace n on n.oid = t.relnamespace
    join pg_catalog.pg_class i on i.oid = ix.indexrelid
    where n.nspname = 'pingmee_push_private'
      and t.relname = 'assignment_outbox'
      and ix.indisunique
      and not ix.indisprimary
      and ix.indnatts = 1
      and exists (
        select 1
        from pg_catalog.pg_attribute a
        where a.attrelid = t.oid
          and a.attnum = ix.indkey[0]
          and a.attname = 'task_id'
      )
  loop
    execute format('drop index if exists pingmee_push_private.%I', idx_name);
  end loop;
end $$;

create unique index if not exists assignment_outbox_task_recipient_ux
  on pingmee_push_private.assignment_outbox (task_id, recipient);

create or replace function pingmee_push_private.notify_family_completion()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
begin
  if new.family_id is not null
     and new.sender_user_id <> new.recipient_user_id
     and new.status in ('done', 'declined')
     and old.status is distinct from new.status then
    begin
      insert into public.pingmee_realtime_task_signal as signal (account_id)
      select p.uuid
      from public.profiles p
      where p.user_id in (new.sender_user_id, new.recipient_user_id)
        and p.uuid is not null
      on conflict (account_id) do update
        set revision = signal.revision + 1,
            changed_at = statement_timestamp();
    exception when foreign_key_violation then
      null;
    end;

    insert into pingmee_push_private.assignment_outbox (task_id, recipient, expires_at)
    select new.reminder_id, p.uuid, statement_timestamp() + interval '1 day'
    from public.profiles p
    where p.user_id in (new.sender_user_id, new.recipient_user_id)
      and p.uuid is not null
    on conflict (task_id, recipient) do update
      set expires_at = excluded.expires_at;
  end if;

  return new;
end $$;

revoke all on function pingmee_push_private.notify_family_completion()
  from public, anon, authenticated, service_role;

drop trigger if exists pingmee_zz_family_completion_notify on public.task_reminders;

create trigger pingmee_zz_family_completion_notify
  after update of status on public.task_reminders
  for each row
  execute function pingmee_push_private.notify_family_completion();

commit;
