-- Deploy only after checking the staged catalog against the Phase 2D runbook.
-- An existing authenticated owner request is mandatory. Never delete Storage SQL rows:
-- the operator Edge worker deletes the underlying bytes through the Storage API.
begin;
create table if not exists pingmee_account_private.purge_jobs (
  request_id uuid primary key,
  actor uuid unique,
  family_plan jsonb not null default '{}'::jsonb,
  started_at timestamptz not null default clock_timestamp(),
  completed_at timestamptz,
  lease uuid,
  lease_end timestamptz,
  check ((completed_at is null)=(actor is not null))
);
alter table pingmee_account_private.purge_jobs enable row level security;
revoke all on pingmee_account_private.purge_jobs from public, anon, authenticated, service_role;

create or replace function pingmee_account_private.purge_media(p_actor uuid, p_plan jsonb)
returns table(bucket text, path text)
language sql stable security definer set search_path = '' as $$
  select o.bucket_id,o.name from storage.objects o
   where o.owner = p_actor or o.owner_id = p_actor::text
      or (o.bucket_id = 'pingmee-profile-photos' and split_part(o.name,'/',1)=p_actor::text)
      or (o.bucket_id = 'pingmee-family-photos' and p_plan ? split_part(o.name,'/',1))
$$;

create or replace function public.pingmee_prepare_account_purge(p_request uuid, p_transfers jsonb, p_lease uuid)
returns jsonb language plpgsql security definer set search_path = '' as $$
declare j pingmee_account_private.purge_jobs; a uuid; pid bigint; g record; t uuid; plan jsonb:='{}';
begin
  if p_request is null or p_lease is null or jsonb_typeof(p_transfers) is distinct from 'object' then
    raise exception using errcode='22023', message='Invalid purge request';
  end if;
  perform pg_advisory_xact_lock(hashtextextended(p_request::text,19354));
  select * into j from pingmee_account_private.purge_jobs where request_id=p_request;
  if j.completed_at is not null then return jsonb_build_object('status','completed'); end if;
  if j.lease is distinct from p_lease and j.lease_end > clock_timestamp() then
    return jsonb_build_object('status','busy');
  end if;
  if j.actor is null then
    select user_id into a from pingmee_account_private.deletion_requests
      where request_id=p_request and status in ('pending','in_review') for update;
    if not found then raise exception using errcode='22023', message='Owner request not found'; end if;
    select user_id into pid from public.profiles where uuid=a for update;
    for g in select family_id from public.family_groups where owner_id=pid order by family_id for update loop
      if exists(select 1 from public.family_members where family_id=g.family_id and status='active' and relative_id<>pid) then
        t := (p_transfers->>g.family_id::text)::uuid;
        if not exists(select 1 from public.family_members m join public.profiles p on p.user_id=m.relative_id
                      join auth.users u on u.id=p.uuid where m.family_id=g.family_id and m.relative_id<>pid
                      and m.status='active' and p.uuid=t and u.deleted_at is null and not u.is_anonymous
                      and not exists(select 1 from pingmee_account_private.deletion_requests where user_id=t)
                      ) then
          raise exception using errcode='22023', message='Explicit eligible Family successor required';
        end if;
        plan:=plan||jsonb_build_object(g.family_id::text,t);
      else
        plan:=plan||jsonb_build_object(g.family_id::text,null);
      end if;
    end loop;
    if exists(select 1 from jsonb_object_keys(p_transfers) k where not (plan ? k) or (plan->>k) is null) then
      raise exception using errcode='22023', message='Unexpected Family successor';
    end if;
    insert into pingmee_account_private.purge_jobs(request_id,actor,family_plan)
      values (p_request,a,plan) returning * into j;
    update pingmee_account_private.deletion_requests set status='in_review' where request_id=p_request;
  end if;
  update pingmee_account_private.purge_jobs set lease=p_lease,lease_end=clock_timestamp()+interval '5 minutes'
    where request_id=p_request;
  return jsonb_build_object('status','in_review','actor',j.actor,'media',
    coalesce((select jsonb_agg(to_jsonb(m)) from (select * from pingmee_account_private.purge_media(j.actor,j.family_plan)
      order by bucket,path limit 100) m),'[]'::jsonb));
end $$;

