-- Apply after gemini-usage.sql. Atomic Live holds share the existing usage limits.
-- Server-only. Does not store Gemini tokens, prompts, transcripts or audio.
begin;
create table if not exists pingmee_private.gemini_live_holds (
    reservation_id uuid primary key,
    account_id uuid not null,
    minute_at timestamptz not null,
    day_at timestamptz not null,
    expires_at timestamptz not null,
    state text not null check (state in ('held', 'committed', 'released'))
);
create index if not exists gemini_live_holds_expiries on pingmee_private.gemini_live_holds(expires_at);
alter table pingmee_private.gemini_live_holds enable row level security;
revoke all on pingmee_private.gemini_live_holds from public, anon, authenticated;
grant select, insert, update, delete on pingmee_private.gemini_live_holds to service_role;

-- Attempts are metered independently from successful token mints. A failing
-- provider cannot consume the user's successful-session allowance, but repeated
-- failures still cannot create an unbounded upstream request loop.
create table if not exists pingmee_private.gemini_live_attempts (
    bucket text primary key,
    started_at timestamptz not null,
    used integer not null check (used >= 0)
);
alter table pingmee_private.gemini_live_attempts enable row level security;
revoke all on pingmee_private.gemini_live_attempts from public, anon, authenticated;
grant select, insert, update, delete on pingmee_private.gemini_live_attempts to service_role;

-- Caller holds the shared Gemini usage lock. Refund only buckets which still
-- represent the exact windows that were reserved.
create or replace function pingmee_private.gemini_live_refund(
    p_account uuid, p_minute timestamptz, p_day timestamptz
) returns void language sql security invoker set search_path = '' as $$
    update pingmee_private.gemini_usage
    set used = greatest(used - 1, 0)
    where (started_at = p_minute and bucket in ('minute', 'minute:' || p_account))
       or (started_at = p_day and bucket in ('day', 'day:' || p_account));
$$;
revoke all on function pingmee_private.gemini_live_refund(uuid, timestamptz, timestamptz) from public, anon, authenticated;
grant execute on function pingmee_private.gemini_live_refund(uuid, timestamptz, timestamptz) to service_role;

create or replace function public.pingmee_begin_gemini_live(
    p_account uuid, p_reservation uuid
) returns boolean language plpgsql security invoker set search_path = '' as $$
declare
    t timestamptz;
    m timestamptz;
    d timestamptz;
    abandoned record;
begin
    if p_account is null or p_reservation is null then return false; end if;
    perform pg_catalog.pg_advisory_xact_lock(672032, 19425);
    t := clock_timestamp();
    m := date_trunc('minute', t, 'UTC');
    d := date_trunc('day', t, 'UTC');

    -- A crashed Edge instance or lost release RPC never leaves a permanent hold.
    for abandoned in
        update pingmee_private.gemini_live_holds
        set state = 'released'
        where state = 'held' and expires_at <= t
        returning account_id, minute_at, day_at
    loop
        perform pingmee_private.gemini_live_refund(abandoned.account_id, abandoned.minute_at, abandoned.day_at);
    end loop;
    delete from pingmee_private.gemini_live_holds
    where state <> 'held' and expires_at < t - interval '1 day';
    delete from pingmee_private.gemini_live_attempts where started_at < t - interval '2 days';

    -- A duplicated admission RPC never authorizes a second mint.
    if exists (select 1 from pingmee_private.gemini_live_holds where reservation_id = p_reservation)
    then return false; end if;

    if exists (select 1 from pingmee_private.gemini_live_attempts where
        (bucket = 'minute' and started_at = m and used >= 20) or
        (bucket = 'day' and started_at = d and used >= 2000) or
        (bucket = 'minute:' || p_account and started_at = m and used >= 4) or
        (bucket = 'day:' || p_account and started_at = d and used >= 120)
    ) then return false; end if;

    -- Includes reservations and committed calls made by the existing shared assistant.
    if exists (select 1 from pingmee_private.gemini_usage where
        (bucket = 'minute' and started_at = m and used >= 20) or
        (bucket = 'day' and started_at = d and used >= 500) or
        (bucket = 'minute:' || p_account and started_at = m and used >= 4) or
        (bucket = 'day:' || p_account and started_at = d and used >= 30)
    ) then return false; end if;

    insert into pingmee_private.gemini_live_attempts as q(bucket, started_at, used)
    values ('minute',m,1),('day',d,1),('minute:'||p_account,m,1),('day:'||p_account,d,1)
    on conflict (bucket) do update set started_at = excluded.started_at,
        used = case when q.started_at = excluded.started_at then q.used + 1 else 1 end;
    insert into pingmee_private.gemini_usage as q(bucket, started_at, used)
    values ('minute',m,1),('day',d,1),('minute:'||p_account,m,1),('day:'||p_account,d,1)
    on conflict (bucket) do update set started_at = excluded.started_at,
        used = case when q.started_at = excluded.started_at then q.used + 1 else 1 end;
    insert into pingmee_private.gemini_live_holds
    values (p_reservation, p_account, m, d, t + interval '90 seconds', 'held');
    return true;
end;
$$;

create or replace function public.pingmee_settle_gemini_live(
    p_account uuid, p_reservation uuid, p_success boolean
) returns boolean language plpgsql security invoker set search_path = '' as $$
declare
    h pingmee_private.gemini_live_holds%rowtype;
begin
    if p_account is null or p_reservation is null or p_success is null then return false; end if;
    perform pg_catalog.pg_advisory_xact_lock(672032, 19425);
    select * into h from pingmee_private.gemini_live_holds
    where reservation_id = p_reservation and account_id = p_account;
    if not found then return false; end if;
    if h.state = 'committed' then return p_success; end if;
    if h.state = 'released' then return not p_success; end if;

    if not p_success or h.expires_at <= clock_timestamp() then
        perform pingmee_private.gemini_live_refund(h.account_id, h.minute_at, h.day_at);
        update pingmee_private.gemini_live_holds set state = 'released'
        where reservation_id = p_reservation;
        return not p_success;
    end if;
    update pingmee_private.gemini_live_holds set state = 'committed'
    where reservation_id = p_reservation;
    return true;
end;
$$;

revoke all on function public.pingmee_begin_gemini_live(uuid, uuid) from public, anon, authenticated;
revoke all on function public.pingmee_settle_gemini_live(uuid, uuid, boolean) from public, anon, authenticated;
grant execute on function public.pingmee_begin_gemini_live(uuid, uuid) to service_role;
grant execute on function public.pingmee_settle_gemini_live(uuid, uuid, boolean) to service_role;
commit;
