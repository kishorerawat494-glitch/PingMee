-- 023_user_consent_audit.sql
-- DPDP Act & Play Store consent/permission sync:
-- Stores the signed-in user's latest permission & consent state and an append-only
-- timestamped audit log in Supabase, updated via pingmee_record_user_consent(jsonb).

begin;

create table if not exists public.user_consent_state (
  user_id uuid not null references auth.users (id) on delete cascade,
  consent_key text not null check (
    consent_key in (
      'terms_privacy',
      'age_18_plus',
      'voice_ai',
      'notifications',
      'exact_alarms',
      'full_screen_alarms',
      'microphone'
    )
  ),
  granted boolean not null,
  os_state text not null default 'not_requested' check (
    os_state in ('granted', 'denied', 'settings_required', 'not_requested', 'reviewed')
  ),
  notice_version integer not null default 1 check (notice_version >= 1),
  app_version_code integer not null default 1 check (app_version_code >= 1),
  client_recorded_at timestamptz null,
  updated_at timestamptz not null default statement_timestamp(),
  primary key (user_id, consent_key)
);

create table if not exists public.user_consent_audit (
  id bigint generated always as identity primary key,
  user_id uuid not null references auth.users (id) on delete cascade,
  consent_key text not null check (
    consent_key in (
      'terms_privacy',
      'age_18_plus',
      'voice_ai',
      'notifications',
      'exact_alarms',
      'full_screen_alarms',
      'microphone'
    )
  ),
  granted boolean not null,
  os_state text not null default 'not_requested' check (
    os_state in ('granted', 'denied', 'settings_required', 'not_requested', 'reviewed')
  ),
  notice_version integer not null default 1 check (notice_version >= 1),
  app_version_code integer not null default 1 check (app_version_code >= 1),
  client_recorded_at timestamptz null,
  recorded_at timestamptz not null default statement_timestamp()
);

create index if not exists user_consent_audit_user_recorded_idx
  on public.user_consent_audit (user_id, recorded_at desc);

alter table public.user_consent_state enable row level security;
alter table public.user_consent_audit enable row level security;

revoke all on table public.user_consent_state from anon, authenticated;
revoke all on table public.user_consent_audit from anon, authenticated;
grant select on table public.user_consent_state to authenticated;
grant select on table public.user_consent_audit to authenticated;

drop policy if exists user_consent_state_select_own on public.user_consent_state;
create policy user_consent_state_select_own
  on public.user_consent_state
  for select
  to authenticated
  using ((select auth.uid()) = user_id);

drop policy if exists user_consent_audit_select_own on public.user_consent_audit;
create policy user_consent_audit_select_own
  on public.user_consent_audit
  for select
  to authenticated
  using ((select auth.uid()) = user_id);

create or replace function public.pingmee_record_user_consent(p_items jsonb)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_uid uuid := auth.uid();
  v_item jsonb;
  v_key text;
  v_granted boolean;
  v_os_state text;
  v_notice_version integer;
  v_app_version integer;
  v_client_at timestamptz;
  v_prev_granted boolean;
  v_prev_os text;
  v_prev_notice integer;
  v_recorded integer := 0;
begin
  if v_uid is null then
    raise exception 'Authentication required' using errcode = '42501';
  end if;

  if p_items is null or jsonb_typeof(p_items) <> 'array' or jsonb_array_length(p_items) = 0 then
    raise exception 'p_items must be a non-empty JSON array' using errcode = '22023';
  end if;

  if jsonb_array_length(p_items) > 16 then
    raise exception 'Too many consent items in a single batch' using errcode = '22023';
  end if;

  for v_item in select value from jsonb_array_elements(p_items)
  loop
    v_key := nullif(trim(coalesce(v_item->>'consent_key', '')), '');
    v_granted := coalesce((v_item->>'granted')::boolean, false);
    v_os_state := coalesce(nullif(trim(v_item->>'os_state'), ''), 'not_requested');
    v_notice_version := greatest(coalesce((v_item->>'notice_version')::integer, 1), 1);
    v_app_version := greatest(coalesce((v_item->>'app_version_code')::integer, 1), 1);
    v_client_at := nullif(trim(coalesce(v_item->>'client_recorded_at', '')), '')::timestamptz;

    select s.granted, s.os_state, s.notice_version
      into v_prev_granted, v_prev_os, v_prev_notice
      from public.user_consent_state as s
      where s.user_id = v_uid
        and s.consent_key = v_key;

    if not found
       or v_prev_granted is distinct from v_granted
       or v_prev_os is distinct from v_os_state
       or v_prev_notice is distinct from v_notice_version then
      insert into public.user_consent_state (
        user_id, consent_key, granted, os_state, notice_version, app_version_code, client_recorded_at, updated_at
      ) values (
        v_uid, v_key, v_granted, v_os_state, v_notice_version, v_app_version, v_client_at, statement_timestamp()
      )
      on conflict (user_id, consent_key) do update
        set granted = excluded.granted,
            os_state = excluded.os_state,
            notice_version = excluded.notice_version,
            app_version_code = excluded.app_version_code,
            client_recorded_at = coalesce(excluded.client_recorded_at, public.user_consent_state.client_recorded_at),
            updated_at = statement_timestamp();

      insert into public.user_consent_audit (
        user_id, consent_key, granted, os_state, notice_version, app_version_code, client_recorded_at, recorded_at
      ) values (
        v_uid, v_key, v_granted, v_os_state, v_notice_version, v_app_version, v_client_at, statement_timestamp()
      );

      v_recorded := v_recorded + 1;
    end if;
  end loop;

  return jsonb_build_object('ok', true, 'recorded', v_recorded);
end $$;

revoke all on function public.pingmee_record_user_consent(jsonb) from public, anon;
grant execute on function public.pingmee_record_user_consent(jsonb) to authenticated;

commit;
