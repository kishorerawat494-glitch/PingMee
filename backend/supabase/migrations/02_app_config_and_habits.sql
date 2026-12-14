-- v1 only. Habits remain a separate post-launch decision.
begin;
create table public.app_config (
  key text primary key,
  value jsonb not null,
  updated_at timestamptz not null default now(),
  constraint valid_app_setting check (
    case key when 'family_member_cap' then jsonb_typeof(value)='number' and value::text ~ '^(1[0-5])$'
      when 'speak_enabled' then jsonb_typeof(value)='boolean'
      when 'enforce_guest_quota' then jsonb_typeof(value)='boolean'
      else false end
  )
);
alter table public.app_config enable row level security;
revoke all on public.app_config from public,anon,authenticated;
grant select,update(value,updated_at) on public.app_config to service_role;
insert into public.app_config(key,value) values
 ('speak_enabled','true'),('enforce_guest_quota','false'),('family_member_cap','15');

-- All membership paths, including permanent code and expiring invitation redemption.
create function pingmee_v2.check_family_size() returns trigger
language plpgsql security definer set search_path='' as $$
declare cap integer;
begin
 if new.status <> 'active' then return new; end if;
 if tg_op='UPDATE' and old.status='active' and old.family_id=new.family_id then return new; end if;
 perform 1 from public.family_groups where family_id=new.family_id for update;
 select value::text::int into strict cap from public.app_config where key='family_member_cap';
 if (select count(*) from public.family_members where family_id=new.family_id and status='active') > cap then
   raise exception using errcode='54000',message='Family member limit reached';
 end if;
 return new;
end $$;
revoke all on function pingmee_v2.check_family_size() from public,anon,authenticated;
create trigger pingmee_check_family_size after insert or update of status,family_id on public.family_members
for each row execute function pingmee_v2.check_family_size();
commit;
