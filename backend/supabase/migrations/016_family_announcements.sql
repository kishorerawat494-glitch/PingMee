-- Keep display text separate from the optional offline speech payload.
begin;
alter table public.task_reminders
 add column family_announcement_text text,
 add column family_announcement_language text,
 add constraint pingmee_family_announcement_ck check (
   (family_announcement_text is null and family_announcement_language is null) or
   (family_id is not null and family_announcement_text is not null and family_announcement_language is not null
     and char_length(btrim(family_announcement_text)) between 1 and 500
     and family_announcement_language ~ '^[A-Za-z]{2,8}(-[A-Za-z0-9]{1,8}){0,4}$')
 );

create or replace function pingmee_v2.advance_family_occurrences(me bigint) returns void
language plpgsql security definer set search_path='' as $$
declare t public.task_reminders; now_at timestamptz:=statement_timestamp(); g uuid; local_now timestamp;
 step interval; n integer; next_due timestamptz; next_id uuid;
begin
 for g in select distinct family_id from public.task_reminders
   where me in (sender_user_id,recipient_user_id) and family_anchor is not null and family_next is null
   and deleted_at is null and (status='done' or (status='active' and due_at<=now_at)) order by family_id loop
   perform 1 from public.family_groups where family_id=g for update;
   for t in select a.* from public.task_reminders a
    join public.family_members s on s.family_id=g and s.relative_id=a.sender_user_id and s.status='active'
    join public.family_members b on b.family_id=g and b.relative_id=a.recipient_user_id and b.status='active'
    join public.family_reminder_permissions p on p.family_id=g and p.sender_user_id=a.sender_user_id
      and p.recipient_user_id=a.recipient_user_id and p.revoked_at is null
    where a.family_id=g and me in (a.sender_user_id,a.recipient_user_id) and a.family_anchor is not null
      and a.family_next is null and a.deleted_at is null and (a.status='done' or (a.status='active' and a.due_at<=now_at))
    order by a.reminder_id for update of a loop
     local_now:=greatest(t.due_at,now_at) at time zone t.time_zone;
     step:=case t.repeat_rule when 'Daily' then interval '1 day' when 'Weekly' then interval '1 week'
       when 'Monthly' then interval '1 month' else interval '1 year' end;
     n:=greatest(1,case t.repeat_rule
       when 'Daily' then local_now::date-t.family_anchor::date
       when 'Weekly' then (local_now::date-t.family_anchor::date)/7
       when 'Monthly' then (extract(year from local_now)-extract(year from t.family_anchor))::int*12
          +(extract(month from local_now)-extract(month from t.family_anchor))::int
       else (extract(year from local_now)-extract(year from t.family_anchor))::int end);
     loop
       next_due:=(t.family_anchor+n*step) at time zone t.time_zone;
       exit when next_due>greatest(t.due_at,now_at);
       n:=n+1;
     end loop;
     next_id:=gen_random_uuid();
     insert into public.task_reminders(reminder_id,family_id,sender_user_id,recipient_user_id,title,notes,
       due_at,time_zone,reminder_type,category,repeat_rule,input_method,family_kind,family_anchor,family_delivery,
       family_announcement_text,family_announcement_language)
     values(next_id,g,t.sender_user_id,t.recipient_user_id,t.title,t.notes,next_due,t.time_zone,t.reminder_type,
       t.category,t.repeat_rule,t.input_method,t.family_kind,t.family_anchor,'sync_pending',t.family_announcement_text,t.family_announcement_language);
     update public.task_reminders set family_next=next_id where reminder_id=t.reminder_id;
   end loop;
 end loop;
end $$;

create function pingmee_v2.family_announcement_page(p_after uuid, alarm_only boolean) returns jsonb
language plpgsql security definer set search_path='' as $$
declare me bigint:=pingmee_v2.current_profile_id(); result jsonb;
begin
 if p_after is null then perform pingmee_v2.advance_family_occurrences(me); end if;
 select coalesce(jsonb_agg(to_jsonb(page) order by page.id),'[]'::jsonb) into result from (
   select a.reminder_id as id,a.title,coalesce(a.notes,'') as notes,a.family_kind as kind,a.due_at,a.time_zone,
     a.status,a.family_announcement_text as announcement_text,a.family_announcement_language as announcement_language,
     a.revision,coalesce(a.repeat_rule,'Once') as repeat_rule,
     case when not alarm_only and a.status='active' and a.family_delivery='sync_pending' and a.due_at<=statement_timestamp()
       then 'overdue' else a.family_delivery end as delivery,a.family_schedule_mode as schedule_mode,
     encode(sha256(convert_to(a.reminder_id::text||a.family_id::text,'UTF8')),'hex') as task_key,
     case when a.sender_user_id=me then 'sent' else 'received' end as direction,
     nullif(btrim(p.display_name),'') as sender_name,
     case when me=a.recipient_user_id then rel.relation_type end as sender_relation,3 as relation_version
   from public.task_reminders a
   join public.family_members s on s.family_id=a.family_id and s.relative_id=a.sender_user_id and s.status='active'
   join public.family_members b on b.family_id=a.family_id and b.relative_id=a.recipient_user_id and b.status='active'
   join public.family_reminder_permissions k on k.family_id=a.family_id and k.sender_user_id=a.sender_user_id
     and k.recipient_user_id=a.recipient_user_id and (k.revoked_at is null or (not alarm_only and a.status in ('cancelled','done','declined')))
   join public.profiles p on p.user_id=a.sender_user_id
   left join public.family_relationships rel on rel.family_id=a.family_id and rel.viewer_user_id=me
     and rel.relative_user_id=a.sender_user_id
   where a.family_id is not null and a.deleted_at is null and a.sender_user_id<>a.recipient_user_id
     and (case when alarm_only then a.recipient_user_id=me and a.status='active'
       else me in (a.sender_user_id,a.recipient_user_id) end) and (p_after is null or a.reminder_id>p_after)
   order by a.reminder_id limit 100
 ) page;
 return result;
