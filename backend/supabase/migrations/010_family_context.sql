-- Depends on 008. Extend only the app RPC, leaving private/legacy Family clients intact.
begin;
alter table public.family_members add column shared_time_zone text;
alter table public.family_groups add column cover_path text
 check (cover_path is null or cover_path=family_id::text||'/cover.webp');

create function pingmee_v2.family_context(action text,args jsonb) returns jsonb
language plpgsql security definer set search_path='' as $$
declare
  me bigint:=pingmee_v2.current_profile_id(); g uuid; group_owner bigint; other_id bigint;
  tz text; rel text; result jsonb; path text; token text;
begin
 if action is null or jsonb_typeof(args) is distinct from 'object' or octet_length(args::text)>8192 then
   raise invalid_parameter_value;
 end if;
 if action='list_groups' then
   return (select coalesce(jsonb_agg(jsonb_build_object('id',f.family_id,'label',f.family_name,
      'owner',f.owner_id=me,'cover_path',f.cover_path,'my_zone',m.shared_time_zone)
      order by f.family_name,f.family_id),'[]'::jsonb)
     from public.family_members m join public.family_groups f using(family_id)
     where m.relative_id=me and m.status='active');
 end if;
 if action not in ('members','set_zone','set_relation','set_cover','revoke_invite') then
   return pingmee_v2.family_ws02(action,args);
 end if;
 g:=(args->>'group_id')::uuid;
 select owner_id into group_owner from public.family_groups where family_id=g for update;
 if not found or not exists(select 1 from public.family_members where family_id=g and relative_id=me and status='active')
 then raise insufficient_privilege; end if;
 if action='members' then
   result:=pingmee_v2.family_ws02('members',args);
   return (select coalesce(jsonb_agg(e.item||jsonb_build_object('time_zone',m.shared_time_zone,
      'relation',r.relation_type) order by e.idx),'[]'::jsonb)
     from jsonb_array_elements(result) with ordinality as e(item,idx)
     join public.profiles p on p.uuid=(e.item->>'id')::uuid
     join public.family_members m on m.family_id=g and m.relative_id=p.user_id and m.status='active'
     left join public.family_relationships r on r.family_id=g and r.viewer_user_id=me and r.relative_user_id=p.user_id);
 elsif action='set_zone' then
   tz:=nullif(args->>'time_zone','');
   if not (args ? 'time_zone') or (tz is not null and not exists(select 1 from pg_catalog.pg_timezone_names where name=tz))
   then raise invalid_parameter_value; end if;
   update public.family_members set shared_time_zone=tz where family_id=g and relative_id=me and status='active';
 elsif action='set_relation' then
   select p.user_id into other_id from public.profiles p join public.family_members m on m.relative_id=p.user_id
      where m.family_id=g and m.status='active' and p.uuid=(args->>'member_id')::uuid;
   if not found or other_id=me then raise insufficient_privilege; end if;
   rel:=nullif(args->>'relation','');
   if not (args ? 'relation') then raise invalid_parameter_value; end if;
   if rel is null then
     delete from public.family_relationships where family_id=g and viewer_user_id=me and relative_user_id=other_id;
   else
     insert into public.family_relationships(family_id,viewer_user_id,relative_user_id,relation_type)
       values(g,me,other_id,rel) on conflict(family_id,viewer_user_id,relative_user_id)
       do update set relation_type=excluded.relation_type,updated_at=now();
   end if;
 elsif group_owner<>me then raise insufficient_privilege;
 elsif action='set_cover' then
   path:=g::text||'/cover.webp';
   if not exists(select 1 from storage.objects where bucket_id='pingmee-family-photos' and name=path
       and owner_id=auth.uid()::text and metadata->>'mimetype'='image/webp') then raise insufficient_privilege; end if;
   update public.family_groups set cover_path=path,updated_at=now() where family_id=g;
 elsif action='revoke_invite' then
   token:=upper(btrim(args->>'token'));
   if token is null or token !~ '^[23456789ABCDEFGHJKLMNPQRSTUVWXYZ]{8}$' then raise invalid_parameter_value; end if;
   update public.pingmee_family_invites set consumed_at=statement_timestamp()
    where family_id=g and fingerprint=sha256(convert_to('family-app-v2:'||token,'UTF8'))
      and consumed_at is null and expires_at>statement_timestamp();
   if not found then return jsonb_build_object('ok',false,'reason','invite_unavailable'); end if;
 end if;
 return jsonb_build_object('ok',true);
end $$;
revoke all on function pingmee_v2.family_context(text,jsonb) from public,anon,authenticated,service_role;
grant execute on function pingmee_v2.family_context(text,jsonb) to authenticated;
create or replace function public.pingmee_family_app_v2(action text, args jsonb default '{}'::jsonb)
returns jsonb language sql set search_path='' as $$ select pingmee_v2.family_context(action,args) $$;
revoke all on function public.pingmee_family_app_v2(text,jsonb) from public,anon,service_role;
grant execute on function public.pingmee_family_app_v2(text,jsonb) to authenticated;

-- Rejoining requires a new opt-in to share the phone's timezone.
create function pingmee_v2.clear_departed_context() returns trigger
language plpgsql security definer set search_path='' as $$
begin
 if new.status<>'active' then
   new.shared_time_zone:=null;
 end if;
 return new;
end $$;
revoke all on function pingmee_v2.clear_departed_context() from public,anon,authenticated;
create trigger pingmee_clear_departed_context before update of status on public.family_members
 for each row execute function pingmee_v2.clear_departed_context();
commit;
