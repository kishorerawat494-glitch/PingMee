-- Keyset paging for active and historical assignments, without changing legacy list_tasks.
begin;
create function pingmee_v2.family_task_page(p_after uuid) returns jsonb
language plpgsql security definer set search_path='' as $$
declare me bigint:=pingmee_v2.current_profile_id(); result jsonb;
begin
 if p_after is null then perform pingmee_v2.advance_family_occurrences(me); end if;
 select coalesce(jsonb_agg(to_jsonb(page) order by page.id),'[]'::jsonb) into result from (
   select a.reminder_id as id,a.title,coalesce(a.notes,'') as notes,a.family_kind as kind,a.due_at,a.time_zone,
     a.status,
     a.revision,coalesce(a.repeat_rule,'Once') as repeat_rule,
     case when a.status='active' and a.family_delivery='sync_pending' and a.due_at<=statement_timestamp()
       then 'overdue' else a.family_delivery end as delivery,a.family_schedule_mode as schedule_mode,
     encode(sha256(convert_to(a.reminder_id::text||a.family_id::text,'UTF8')),'hex') as task_key,
     case when a.sender_user_id=me then 'sent' else 'received' end as direction,
     nullif(btrim(p.display_name),'') as sender_name,
     case when me=a.recipient_user_id then rel.relation_type end as sender_relation,3 as relation_version
   from public.task_reminders a
   join public.family_members s on s.family_id=a.family_id and s.relative_id=a.sender_user_id and s.status='active'
   join public.family_members b on b.family_id=a.family_id and b.relative_id=a.recipient_user_id and b.status='active'
   join public.family_reminder_permissions k on k.family_id=a.family_id and k.sender_user_id=a.sender_user_id
     and k.recipient_user_id=a.recipient_user_id and (k.revoked_at is null or a.status in ('cancelled','done','declined'))
   join public.profiles p on p.user_id=a.sender_user_id
   left join public.family_relationships rel on rel.family_id=a.family_id and rel.viewer_user_id=me
     and rel.relative_user_id=a.sender_user_id
   where a.family_id is not null and a.deleted_at is null and a.sender_user_id<>a.recipient_user_id
     and me in (a.sender_user_id,a.recipient_user_id) and (p_after is null or a.reminder_id>p_after)
   order by a.reminder_id limit 100
 ) page;
 return result;
end $$;
revoke all on function pingmee_v2.family_task_page(uuid) from public,anon,authenticated,service_role;
grant execute on function pingmee_v2.family_task_page(uuid) to authenticated;
create function public.pingmee_family_task_page(p_after uuid default null)
returns jsonb language sql set search_path='' as $$ select pingmee_v2.family_task_page(p_after) $$;
revoke all on function public.pingmee_family_task_page(uuid) from public,anon,authenticated,service_role;
grant execute on function public.pingmee_family_task_page(uuid) to authenticated;
commit;
