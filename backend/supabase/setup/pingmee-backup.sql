-- Account-owned phone-transfer backup. No data from anonymous/guest sessions.
begin;
create table if not exists public.pingmee_device_backups (
 user_id uuid primary key references auth.users(id) on delete cascade default auth.uid(),
 revision uuid not null default gen_random_uuid(),
 updated_at timestamptz not null default statement_timestamp(),
 payload jsonb not null,
 constraint pingmee_backup_shape check (
  case when jsonb_typeof(payload)='object' and payload->'version'='1'::jsonb and jsonb_typeof(payload->'reminders')='array'
     then jsonb_array_length(payload->'reminders') between 1 and 500 and octet_length(payload::text)<=1000000
     else false end
 )
);
alter table public.pingmee_device_backups enable row level security;
revoke all on table public.pingmee_device_backups from public, anon, authenticated;
grant select, insert, update on table public.pingmee_device_backups to authenticated;

do $policy$
begin
 if not exists (select 1 from pg_catalog.pg_policies where schemaname='public'
   and tablename='pingmee_device_backups' and policyname='pingmee_backup_owner_select') then
  create policy pingmee_backup_owner_select on public.pingmee_device_backups
for select to authenticated using ((select auth.uid())=user_id and coalesce((select auth.jwt())->>'is_anonymous','false')='false');
 end if;
end;
$policy$;

do $policy$
begin
 if not exists (select 1 from pg_catalog.pg_policies where schemaname='public'
   and tablename='pingmee_device_backups' and policyname='pingmee_backup_owner_insert') then
  create policy pingmee_backup_owner_insert on public.pingmee_device_backups
for insert to authenticated with check ((select auth.uid())=user_id and coalesce((select auth.jwt())->>'is_anonymous','false')='false');
 end if;
end;
$policy$;

do $policy$
begin
 if not exists (select 1 from pg_catalog.pg_policies where schemaname='public'
   and tablename='pingmee_device_backups' and policyname='pingmee_backup_owner_update') then
  create policy pingmee_backup_owner_update on public.pingmee_device_backups
for update to authenticated using ((select auth.uid())=user_id and coalesce((select auth.jwt())->>'is_anonymous','false')='false')
with check ((select auth.uid())=user_id and coalesce((select auth.jwt())->>'is_anonymous','false')='false');
 end if;
end;
$policy$;

create or replace function public.pingmee_save_device_backup(backup jsonb, expected_revision uuid default null)
returns jsonb
language plpgsql security invoker set search_path='' as $$
declare
 owner_id uuid := auth.uid();
 new_revision uuid;
 saved_at timestamptz;
begin
 if owner_id is null or coalesce(auth.jwt()->>'is_anonymous','false')<>'false' then
   raise insufficient_privilege using message='Account required';
 end if;
 if expected_revision is null then
   insert into public.pingmee_device_backups(user_id,payload)
   values(owner_id,backup) on conflict(user_id) do nothing returning revision,updated_at into new_revision,saved_at;
 else
   update public.pingmee_device_backups set payload=backup, revision=gen_random_uuid(), updated_at=statement_timestamp()
   where user_id=owner_id and revision=expected_revision returning revision,updated_at into new_revision,saved_at;
 end if;
 if new_revision is null then return null; end if;
 return jsonb_build_object('revision',new_revision,'updated_at',saved_at);
end;
$$;
revoke all on function public.pingmee_save_device_backup(jsonb,uuid) from public, anon, authenticated;
grant execute on function public.pingmee_save_device_backup(jsonb,uuid) to authenticated;
commit;
