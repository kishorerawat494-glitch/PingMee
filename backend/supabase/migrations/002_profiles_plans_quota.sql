-- 002_profiles_plans_quota.sql
-- Idempotent migration for user profiles, subscription plans, and daily AI usage quota.

create table if not exists public.user_profiles (
  user_id uuid primary key references auth.users(id) on delete cascade,
  full_name text,
  phone text,
  country text,
  ui_locale text not null default 'en',
  voice_lang text not null default 'en-IN',
  time_zone text not null default 'Asia/Kolkata',
  call_alert_enabled boolean not null default true,
  updated_at timestamptz not null default now()
);

alter table public.user_profiles enable row level security;

drop policy if exists "user_profiles_select_own" on public.user_profiles;
create policy "user_profiles_select_own"
  on public.user_profiles
  for select
  to authenticated
  using ((select auth.uid()) = user_id);

drop policy if exists "user_profiles_insert_own" on public.user_profiles;
create policy "user_profiles_insert_own"
  on public.user_profiles
  for insert
  to authenticated
  with check ((select auth.uid()) = user_id);

drop policy if exists "user_profiles_update_own" on public.user_profiles;
create policy "user_profiles_update_own"
  on public.user_profiles
  for update
  to authenticated
  using ((select auth.uid()) = user_id)
  with check ((select auth.uid()) = user_id);

drop policy if exists "user_profiles_delete_own" on public.user_profiles;
create policy "user_profiles_delete_own"
  on public.user_profiles
  for delete
  to authenticated
  using ((select auth.uid()) = user_id);

create or replace function public.handle_auth_user_profile()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_name text;
  v_phone text;
  v_country text;
begin
  v_name := nullif(trim(coalesce(new.raw_user_meta_data ->> 'full_name', new.raw_user_meta_data ->> 'name', '')), '');
  v_phone := nullif(trim(coalesce(new.raw_user_meta_data ->> 'phone', '')), '');
  v_country := nullif(trim(coalesce(new.raw_user_meta_data ->> 'country', '')), '');

  insert into public.user_profiles (user_id, full_name, phone, country, updated_at)
  values (new.id, v_name, v_phone, v_country, now())
  on conflict (user_id) do update
    set full_name = coalesce(nullif(public.user_profiles.full_name, ''), excluded.full_name),
        phone = coalesce(nullif(public.user_profiles.phone, ''), excluded.phone),
        country = coalesce(nullif(public.user_profiles.country, ''), excluded.country),
        updated_at = now();

  return new;
end;
$$;

drop trigger if exists on_auth_user_profile_sync on auth.users;
create trigger on_auth_user_profile_sync
  after insert or update of raw_user_meta_data on auth.users
  for each row
  execute function public.handle_auth_user_profile();

create table if not exists public.user_subscriptions (
  id uuid primary key default gen_random_uuid(),
  user_id uuid unique not null references auth.users(id) on delete cascade,
  plan text not null default 'free' check (plan in ('free', 'pro', 'family')),
  status text not null default 'active' check (status in ('active', 'grace', 'expired', 'cancelled')),
  provider text,
  purchase_token text,
  expires_at timestamptz,
  updated_at timestamptz not null default now()
);

alter table public.user_subscriptions enable row level security;

drop policy if exists "user_subscriptions_select_own" on public.user_subscriptions;
create policy "user_subscriptions_select_own"
  on public.user_subscriptions
  for select
  to authenticated
  using ((select auth.uid()) = user_id);

-- Writes to user_subscriptions are restricted to service_role (bypasses RLS).

create table if not exists public.ai_usage_daily (
  user_id uuid not null references auth.users(id) on delete cascade,
  usage_date date not null default current_date,
  text_requests int not null default 0,
  voice_seconds int not null default 0,
  tokens_used int not null default 0,
  updated_at timestamptz not null default now(),
  primary key (user_id, usage_date)
);

alter table public.ai_usage_daily enable row level security;

drop policy if exists "ai_usage_daily_select_own" on public.ai_usage_daily;
create policy "ai_usage_daily_select_own"
  on public.ai_usage_daily
  for select
  to authenticated
  using ((select auth.uid()) = user_id);

create or replace function public.increment_ai_usage(
  p_user_id uuid,
  p_kind text,
  p_daily_limit int
)
returns table (allowed boolean, current_count int, active_plan text)
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_plan text := 'free';
  v_count int := 0;
  v_today date := (now() at time zone 'utc')::date;
begin
  if p_user_id is null then
    raise exception 'p_user_id is required';
  end if;

  if p_kind not in ('text', 'voice') then
    raise exception 'invalid p_kind: %', p_kind;
  end if;

  select s.plan
    into v_plan
    from public.user_subscriptions s
   where s.user_id = p_user_id
     and s.status in ('active', 'grace')
     and (s.expires_at is null or s.expires_at > now())
   limit 1;

  v_plan := coalesce(v_plan, 'free');

  insert into public.ai_usage_daily (user_id, usage_date, text_requests, voice_seconds, updated_at)
  values (p_user_id, v_today, 0, 0, now())
  on conflict (user_id, usage_date) do nothing;

  if p_kind = 'text' then
    update public.ai_usage_daily
       set text_requests = text_requests + 1,
           updated_at = now()
     where user_id = p_user_id
       and usage_date = v_today
       and (p_daily_limit <= 0 or text_requests < p_daily_limit)
     returning text_requests into v_count;
  else
    update public.ai_usage_daily
       set voice_seconds = voice_seconds + 1,
           updated_at = now()
     where user_id = p_user_id
       and usage_date = v_today
       and (p_daily_limit <= 0 or voice_seconds < p_daily_limit)
     returning voice_seconds into v_count;
  end if;

  if found then
    return query select true, v_count, v_plan;
  else
    select case when p_kind = 'text' then d.text_requests else d.voice_seconds end
      into v_count
      from public.ai_usage_daily d
     where d.user_id = p_user_id
       and d.usage_date = v_today;
    return query select false, coalesce(v_count, 0), v_plan;
  end if;
end;
$$;

revoke all on function public.increment_ai_usage(uuid, text, int) from public, anon, authenticated;
grant execute on function public.increment_ai_usage(uuid, text, int) to service_role;
