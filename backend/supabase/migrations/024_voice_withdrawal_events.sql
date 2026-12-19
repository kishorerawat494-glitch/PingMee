-- Apply after 023. A historical event must never overwrite current consent.
begin;

alter table public.user_consent_audit
  add column event_id uuid,
  add column event_type text,
  add constraint voice_withdrawal_shape check (
    (event_id is null and event_type is null) or
    (event_id is not null and event_type is not null and event_type = 'VOICE_AI_WITHDRAWN'
      and consent_key = 'voice_ai' and granted = false and client_recorded_at is not null)
  ),
  add constraint consent_event_identity unique (user_id, event_id);

create function public.pingmee_record_voice_withdrawal(
  p_event_id uuid, p_recorded_at timestamptz, p_notice integer, p_build integer
) returns jsonb
language plpgsql security definer set search_path = ''
as $$
declare
  v_owner uuid := auth.uid();
begin
  if v_owner is null or coalesce(auth.jwt()->>'is_anonymous', 'false') <> 'false' then
    raise exception 'Signed-in account required' using errcode = '42501';
  end if;
  if p_event_id is null or p_recorded_at is null or not isfinite(p_recorded_at)
     or coalesce(p_notice, 0) < 1 or coalesce(p_build, 0) < 1 then
    raise exception 'Invalid withdrawal event' using errcode = '22023';
  end if;

  insert into public.user_consent_audit (
    user_id, event_id, event_type, consent_key, granted, os_state,
    client_recorded_at, notice_version, app_version_code
  ) values (
    v_owner, p_event_id, 'VOICE_AI_WITHDRAWN', 'voice_ai', false, 'reviewed',
    p_recorded_at, p_notice, p_build
  ) on conflict (user_id, event_id) do nothing;

  if not found and not exists (
    select 1 from public.user_consent_audit
    where user_id = v_owner and event_id = p_event_id
      and client_recorded_at = p_recorded_at and notice_version = p_notice
      and app_version_code = p_build
  ) then
    raise exception 'Event identity conflict' using errcode = '22023';
  end if;
  return jsonb_build_object('event_id', p_event_id);
end;
$$;

revoke all on function public.pingmee_record_voice_withdrawal(uuid,timestamptz,integer,integer) from public, anon;
grant execute on function public.pingmee_record_voice_withdrawal(uuid,timestamptz,integer,integer) to authenticated;
commit;