-- Fail closed if a media upload races the worker, or a Family disposition has changed.
-- DB-owned data cleanup is atomic with GoTrue's hard Auth deletion; no SQL Auth delete.
create or replace function pingmee_account_private.finish_purge_on_auth_delete()
returns trigger language plpgsql security definer set search_path = '' as $$
declare j pingmee_account_private.purge_jobs; p public.profiles; f record; successor bigint; successor_uuid uuid;
begin
  select * into j from pingmee_account_private.purge_jobs where actor=old.id for update;
  if not found then return old; end if;
  if exists(select 1 from pingmee_account_private.purge_media(old.id,j.family_plan)) then
    raise exception using errcode='55000',message='Account media still exists';
  end if;
  select * into p from public.profiles where uuid=old.id for update;
  for f in select family_id from public.family_groups where owner_id=p.user_id order by family_id for update loop
    if not (j.family_plan ? f.family_id::text) then
      raise exception using errcode='55000',message='Family changed during purge; operator review required';
    end if;
    successor_uuid := (j.family_plan->>f.family_id::text)::uuid;
    if successor_uuid is null then
      if exists(select 1 from public.family_members where family_id=f.family_id and status='active' and relative_id<>p.user_id) then
        raise exception using errcode='55000',message='Family gained a member; operator review required';
      end if;
      delete from public.task_reminders where family_id=f.family_id;
      delete from public.family_groups where family_id=f.family_id;
    else
      select pr.user_id into successor from public.family_members m
        join public.profiles pr on pr.user_id=m.relative_id join auth.users u on u.id=pr.uuid
        where m.family_id=f.family_id and m.status='active' and m.relative_id<>p.user_id and pr.uuid=successor_uuid
        and u.deleted_at is null and not u.is_anonymous
        and not exists(select 1 from pingmee_account_private.deletion_requests where user_id=successor_uuid)
        for key share of pr,m;
      if not found then raise exception using errcode='55000',message='Family successor no longer eligible'; end if;
      update public.family_groups set owner_id=successor,family_image_url=null where family_id=f.family_id;
      delete from public.pingmee_family_invites where family_id=f.family_id;
    end if;
  end loop;
  delete from public.task_reminders where sender_user_id=p.user_id or recipient_user_id=p.user_id;
  delete from public.pingmee_family_invites where issued_by=p.user_id;
  -- Keep surviving accounts but remove their link to this owner's referral code.
  update public.profiles set used_reference_code=null where used_reference_code=p.reference_code and uuid<>old.id;
  delete from pingmee_private.gemini_live_holds where account_id=old.id;
  delete from pingmee_private.gemini_live_attempts where bucket in ('minute:'||old.id,'day:'||old.id);
  delete from pingmee_private.gemini_usage where bucket in ('minute:'||old.id,'day:'||old.id);
  -- Auth/profile/task FKs cascade private FCM installations/outbox/receipts, notes,
  -- expenses, members, relationships, usage receipts, alarms, and occurrences.
  update pingmee_account_private.purge_jobs set actor=null,family_plan='{}',lease=null,lease_end=null,completed_at=clock_timestamp()
    where request_id=j.request_id;
  return old;
end $$;

-- Restrict upload/replace only while a purge is in progress. This does not grant
-- any access that is not already granted by the existing bucket policies.
create or replace function public.pingmee_account_purge_blocks_upload(p_bucket text,p_path text)
returns boolean language sql stable security definer set search_path = '' as $$
  select not exists(select 1 from auth.users u where u.id=auth.uid() and u.deleted_at is null)
   or exists(select 1 from pingmee_account_private.purge_jobs j
    where j.actor is not null and (j.actor=auth.uid()
      or (p_bucket='pingmee-family-photos' and j.family_plan ? split_part(p_path,'/',1))))
$$;
revoke all on function public.pingmee_account_purge_blocks_upload(text,text) from public, anon;
grant execute on function public.pingmee_account_purge_blocks_upload(text,text) to authenticated;
drop policy if exists pingmee_purge_hold_insert on storage.objects;
create policy pingmee_purge_hold_insert on storage.objects as restrictive for insert to authenticated
  with check (not public.pingmee_account_purge_blocks_upload(bucket_id,name));
drop policy if exists pingmee_purge_hold_update on storage.objects;
create policy pingmee_purge_hold_update on storage.objects as restrictive for update to authenticated
  using (not public.pingmee_account_purge_blocks_upload(bucket_id,name))
  with check (not public.pingmee_account_purge_blocks_upload(bucket_id,name));

-- Possession of the unguessable UUIDv4 from the owner-authenticated request is
-- required. No listing, account lookup, IDs, times, or other data disclosed.
create or replace function public.pingmee_account_purge_completed(p_request uuid)
returns boolean language sql stable security definer set search_path = '' as $$
  select exists(select 1 from pingmee_account_private.purge_jobs
    where request_id=p_request and completed_at is not null)
$$;
revoke all on function public.pingmee_account_purge_completed(uuid) from public;
grant execute on function public.pingmee_account_purge_completed(uuid) to anon,authenticated;

-- The completion receipt holds neither owner ID, media paths nor Family IDs.
revoke all on function public.pingmee_prepare_account_purge(uuid,jsonb,uuid) from public,anon,authenticated;
grant execute on function public.pingmee_prepare_account_purge(uuid,jsonb,uuid) to service_role;
revoke all on function pingmee_account_private.purge_media(uuid,jsonb) from public,anon,authenticated,service_role;
revoke all on function pingmee_account_private.finish_purge_on_auth_delete() from public,anon,authenticated,service_role;
drop trigger if exists pingmee_finish_account_purge on auth.users;
create trigger pingmee_finish_account_purge before delete on auth.users
 for each row execute function pingmee_account_private.finish_purge_on_auth_delete();
commit;
