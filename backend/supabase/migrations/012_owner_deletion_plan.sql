-- Owner intent and operator approval are independent. No media or Auth deletion here.
begin;
do $$ begin
 if exists(select 1 from pingmee_account_private.purge_jobs where actor is not null)
 then raise exception 'Finish existing purge jobs before changing the contract'; end if;
end $$;
alter table pingmee_account_private.deletion_requests
 add column family_choices jsonb, add column member_snapshot jsonb, add column confirmed_at timestamptz;

create function pingmee_account_private.review_families(actor uuid,choices jsonb) returns jsonb
language plpgsql security definer set search_path='' as $$
declare pid bigint; g uuid; successor uuid; members jsonb:='{}'; ids jsonb; choice text;
begin
 if jsonb_typeof(choices) is distinct from 'object' or octet_length(choices::text)>12000 then raise invalid_parameter_value; end if;
 select user_id into strict pid from public.profiles where uuid=actor for update;
 for g in select family_id from public.family_groups where owner_id=pid order by family_id for update loop
   choice:=choices->>g::text;
   if choice is null then raise invalid_parameter_value; end if;
   if choice<>'dissolve' then
     successor:=choice::uuid;
     if not exists(select 1 from public.family_members m join public.profiles p on p.user_id=m.relative_id
       join auth.users u on u.id=p.uuid where m.family_id=g and m.relative_id<>pid and m.status='active'
       and p.uuid=successor and u.deleted_at is null and u.is_anonymous=false
       and not exists(select 1 from pingmee_account_private.deletion_requests d where d.user_id=successor))
       then raise insufficient_privilege; end if;
   end if;
   select coalesce(jsonb_agg(relative_id order by relative_id),'[]'::jsonb) into ids
    from public.family_members where family_id=g and status='active';
   members:=members||jsonb_build_object(g::text,ids);
 end loop;
 if exists(select 1 from jsonb_object_keys(choices) k where not (members ? k)) then raise invalid_parameter_value; end if;
 return members;
end $$;

create function public.pingmee_confirm_account_deletion(p_confirmation text,p_family_plan jsonb)
returns jsonb language plpgsql security definer set search_path='' as $$
declare actor uuid:=pingmee_account_private.active_deletion_actor(); receipt jsonb; members jsonb;
begin
 if p_confirmation is distinct from 'delete permanently' or not exists(
    select 1 from auth.sessions where user_id=actor and id=(auth.jwt()->>'session_id')::uuid
     and created_at>=clock_timestamp()-interval '10 minutes') then raise insufficient_privilege; end if;
 receipt:=pingmee_account_private.request_deletion();
 perform 1 from pingmee_account_private.deletion_requests where user_id=actor and status='pending' for update;
 if not found then raise insufficient_privilege; end if;
 members:=pingmee_account_private.review_families(actor,p_family_plan);
 update pingmee_account_private.deletion_requests set family_choices=p_family_plan,member_snapshot=members,confirmed_at=now()
   where user_id=actor;
 return receipt;
end $$;

-- Reuse 009's storage inventory, lease, Auth trigger and anonymous completion receipt.
create function public.pingmee_prepare_confirmed_purge(p_request uuid,p_transfers jsonb,p_lease uuid)
returns jsonb language plpgsql security definer set search_path='' as $$
declare req pingmee_account_private.deletion_requests; plan jsonb; job pingmee_account_private.purge_jobs;
begin
 if p_request is null or p_lease is null or jsonb_typeof(p_transfers) is distinct from 'object' then raise invalid_parameter_value; end if;
 perform pg_advisory_xact_lock(hashtextextended(p_request::text,19354));
 select * into job from pingmee_account_private.purge_jobs where request_id=p_request for update;
 if job.completed_at is not null then return jsonb_build_object('status','completed'); end if;
 select * into strict req from pingmee_account_private.deletion_requests where request_id=p_request for update;
 if req.confirmed_at is null or req.family_choices is distinct from p_transfers
   then raise insufficient_privilege; end if;
 if req.member_snapshot is distinct from pingmee_account_private.review_families(req.user_id,p_transfers)
   then raise exception 'Family changed since confirmation'; end if;
 select coalesce(jsonb_object_agg(k,case when v='dissolve' then null else v::uuid end),'{}'::jsonb)
   into plan from jsonb_each_text(p_transfers) as choices(k,v);
 if job.actor is null then
   insert into pingmee_account_private.purge_jobs(request_id,actor,family_plan) values(p_request,req.user_id,plan);
   update pingmee_account_private.deletion_requests set status='in_review' where request_id=p_request;
 elsif job.actor<>req.user_id or job.family_plan is distinct from plan then raise insufficient_privilege;
 end if;
 return public.pingmee_prepare_account_purge(p_request,'{}'::jsonb,p_lease);
end $$;

-- Runs before pingmee_finish_account_purge, in the same transaction. No membership
-- change persists if storage cleanup, successor validation or Auth deletion fails.
create function pingmee_account_private.apply_owner_choices() returns trigger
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
     update public.family_groups set cover_path=null where family_id=g;
     delete from pingmee_v2.permanent_family_codes where family_id=g;
   end if;
 end loop;
 return old;
end $$;
create trigger pingmee_apply_owner_choices before delete on auth.users
 for each row execute function pingmee_account_private.apply_owner_choices();
revoke all on function pingmee_account_private.review_families(uuid,jsonb),pingmee_account_private.apply_owner_choices()
 from public,anon,authenticated,service_role;
revoke all on function public.pingmee_confirm_account_deletion(text,jsonb) from public,anon,authenticated,service_role;
grant execute on function public.pingmee_confirm_account_deletion(text,jsonb) to authenticated;
revoke all on function public.pingmee_prepare_account_purge(uuid,jsonb,uuid),public.pingmee_prepare_confirmed_purge(uuid,jsonb,uuid)
 from public,anon,authenticated,service_role;
grant execute on function public.pingmee_prepare_confirmed_purge(uuid,jsonb,uuid) to service_role;
commit;
