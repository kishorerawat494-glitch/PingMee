-- Series are opt-in. Every occurrence has its own task ID, revision and delivery receipt.
begin;
alter table public.task_reminders add column family_anchor timestamp,
 add column family_next uuid,
 add constraint pingmee_family_anchor_ck check (family_anchor is null or
   (family_id is not null and repeat_rule is not null and repeat_rule in ('Daily','Weekly','Monthly','Yearly')));
create index pingmee_series_due on public.task_reminders(family_id,due_at)
 where family_anchor is not null and family_next is null and deleted_at is null;

create function pingmee_v2.advance_family_occurrences(me bigint) returns void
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
       due_at,time_zone,reminder_type,category,repeat_rule,input_method,family_kind,family_anchor,family_delivery)
     values(next_id,g,t.sender_user_id,t.recipient_user_id,t.title,t.notes,next_due,t.time_zone,t.reminder_type,
       t.category,t.repeat_rule,t.input_method,t.family_kind,t.family_anchor,'sync_pending');
     update public.task_reminders set family_next=next_id where reminder_id=t.reminder_id;
   end loop;
 end loop;
end $$;
revoke all on function pingmee_v2.advance_family_occurrences(bigint) from public,anon,authenticated,service_role;

create function pingmee_v2.family_series(action text,args jsonb) returns jsonb
language plpgsql security definer set search_path='' as $$
declare me bigint:=pingmee_v2.current_profile_id(); result jsonb; rule text; rid uuid; g uuid; old_task public.task_reminders;
begin
 if action is null or jsonb_typeof(args) is distinct from 'object' or octet_length(args::text)>8192 then raise invalid_parameter_value; end if;
 if action='assign_series' then
   rule:=args->>'repeat_rule'; rid:=(args->>'id')::uuid; g:=(args->>'group_id')::uuid;
   if rule is null or rule not in ('Daily','Weekly','Monthly','Yearly') or rid is null then raise invalid_parameter_value; end if;
   perform 1 from public.family_groups where family_id=g for update;
   select * into old_task from public.task_reminders where reminder_id=rid and sender_user_id=me for update;
   if found then
     if old_task.family_id=g and old_task.family_anchor is not null and old_task.repeat_rule=rule
       and old_task.status='active' and old_task.deleted_at is null and old_task.title=btrim(args->>'title')
       and old_task.due_at=(args->>'due_at')::timestamptz and old_task.time_zone=args->>'time_zone'
       and coalesce(old_task.notes,'')=coalesce(args->>'notes','')
       and exists(select 1 from public.profiles where user_id=old_task.recipient_user_id and uuid=(args->>'member_id')::uuid)
     then return jsonb_build_object('ok',true,'id',rid,'revision',old_task.revision,'status','active'); end if;
     raise invalid_parameter_value;
   end if;
   result:=pingmee_v2.family_context('assign',args-'repeat_rule');
   if (result->>'ok')::boolean is not true then return result; end if;
   update public.task_reminders set family_anchor=due_at at time zone time_zone,repeat_rule=rule,
     reminder_type=array_append(reminder_type,'repeated')
    where reminder_id=rid and family_id=g and sender_user_id=me and repeat_rule is null;
   if not found then raise invalid_parameter_value; end if;
   return result;
 end if;
 if action in ('list_tasks','list_alarm_tasks') and args->>'after_id' is null then
    perform pingmee_v2.advance_family_occurrences(me);
 end if;
 if action in ('edit','reschedule','cancel','decline') then
    rid:=(args->>'id')::uuid;
    select family_id into g from public.task_reminders where reminder_id=rid and family_anchor is not null
      and me in (sender_user_id,recipient_user_id);
    if found then
      perform 1 from public.family_groups where family_id=g for update;
      select * into old_task from public.task_reminders where reminder_id=rid for update;
      if old_task.family_next is not null or old_task.due_at<=statement_timestamp() then raise invalid_parameter_value; end if;
    end if;
 end if;
 result:=pingmee_v2.family_context(action,args);
 if action in ('edit','reschedule') and old_task.family_anchor is not null and result->>'applied'='true' then
    update public.task_reminders set family_anchor=due_at at time zone time_zone
      where reminder_id=rid and (due_at,time_zone) is distinct from (old_task.due_at,old_task.time_zone);
 end if;
 if action in ('list_tasks','list_alarm_tasks') then
   select coalesce(jsonb_agg(e.item||jsonb_build_object('repeat_rule',coalesce(t.repeat_rule,'Once')) order by e.idx),'[]'::jsonb)
   into result from jsonb_array_elements(result) with ordinality e(item,idx)
     join public.task_reminders t on t.reminder_id=(e.item->>'id')::uuid;
 end if;
 return result;
end $$;
revoke all on function pingmee_v2.family_series(text,jsonb) from public,anon,authenticated,service_role;
grant execute on function pingmee_v2.family_series(text,jsonb) to authenticated;
create or replace function public.pingmee_family_app_v2(action text,args jsonb default '{}'::jsonb)
returns jsonb language sql set search_path='' as $$ select pingmee_v2.family_series(action,args) $$;

-- Reuse the existing private signal. Never broadcast note contents.
create function pingmee_v2.signal_note_change() returns trigger
language plpgsql security definer set search_path='' as $$
begin
 insert into public.pingmee_realtime_task_signal as signal(account_id)
   select uuid from public.profiles where user_id=new.user_id
   on conflict(account_id) do update set revision=signal.revision+1,changed_at=statement_timestamp();
 return null;
exception when foreign_key_violation then
 -- The Auth owner can already be gone during a cascading removal.
 return null;
end $$;
revoke all on function pingmee_v2.signal_note_change() from public,anon,authenticated,service_role;
create trigger pingmee_note_changed after insert or update on public.quick_notes
 for each row execute function pingmee_v2.signal_note_change();
commit;
