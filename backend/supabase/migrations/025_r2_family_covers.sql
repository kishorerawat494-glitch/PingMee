-- After 024. Legacy relative references stay readable until replaced.
begin;
-- PostgreSQL may name a check referencing two columns after the table alone
-- (live production uses family_groups_check). Tolerate 0 or 1 matching check
-- constraint; refuse ambiguous (>1) matches instead of dropping unrelated checks.
do $$
declare
 matched_count integer;
 old_check text;
begin
 select count(*), min(c.conname::text)
   into matched_count, old_check
 from pg_catalog.pg_constraint c
 where c.conrelid='public.family_groups'::regclass and c.contype='c'
   and pg_catalog.pg_get_constraintdef(c.oid) like '%cover_path%'
   and pg_catalog.pg_get_constraintdef(c.oid) like '%family_id%'
   and pg_catalog.pg_get_constraintdef(c.oid) like '%/cover.webp%';
 if matched_count > 1 then
   raise exception 'Ambiguous cover_path check constraints (%) on public.family_groups', matched_count;
 elsif matched_count = 1 then
   execute format('alter table public.family_groups drop constraint %I', old_check);
 end if;
 if exists (
   select 1 from pg_catalog.pg_constraint c
   where c.conrelid='public.family_groups'::regclass and c.contype='c'
     and c.conname='family_groups_cover_path_check'
     and pg_catalog.pg_get_constraintdef(c.oid) like '%cover_path%'
 ) then
   alter table public.family_groups drop constraint family_groups_cover_path_check;
 end if;
end $$;
alter table public.family_groups add constraint family_groups_cover_path_check
 check (cover_path is null or cover_path in
   (family_id::text||'/cover.webp', 'family-covers/'||family_id::text||'/cover.webp'));

-- Serialize write admission with 012's review_families profile lock. A signed
-- avatar PUT is valid for 60 seconds. Allow it to drain before starting purge.
create table pingmee_account_private.r2_writes (
 actor uuid primary key references auth.users(id) on delete cascade,
 until_at timestamptz not null
);
alter table pingmee_account_private.r2_writes enable row level security;
revoke all on pingmee_account_private.r2_writes from public, anon, authenticated, service_role;

create function pingmee_account_private.require_idle_r2() returns trigger
language plpgsql security definer set search_path='' as $$
begin
 if exists (select 1 from pingmee_account_private.r2_writes
            where actor=new.actor and until_at>clock_timestamp()) then
   raise exception 'Media write in progress, retry purge later';
 end if;
 return new;
end $$;
revoke all on function pingmee_account_private.require_idle_r2() from public,anon,authenticated,service_role;
create trigger pingmee_require_idle_r2 before insert on pingmee_account_private.purge_jobs
 for each row execute function pingmee_account_private.require_idle_r2();

-- Only the media Edge function can attest an R2 write. It derives p_actor from
-- verified Auth, never from the request body. No signed URL or bytes are stored.
create function public.pingmee_r2_media_write(p_actor uuid, p_group uuid, p_action text, p_bytes integer)
returns boolean language plpgsql security definer set search_path='' as $$
declare pid bigint;
begin
 select user_id into strict pid from public.profiles where uuid=p_actor for update;
 if exists (select 1 from pingmee_account_private.purge_jobs where actor=p_actor) then
   raise insufficient_privilege;
 end if;
 if p_group is not null then
   perform 1 from public.family_groups f join public.family_members m using(family_id)
     where f.family_id=p_group and f.owner_id=pid and m.relative_id=pid and m.status='active'
     for update of f,m;
   if not found then raise insufficient_privilege; end if;
 end if;
 if p_action='begin' then
   insert into pingmee_account_private.r2_writes(actor,until_at)
     values(p_actor,clock_timestamp()+interval '90 seconds')
     on conflict(actor) do update set until_at=excluded.until_at;
 elsif p_group is not null and p_action='set_cover' and p_bytes between 1 and 262144 then
   update public.family_groups set cover_path='family-covers/'||p_group::text||'/cover.webp',
     updated_at=now() where family_id=p_group;
 elsif p_group is not null and p_action='clear_cover' and p_bytes is null then
   update public.family_groups set cover_path=null,updated_at=now() where family_id=p_group;
 else
   raise invalid_parameter_value;
 end if;
 return true;
end $$;
revoke all on function public.pingmee_r2_media_write(uuid,uuid,text,integer) from public,anon,authenticated,service_role;
grant execute on function public.pingmee_r2_media_write(uuid,uuid,text,integer) to service_role;

-- Retain the existing authenticated set_cover as an idempotent acknowledgment
-- only. The old storage.objects branch is unreachable even via a direct call.
alter function pingmee_v2.family_context(text,jsonb) rename to family_context_010;
revoke all on function pingmee_v2.family_context_010(text,jsonb) from public,anon,authenticated,service_role;
create function pingmee_v2.family_context(action text,args jsonb) returns jsonb
language plpgsql security definer set search_path='' as $$
declare me bigint; g uuid;
begin
 if action is distinct from 'set_cover' then
   return pingmee_v2.family_context_010(action,args);
 end if;
 me:=pingmee_v2.current_profile_id();
 g:=(args->>'group_id')::uuid;
 if g is null or args is distinct from jsonb_build_object('group_id',g) then raise invalid_parameter_value; end if;
 if not exists (select 1 from public.family_groups f join public.family_members m using(family_id)
    where f.family_id=g and f.owner_id=me and m.relative_id=me and m.status='active'
      and f.cover_path='family-covers/'||g::text||'/cover.webp') then raise insufficient_privilege; end if;
 return jsonb_build_object('ok',true);
end $$;
revoke all on function pingmee_v2.family_context(text,jsonb) from public,anon,authenticated,service_role;
grant execute on function pingmee_v2.family_context(text,jsonb) to authenticated;

-- Preserve the checks in 012 and the R2 reference of a surviving family.
-- Legacy Storage covers are still removed by 009's inventory.
create or replace function pingmee_account_private.apply_owner_choices() returns trigger
language plpgsql security definer set search_path='' as $$
declare req pingmee_account_private.deletion_requests; job pingmee_account_private.purge_jobs; g uuid;
begin
 select * into job from pingmee_account_private.purge_jobs where actor=old.id for update;
 if not found then return old; end if;
 select * into strict req from pingmee_account_private.deletion_requests where user_id=old.id and request_id=job.request_id for update;
 if req.confirmed_at is null or job.lease_end is null or job.lease_end<=clock_timestamp() then raise insufficient_privilege; end if;
 if req.member_snapshot is distinct from pingmee_account_private.review_families(old.id,req.family_choices)
 then raise exception 'Family changed during purge'; end if;
 for g in select k::uuid from jsonb_object_keys(req.family_choices) k loop
   if req.family_choices->>g::text='dissolve' then
     update public.family_members set status='removed' where family_id=g and status='active';
   else
     update public.family_groups set cover_path=null where family_id=g and cover_path=g::text||'/cover.webp';
     delete from pingmee_v2.permanent_family_codes where family_id=g;
   end if;
 end loop;
 return old;
end $$;
commit;