end $$;

revoke all on function pingmee_v2.family_announcement_page(uuid,boolean) from public,anon,authenticated,service_role;
create or replace function pingmee_v2.family_task_page(p_after uuid)
returns jsonb language sql security definer set search_path='' as $$
  select pingmee_v2.family_announcement_page(p_after,false)
$$;

create function pingmee_v2.family_announcement(action text,args jsonb) returns jsonb
language plpgsql security definer set search_path='' as $$
declare result jsonb; rid uuid; text_value text; language_value text;
 old_task public.task_reminders; assignment boolean:=action in ('assign','assign_series');
begin
 if action is null or jsonb_typeof(args) is distinct from 'object' or octet_length(args::text)>8192 then
   raise invalid_parameter_value;
 end if;
 if action='list_alarm_tasks' then
   return pingmee_v2.family_announcement_page(nullif(args->>'after_id','')::uuid,true);
 end if;
 if action not in ('assign','assign_series','edit') or not (args ? 'announcement') then
   return pingmee_v2.family_series(action,args);
 end if;
 if jsonb_typeof(args->'announcement') is distinct from 'null' then
   if jsonb_typeof(args->'announcement'->'text') is distinct from 'string'
     or jsonb_typeof(args->'announcement'->'language') is distinct from 'string' then raise invalid_parameter_value; end if;
   text_value:=btrim(args->'announcement'->>'text');
   language_value:=args->'announcement'->>'language';
   if char_length(text_value) not between 1 and 500
     or language_value !~ '^[A-Za-z]{2,8}(-[A-Za-z0-9]{1,8}){0,4}$' then raise invalid_parameter_value; end if;
 end if;
 rid:=(args->>'id')::uuid;
 if assignment then
   perform 1 from public.family_groups where family_id=(args->>'group_id')::uuid for update;
   select * into old_task from public.task_reminders where reminder_id=rid;
 end if;
 result:=pingmee_v2.family_series(action,args-'announcement');
 if result->>'ok' is distinct from 'true' then return result; end if;
 if assignment and (result->>'id')::uuid is distinct from rid then raise invalid_parameter_value; end if;
 if assignment and old_task.reminder_id is not null then
   if (old_task.family_announcement_text,old_task.family_announcement_language)
      is distinct from (text_value,language_value) then raise invalid_parameter_value; end if;
 elsif not assignment and result->>'applied'='false' then
   -- The standard edit already verified the caller, consent, task key and revision.
   update public.task_reminders set family_announcement_text=text_value,family_announcement_language=language_value,
      revision=revision+1,family_delivery='sync_pending',family_schedule_mode=null,updated_at=statement_timestamp()
   where reminder_id=rid and (family_announcement_text,family_announcement_language) is distinct from (text_value,language_value);
   if found then result:=result||jsonb_build_object('applied',true,'revision',(result->>'revision')::bigint+1); end if;
 else
   update public.task_reminders set family_announcement_text=text_value,family_announcement_language=language_value
   where reminder_id=rid;
   if not found then raise invalid_parameter_value; end if;
 end if;
 return result||jsonb_build_object('announcement_stored',case when text_value is not null
   then jsonb_build_object('text',text_value,'language',language_value) end);
end $$;
revoke all on function pingmee_v2.family_announcement(text,jsonb) from public,anon,authenticated,service_role;
grant execute on function pingmee_v2.family_announcement(text,jsonb) to authenticated;
create or replace function public.pingmee_family_app_v2(action text,args jsonb default '{}'::jsonb)
returns jsonb language sql set search_path='' as $$ select pingmee_v2.family_announcement(action,args) $$;
commit;
