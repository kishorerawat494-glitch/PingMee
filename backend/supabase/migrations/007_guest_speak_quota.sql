-- Isolated Guest Speak ledger. No guest tokens, install IDs, reminder data, or
-- Auth/RLS user identities are stored here. Apply in staging before Edge deployment.
begin;
create schema if not exists pingmee_private;

create table if not exists pingmee_private.guest_speak_accounts (
    guest_id uuid primary key,
    created_at timestamptz not null default now(),
    saved_count smallint not null default 0 check (saved_count between 0 and 5),
    mint_attempts smallint not null default 0 check (mint_attempts between 0 and 12)
);
create table if not exists pingmee_private.guest_speak_holds (
    guest_id uuid not null references pingmee_private.guest_speak_accounts(guest_id),
    operation_id uuid not null,
    requested smallint not null check (requested between 1 and 5),
    granted smallint not null check (granted between 1 and requested),
    settled smallint check (settled between 0 and granted),
    created_at timestamptz not null default now(),
    primary key (guest_id,operation_id)
);
create index if not exists guest_speak_pending_idx on pingmee_private.guest_speak_holds(guest_id)
    where settled is null;
create table if not exists pingmee_private.guest_speak_rates (
    bucket text primary key,
    minute_at timestamptz not null,
    minute_count int not null check (minute_count > 0),
    day_at timestamptz not null,
    day_count int not null check (day_count > 0)
);
create index if not exists guest_speak_rates_days_idx on pingmee_private.guest_speak_rates(day_at);

alter table pingmee_private.guest_speak_accounts enable row level security;
alter table pingmee_private.guest_speak_holds enable row level security;
alter table pingmee_private.guest_speak_rates enable row level security;
revoke all on pingmee_private.guest_speak_accounts,pingmee_private.guest_speak_holds,pingmee_private.guest_speak_rates
    from public,anon,authenticated,service_role;

-- Internal limiter used only by dedicated service-only wrappers below. Each
-- limiter has a global lock and tracks atomic global and guest UTC minute/day caps.
create or replace function pingmee_private.guest_speak_hit(
    p_kind text,p_guest uuid,p_global_min int,p_global_day int,p_guest_min int,p_guest_day int
) returns boolean language plpgsql security invoker set search_path='' as $$
declare
    t timestamptz;
    m timestamptz;
    d timestamptz;
    lane text:=p_kind||':'||p_guest::text;
begin
    if p_guest is null then return false; end if;
    perform pg_catalog.pg_advisory_xact_lock(672033,pg_catalog.hashtext(p_kind));
    t:=pg_catalog.clock_timestamp();
    m:=pg_catalog.date_trunc('minute',t,'UTC');
    d:=pg_catalog.date_trunc('day',t,'UTC');
    if exists (
        select 1 from pingmee_private.guest_speak_rates r
        where (r.bucket=p_kind and (r.minute_at=m and r.minute_count>=p_global_min or r.day_at=d and r.day_count>=p_global_day))
           or (r.bucket=lane and (r.minute_at=m and r.minute_count>=p_guest_min or r.day_at=d and r.day_count>=p_guest_day))
    ) then return false; end if;
    insert into pingmee_private.guest_speak_rates as r(bucket,minute_at,minute_count,day_at,day_count)
        values (p_kind,m,1,d,1), (lane,m,1,d,1)
    on conflict (bucket) do update set
        minute_at=excluded.minute_at, minute_count=case when r.minute_at=m then r.minute_count+1 else 1 end,
        day_at=excluded.day_at, day_count=case when r.day_at=d then r.day_count+1 else 1 end;
    -- Expiration is for rate counters only. Never delete an unconfirmed hold.
    delete from pingmee_private.guest_speak_rates
    where day_at<d-interval '2 days' and (bucket=p_kind or bucket like p_kind||':%');
    return true;
end $$;

-- Count proof requests before calling the verifier, even when the proof fails.
create or replace function public.pingmee_guest_bootstrap_begin(p_guest uuid)
returns jsonb language plpgsql security definer set search_path='' as $$
begin
    if not pingmee_private.guest_speak_hit('bootstrap',p_guest,20,500,3,12)
        then return '{"status":"rate_limited"}'::jsonb; end if;
    return '{"status":"ok"}'::jsonb;
end $$;

create or replace function public.pingmee_guest_bootstrap_finish(p_guest uuid)
returns jsonb language plpgsql security definer set search_path='' as $$
begin
    if p_guest is null then return '{"status":"conflict"}'::jsonb; end if;
    insert into pingmee_private.guest_speak_accounts(guest_id) values (p_guest) on conflict (guest_id) do nothing;
    return '{"status":"ok"}'::jsonb;
end $$;

create or replace function public.pingmee_guest_mint(p_guest uuid)
returns jsonb language plpgsql security definer set search_path='' as $$
declare
    account pingmee_private.guest_speak_accounts%rowtype;
    held int;
