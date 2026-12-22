-- Consolidate duplicate subscription tables (002 public.user_subscriptions vs
-- 027 pingmee_billing_private.user_subscriptions).
-- Canonical source of truth: pingmee_billing_private.user_subscriptions (027).
begin;

-- 1. Ensure canonical 027 billing tables exist before modifying or dropping anything.
do $$
begin
  if to_regclass('pingmee_billing_private.user_subscriptions') is null
     or to_regclass('pingmee_billing_private.subscription_seats') is null
     or to_regclass('pingmee_billing_private.billing_plans') is null then
    raise exception 'Migration 027 (pingmee_billing_private billing schema) must be applied before 028';
  end if;
end $$;

-- 2. Re-point legacy public.increment_ai_usage (002) away from public.user_subscriptions
--    so it reads canonical pingmee_billing_private.* entitlements instead (owner first,
--    then highest active shared seat), matching pingmee_get_effective_entitlement_v1.
--    Signature and service_role-only grants are preserved unchanged.
do $$
begin
  if to_regclass('public.ai_usage_daily') is not null then
    execute $fn$
      create or replace function public.increment_ai_usage(
        p_user_id uuid,
        p_kind text,
        p_daily_limit int
      )
      returns table (allowed boolean, current_count int, active_plan text)
      language plpgsql
      security definer
      set search_path = ''
      as $body$
      declare
        v_plan text := 'starter_free';
        v_count int := 0;
        v_now timestamptz := clock_timestamp();
        v_today date := (v_now at time zone 'utc')::date;
      begin
        if p_user_id is null then
          raise exception 'p_user_id is required';
        end if;

        if p_kind not in ('text', 'voice') then
          raise exception 'invalid p_kind: %', p_kind;
        end if;

        select s.plan_id
          into v_plan
          from pingmee_billing_private.user_subscriptions s
         where s.owner_auth_id = p_user_id
           and s.status = 'active'
           and s.starts_at <= v_now
           and s.current_period_end > v_now
         limit 1;

        if not found then
          select s.plan_id
            into v_plan
            from pingmee_billing_private.subscription_seats seat
            join pingmee_billing_private.user_subscriptions s using (subscription_id)
            join pingmee_billing_private.billing_plans p using (plan_id)
            join auth.users u
              on u.id = s.owner_auth_id
             and u.deleted_at is null
             and u.is_anonymous is false
           where seat.member_auth_id = p_user_id
             and seat.status = 'active'
             and s.status = 'active'
             and s.starts_at <= v_now
             and s.current_period_end > v_now
           order by p.is_paid desc, p.sort_order desc, s.current_period_end desc, s.subscription_id
           limit 1;
        end if;

        v_plan := coalesce(v_plan, 'starter_free');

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
      $body$;
    $fn$;

    revoke all on function public.increment_ai_usage(uuid, text, int) from public, anon, authenticated;
    grant execute on function public.increment_ai_usage(uuid, text, int) to service_role;
  end if;
end $$;

-- 3. Fail-closed guard: never drop public.user_subscriptions if any non-free or
--    non-default-active subscription row exists on the target database.
do $$
declare
  v_non_free_rows bigint;
begin
  if to_regclass('public.user_subscriptions') is not null then
    select count(*)
      into v_non_free_rows
      from public.user_subscriptions
     where plan is distinct from 'free'
        or status is distinct from 'active'
        or provider is not null
        or purchase_token is not null;

    if v_non_free_rows > 0 then
      raise exception
        'Aborting 028: public.user_subscriptions contains % non-free/provider row(s). Migrate them to pingmee_billing_private.user_subscriptions before dropping.',
        v_non_free_rows;
    end if;

    drop policy if exists "user_subscriptions_select_own" on public.user_subscriptions;
    drop table public.user_subscriptions;
  end if;
end $$;

commit;