begin
    select * into account from pingmee_private.guest_speak_accounts where guest_id=p_guest for update;
    if not found then return '{"status":"unknown_guest"}'::jsonb; end if;
    if not pingmee_private.guest_speak_hit('mint',p_guest,10,200,3,8)
        then return '{"status":"rate_limited"}'::jsonb; end if;
    select coalesce(sum(granted),0) into held from pingmee_private.guest_speak_holds where guest_id=p_guest and settled is null;
    if account.saved_count+held>=5 or account.mint_attempts>=12
        then return '{"status":"exhausted"}'::jsonb; end if;
    -- A failed or uncertain upstream response still consumes the attempt. There is
    -- no cross-transaction refund, so retries cannot bypass provider spend limits.
    update pingmee_private.guest_speak_accounts set mint_attempts=mint_attempts+1 where guest_id=p_guest;
    return '{"status":"ok"}'::jsonb;
end $$;

create or replace function public.pingmee_guest_reserve(p_guest uuid,p_operation uuid,p_count int)
returns jsonb language plpgsql security definer set search_path='' as $$
declare
    account pingmee_private.guest_speak_accounts%rowtype;
    op pingmee_private.guest_speak_holds%rowtype;
    available int;
    held int;
    history int;
begin
    if p_guest is null or p_operation is null or p_count is null or p_count not between 1 and 5
        then return '{"status":"conflict"}'::jsonb; end if;
    select * into account from pingmee_private.guest_speak_accounts where guest_id=p_guest for update;
    if not found then return '{"status":"unknown_guest"}'::jsonb; end if;
    if not pingmee_private.guest_speak_hit('reserve',p_guest,60,1200,12,50)
        then return '{"status":"rate_limited"}'::jsonb; end if;
    select * into op from pingmee_private.guest_speak_holds where guest_id=p_guest and operation_id=p_operation;
    if found then
        if op.requested<>p_count then return '{"status":"conflict"}'::jsonb; end if;
        -- A settled operation is never a fresh authorization.
        return jsonb_build_object('status','ok','granted',case when op.settled is null then op.granted else 0 end);
    end if;
    select coalesce(sum(granted) filter (where settled is null),0),count(*) into held,history
        from pingmee_private.guest_speak_holds where guest_id=p_guest;
    available:=least(p_count,5-account.saved_count-held);
    if available<=0 or history>=64 or account.mint_attempts=0
        then return '{"status":"ok","granted":0}'::jsonb; end if;
    insert into pingmee_private.guest_speak_holds(guest_id,operation_id,requested,granted)
        values(p_guest,p_operation,p_count,available);
    return jsonb_build_object('status','ok','granted',available);
end $$;

create or replace function public.pingmee_guest_settle(p_guest uuid,p_operation uuid,p_count int)
returns jsonb language plpgsql security definer set search_path='' as $$
declare
    account pingmee_private.guest_speak_accounts%rowtype;
    op pingmee_private.guest_speak_holds%rowtype;
begin
    if p_guest is null or p_operation is null or p_count is null or p_count not between 0 and 5
        then return '{"status":"conflict"}'::jsonb; end if;
    select * into account from pingmee_private.guest_speak_accounts where guest_id=p_guest for update;
    if not found then return '{"status":"unknown_guest"}'::jsonb; end if;
    if not pingmee_private.guest_speak_hit('settle',p_guest,60,1200,12,60)
        then return '{"status":"rate_limited"}'::jsonb; end if;
    select * into op from pingmee_private.guest_speak_holds where guest_id=p_guest and operation_id=p_operation;
    if not found then return '{"status":"not_found"}'::jsonb; end if;
    if op.settled is not null then
        if op.settled=p_count then return '{"status":"ok"}'::jsonb; end if;
        return '{"status":"conflict"}'::jsonb;
    end if;
    if p_count>op.granted or account.saved_count+p_count>5 then return '{"status":"conflict"}'::jsonb; end if;
    update pingmee_private.guest_speak_holds set settled=p_count where guest_id=p_guest and operation_id=p_operation;
    update pingmee_private.guest_speak_accounts set saved_count=saved_count+p_count where guest_id=p_guest;
    return '{"status":"ok"}'::jsonb;
end $$;

revoke all on function pingmee_private.guest_speak_hit(text,uuid,int,int,int,int) from public,anon,authenticated,service_role;
revoke all on function public.pingmee_guest_bootstrap_begin(uuid),public.pingmee_guest_bootstrap_finish(uuid),public.pingmee_guest_mint(uuid),
    public.pingmee_guest_reserve(uuid,uuid,int),public.pingmee_guest_settle(uuid,uuid,int) from public,anon,authenticated;
grant execute on function public.pingmee_guest_bootstrap_begin(uuid),public.pingmee_guest_bootstrap_finish(uuid),public.pingmee_guest_mint(uuid),
    public.pingmee_guest_reserve(uuid,uuid,int),public.pingmee_guest_settle(uuid,uuid,int) to service_role;
commit;
