-- Build 125. Billing catalog/tracking and private Web Forms. No payments or product gates.
-- Keep launch access open. Prices are intentionally unpublished pending owner approval.
begin;

create schema pingmee_billing_private;
create schema pingmee_forms_private;
revoke all on schema pingmee_billing_private, pingmee_forms_private from public, anon, authenticated, service_role;

create table pingmee_billing_private.billing_plans (
  plan_id text primary key,
  display_key text not null,
  is_paid boolean not null,
  min_members int not null default 1 check (min_members >= 1),
  max_members int not null check (max_members >= min_members),
  feature_flags jsonb not null default '{}'::jsonb check (jsonb_typeof(feature_flags) = 'object'),
  sort_order int not null,
  is_active boolean not null default true,
  updated_at timestamptz not null default now()
);

create table pingmee_billing_private.billing_prices (
  price_id text primary key,
  plan_id text not null references pingmee_billing_private.billing_plans(plan_id) on delete restrict,
  billing_cycle text not null check (billing_cycle in ('monthly', 'semi_annual', 'annual')),
  duration_months int not null check (
    (billing_cycle, duration_months) in (('monthly',1), ('semi_annual',6), ('annual',12))
  ),
  currency text not null default 'INR' check (currency ~ '^[A-Z]{3}$'),
  amount_minor bigint not null check (amount_minor >= 0),
  is_active boolean not null default true,
  created_at timestamptz not null default now(),
  unique (plan_id, price_id)
);
create unique index billing_prices_one_active_cycle
  on pingmee_billing_private.billing_prices(plan_id, billing_cycle, currency) where is_active;

create table pingmee_billing_private.user_subscriptions (
  subscription_id uuid primary key default gen_random_uuid(),
  owner_auth_id uuid not null references auth.users(id) on delete cascade,
  plan_id text not null references pingmee_billing_private.billing_plans(plan_id) on delete restrict,
  price_id text not null references pingmee_billing_private.billing_prices(price_id) on delete restrict,
  max_members_override int check (max_members_override >= 1),
  status text not null check (status in ('active', 'past_due', 'canceled', 'expired')),
  provider text not null default 'manual',
  provider_subscription_id text,
  starts_at timestamptz not null default now(),
  current_period_end timestamptz not null check (current_period_end > starts_at),
  canceled_at timestamptz,
  updated_at timestamptz not null default now(),
  foreign key (plan_id, price_id)
    references pingmee_billing_private.billing_prices(plan_id, price_id) on delete restrict,
  unique (subscription_id, owner_auth_id)
);
create unique index user_subscriptions_one_open
  on pingmee_billing_private.user_subscriptions(owner_auth_id) where status in ('active', 'past_due');
create index user_subscriptions_owner on pingmee_billing_private.user_subscriptions(owner_auth_id);
create index user_subscriptions_price on pingmee_billing_private.user_subscriptions(price_id);

create table pingmee_billing_private.subscription_seats (
  seat_id uuid primary key default gen_random_uuid(),
  subscription_id uuid not null,
  owner_auth_id uuid not null references auth.users(id) on delete cascade,
  member_auth_id uuid not null references auth.users(id) on delete cascade,
  family_id uuid references public.family_groups(family_id) on delete set null,
  status text not null default 'active' check (status in ('active', 'revoked')),
  granted_at timestamptz not null default now(),
  revoked_at timestamptz,
  check (owner_auth_id <> member_auth_id),
  foreign key (subscription_id, owner_auth_id)
    references pingmee_billing_private.user_subscriptions(subscription_id, owner_auth_id) on delete cascade
);
create unique index subscription_seats_one_active
  on pingmee_billing_private.subscription_seats(subscription_id, member_auth_id) where status = 'active';
create index subscription_seats_subscription on pingmee_billing_private.subscription_seats(subscription_id);
create index subscription_seats_owner on pingmee_billing_private.subscription_seats(owner_auth_id);
create index subscription_seats_member on pingmee_billing_private.subscription_seats(member_auth_id);
create index subscription_seats_family on pingmee_billing_private.subscription_seats(family_id);

create table pingmee_billing_private.billing_payment_events (
  event_id uuid primary key default gen_random_uuid(),
  provider text not null,
  provider_event_id text not null unique,
  subscription_id uuid references pingmee_billing_private.user_subscriptions(subscription_id) on delete set null,
  owner_auth_id uuid references auth.users(id) on delete set null,
  price_id text references pingmee_billing_private.billing_prices(price_id) on delete restrict,
  event_type text not null,
  payload jsonb not null default '{}'::jsonb check (jsonb_typeof(payload) = 'object'),
  processed_at timestamptz not null default now()
);
create index billing_payment_events_owner on pingmee_billing_private.billing_payment_events(owner_auth_id);
create index billing_payment_events_subscription on pingmee_billing_private.billing_payment_events(subscription_id);
create index billing_payment_events_price on pingmee_billing_private.billing_payment_events(price_id);

create table pingmee_billing_private.billing_runtime_config (
  id smallint primary key default 1 check (id = 1),
  enforcement_enabled boolean not null default false,
  free_launch_mode boolean not null default true,
  updated_at timestamptz not null default now()
);
create table pingmee_billing_private.user_sign_in_events (
  id uuid primary key default gen_random_uuid(),
  user_auth_id uuid not null references auth.users(id) on delete cascade,
  platform text not null check (platform in ('web','android')),
  locale_code text,
  client_version text,
  signed_in_at timestamptz not null default now()
);
create index user_sign_in_events_by_user
  on pingmee_billing_private.user_sign_in_events(user_auth_id, signed_in_at desc);

create table pingmee_forms_private.waitlist_signups (
  id uuid primary key default gen_random_uuid(),
  email text not null unique,
  locale_code text,
  created_at timestamptz not null default now()
);
create table pingmee_forms_private.contact_submissions (
  id uuid primary key default gen_random_uuid(),
  name text not null,
  email text not null,
  topic text not null,
  message text not null,
  locale_code text,
  created_at timestamptz not null default now()
);

alter table pingmee_billing_private.billing_plans enable row level security;
alter table pingmee_billing_private.billing_prices enable row level security;
alter table pingmee_billing_private.user_subscriptions enable row level security;
alter table pingmee_billing_private.subscription_seats enable row level security;
alter table pingmee_billing_private.billing_payment_events enable row level security;
alter table pingmee_billing_private.billing_runtime_config enable row level security;
alter table pingmee_billing_private.user_sign_in_events enable row level security;
alter table pingmee_forms_private.waitlist_signups enable row level security;
alter table pingmee_forms_private.contact_submissions enable row level security;
revoke all on all tables in schema pingmee_billing_private, pingmee_forms_private from public, anon, authenticated, service_role;

insert into pingmee_billing_private.billing_plans
  (plan_id, display_key, is_paid, min_members, max_members, sort_order)
values
  ('starter_free','starter_free',false,1,1,10),
  ('individual','individual',true,1,1,20),
  ('family','family',true,1,5,30),
  ('mega','mega',true,1,15,40);
insert into pingmee_billing_private.billing_prices
  (price_id, plan_id, billing_cycle, duration_months, currency, amount_minor, is_active)
select p.plan_id || '_' || c.months || 'm_inr', p.plan_id, c.cycle, c.months, 'INR', 0, false
from pingmee_billing_private.billing_plans p
cross join (values ('monthly',1),('semi_annual',6),('annual',12)) c(cycle,months)
where p.is_paid;
insert into pingmee_billing_private.billing_runtime_config default values;

-- Evaluate the DB row, not a user-controlled claim; also stops stale tokens for deleted users.
create function pingmee_billing_private.require_actor() returns uuid
language plpgsql security definer set search_path = ''
as $$
declare actor uuid := auth.uid();
begin
  if actor is null or coalesce(auth.jwt()->>'is_anonymous','false') = 'true' or not exists (
    select 1 from auth.users u where u.id = actor and u.deleted_at is null and u.is_anonymous is false
  ) then raise insufficient_privilege; end if;
  return actor;
end;
$$;

create function pingmee_billing_private.clean_locale(value text) returns text
language plpgsql immutable set search_path = ''
as $$
declare tag text := nullif(btrim(value), '');
begin
  -- No allowlist: new website languages need no SQL migration.
  if tag is not null and (length(tag) > 35 or tag !~ '^[A-Za-z]{2,8}(-[A-Za-z0-9]{1,8})*$') then
    raise exception using errcode = '22023', message = 'Invalid locale';
  end if;
  return tag;
end;
$$;

create function public.pingmee_get_billing_catalog_v1() returns jsonb
language sql stable security definer set search_path = ''
as $$
  select jsonb_build_object(
    'plans', coalesce((select jsonb_agg(jsonb_build_object(
      'plan_id', p.plan_id, 'display_key', p.display_key, 'is_paid', p.is_paid,
      'min_members', p.min_members, 'max_members', p.max_members, 'feature_flags', p.feature_flags,
      'sort_order', p.sort_order
    ) order by p.sort_order, p.plan_id) from pingmee_billing_private.billing_plans p where p.is_active), '[]'::jsonb),
    'prices', (select jsonb_object_agg(c.cycle, coalesce((
      select jsonb_agg(jsonb_build_object(
        'price_id', x.price_id, 'plan_id', x.plan_id, 'billing_cycle', x.billing_cycle,
        'duration_months', x.duration_months, 'currency', x.currency, 'amount_minor', x.amount_minor
      ) order by p.sort_order, x.currency, x.price_id)
      from pingmee_billing_private.billing_prices x
      join pingmee_billing_private.billing_plans p using (plan_id)
      where x.is_active and p.is_active and x.billing_cycle = c.cycle
    ), '[]'::jsonb)) from (values ('monthly'),('semi_annual'),('annual')) c(cycle)),
    'enforcement_enabled', coalesce((select enforcement_enabled from pingmee_billing_private.billing_runtime_config where id = 1), false),
    'free_launch_mode', coalesce((select free_launch_mode from pingmee_billing_private.billing_runtime_config where id = 1), true)
  );
$$;

create function public.pingmee_get_effective_entitlement_v1() returns jsonb
language plpgsql security definer set search_path = ''
as $$
declare
  actor uuid := pingmee_billing_private.require_actor();
  checked_at timestamptz := clock_timestamp();
  sub pingmee_billing_private.user_subscriptions%rowtype;
  plan pingmee_billing_private.billing_plans%rowtype;
  runtime pingmee_billing_private.billing_runtime_config%rowtype;
  origin text := 'free';
  used bigint := 0;
begin
  select * into sub from pingmee_billing_private.user_subscriptions s
  where s.owner_auth_id = actor and s.status = 'active' and s.starts_at <= checked_at and s.current_period_end > checked_at;
  if found then origin := 'owner'; else
    select s.* into sub
    from pingmee_billing_private.subscription_seats seat
    join pingmee_billing_private.user_subscriptions s using (subscription_id)
    join pingmee_billing_private.billing_plans p using (plan_id)
    join auth.users u on u.id = s.owner_auth_id and u.deleted_at is null and u.is_anonymous is false
    where seat.member_auth_id = actor and seat.status = 'active'
      and s.status = 'active' and s.starts_at <= checked_at and s.current_period_end > checked_at
    order by p.is_paid desc, p.sort_order desc, s.current_period_end desc, s.subscription_id
    limit 1;
    if found then origin := 'shared_seat'; end if;
  end if;
  select * into strict plan from pingmee_billing_private.billing_plans p
    where p.plan_id = coalesce(sub.plan_id, 'starter_free');
  select * into runtime from pingmee_billing_private.billing_runtime_config where id = 1;
  if sub.subscription_id is not null then
    select count(*) into used from pingmee_billing_private.subscription_seats seat
    join auth.users u on u.id = seat.member_auth_id and u.deleted_at is null and u.is_anonymous is false
    where seat.subscription_id = sub.subscription_id and seat.status = 'active';
  end if;
  return jsonb_build_object(
    'enforcement_enabled', coalesce(runtime.enforcement_enabled,false),
    'free_launch_mode', coalesce(runtime.free_launch_mode,true),
    'access_unlocked', not coalesce(runtime.enforcement_enabled,false) or plan.is_paid,
    'source', origin, 'plan_id', plan.plan_id, 'price_id', sub.price_id,
    'max_members', coalesce(sub.max_members_override,plan.max_members),
    'active_seats_used', used, 'current_period_end', sub.current_period_end, 'feature_flags', plan.feature_flags
  );
end;
$$;

create function public.pingmee_manage_subscription_seat_v1(
  p_action text, p_member_auth_id uuid, p_family_id uuid default null
) returns jsonb
language plpgsql security definer set search_path = ''
as $$
declare
  actor uuid := pingmee_billing_private.require_actor();
  sub pingmee_billing_private.user_subscriptions%rowtype;
  cap int;
  used bigint;
  changed boolean := false;
  changed_id uuid;
  eligible_count bigint;
begin
  if p_action is null or p_action not in ('add','remove') or p_member_auth_id is null or p_member_auth_id = actor then
    raise exception using errcode = '22023', message = 'Invalid seat request';
  end if;
  -- One owner-scoped lock serializes all add/remove requests against the same capacity.
  select * into sub from pingmee_billing_private.user_subscriptions s
    where s.owner_auth_id = actor and s.status = 'active'
      and s.starts_at <= clock_timestamp() and s.current_period_end > clock_timestamp()
    for update;
  if not found or sub.current_period_end <= clock_timestamp() then raise insufficient_privilege; end if;
  select coalesce(sub.max_members_override, p.max_members) into strict cap
    from pingmee_billing_private.billing_plans p where p.plan_id = sub.plan_id for share;

  if p_action = 'add' then
    perform 1 from auth.users u
      where u.id = p_member_auth_id and u.deleted_at is null and u.is_anonymous is false for share;
    if not found then raise insufficient_privilege; end if;
    if p_family_id is not null then
      select count(distinct eligible.uuid) into eligible_count from (
        select p.uuid from public.family_members m join public.profiles p on p.user_id = m.relative_id
        where m.family_id = p_family_id and m.status = 'active' and p.uuid in (actor,p_member_auth_id)
        order by p.uuid for share of m,p
      ) eligible;
      if eligible_count <> 2 then raise insufficient_privilege; end if;
    end if;

    if not exists (select 1 from pingmee_billing_private.subscription_seats seat
      where seat.subscription_id = sub.subscription_id and seat.member_auth_id = p_member_auth_id and seat.status = 'active') then
      select count(*) into used from pingmee_billing_private.subscription_seats seat
      join auth.users u on u.id = seat.member_auth_id and u.deleted_at is null and u.is_anonymous is false
      where seat.subscription_id = sub.subscription_id and seat.status = 'active';
      if used + 1 >= cap then
        raise exception using errcode = '23514', message = 'Plan seat limit reached';
      end if;
      insert into pingmee_billing_private.subscription_seats
        (subscription_id, owner_auth_id, member_auth_id, family_id)
      values (sub.subscription_id, actor, p_member_auth_id, p_family_id) returning seat_id into changed_id;
      changed := true;
    end if;
  else
    -- Revocation must remain possible for a departed member or an over-cap plan.
    update pingmee_billing_private.subscription_seats seat set status = 'revoked', revoked_at = clock_timestamp()
      where seat.subscription_id = sub.subscription_id and seat.member_auth_id = p_member_auth_id
        and seat.status = 'active' and (p_family_id is null or seat.family_id = p_family_id)
      returning seat_id into changed_id;
    changed := found;
  end if;

  select count(*) into used from pingmee_billing_private.subscription_seats seat
  join auth.users u on u.id = seat.member_auth_id and u.deleted_at is null and u.is_anonymous is false
  where seat.subscription_id = sub.subscription_id and seat.status = 'active';
  return jsonb_build_object('changed',changed,'seat_id',changed_id,'max_members',cap,'active_seats_used',used);
end;
$$;

create function public.pingmee_record_sign_in_v1(p_platform text, p_locale text default null, p_client_version text default null)
returns jsonb language plpgsql security definer set search_path = ''
as $$
declare
  actor uuid := pingmee_billing_private.require_actor();
  client text := nullif(btrim(p_client_version),'');
begin
  if p_platform is null or p_platform not in ('web','android')
    or (client is not null and (length(client) > 64 or client !~ '^[A-Za-z0-9._+-]+$')) then
    raise exception using errcode = '22023', message = 'Invalid sign-in context';
  end if;
  insert into pingmee_billing_private.user_sign_in_events(user_auth_id,platform,locale_code,client_version)
    values (actor,p_platform,pingmee_billing_private.clean_locale(p_locale),client);
  return jsonb_build_object('recorded',true);
end;
$$;

create function pingmee_forms_private.clean_email(value text) returns text
language plpgsql immutable set search_path = ''
as $$
declare addr text := btrim(value); local_part text := split_part(addr,'@',1);
begin
  if addr is null or length(addr) > 254 or length(local_part) > 64
    or local_part like '.%' or local_part like '%.' or position('..' in local_part) > 0
    or addr !~ '^[A-Za-z0-9.!#$%&''*+/=?^_`{|}~-]+@[A-Za-z0-9]([A-Za-z0-9-]*[A-Za-z0-9])?(\.[A-Za-z0-9]([A-Za-z0-9-]*[A-Za-z0-9])?)+$' then
    raise exception using errcode = '22023', message = 'Invalid email';
  end if;
  return addr;
end;
$$;

create function public.pingmee_web_join_waitlist(p_email text, p_locale_code text default null)
returns jsonb language plpgsql security definer set search_path = ''
as $$
begin
  insert into pingmee_forms_private.waitlist_signups(email, locale_code)
    values (lower(pingmee_forms_private.clean_email(p_email)), pingmee_billing_private.clean_locale(p_locale_code))
    on conflict (email) do nothing;
  return jsonb_build_object('created',found);
end;
$$;

create function public.pingmee_web_record_contact(
  p_name text, p_email text, p_topic text, p_message text, p_locale_code text default null
) returns jsonb language plpgsql security definer set search_path = ''
as $$
declare sender text := btrim(p_name); message_text text := btrim(p_message);
begin
  if sender is null or length(sender) not between 1 and 120 or sender ~ '[[:cntrl:]]'
    or message_text is null or length(message_text) not between 1 and 3000
    or p_topic is null or p_topic not in ('support','waitlist','business','privacy','general') then
    raise exception using errcode = '22023', message = 'Invalid contact submission';
  end if;
  insert into pingmee_forms_private.contact_submissions(name,email,topic,message,locale_code)
    values (sender,pingmee_forms_private.clean_email(p_email),p_topic,message_text,pingmee_billing_private.clean_locale(p_locale_code));
  return jsonb_build_object('created',true);
end;
$$;

-- FK unlinking retains accounting metadata, not arbitrary provider payload or personal fields.
-- This also covers rows linked only through a subscription at the time of hard deletion.
create function pingmee_billing_private.redact_unlinked_payment_event() returns trigger
language plpgsql set search_path = ''
as $$
begin
  if (old.owner_auth_id is not null and new.owner_auth_id is null)
    or (old.subscription_id is not null and new.subscription_id is null) then
    new.payload := '{}'::jsonb;
  end if;
  return new;
end;
$$;
create trigger redact_unlinked_payment_event
  before update of owner_auth_id, subscription_id on pingmee_billing_private.billing_payment_events
  for each row execute function pingmee_billing_private.redact_unlinked_payment_event();

-- 009/012/025 Auth BEFORE DELETE hooks remain untouched. All new FK actions
-- run as part of the same hard Auth delete and roll back if the purge is blocked.
revoke all on all functions in schema pingmee_billing_private, pingmee_forms_private from public, anon, authenticated, service_role;
revoke all on function public.pingmee_get_billing_catalog_v1(),
  public.pingmee_get_effective_entitlement_v1(),
  public.pingmee_manage_subscription_seat_v1(text,uuid,uuid),
  public.pingmee_record_sign_in_v1(text,text,text),
  public.pingmee_web_join_waitlist(text,text),
  public.pingmee_web_record_contact(text,text,text,text,text) from public, anon, authenticated, service_role;
grant execute on function public.pingmee_get_billing_catalog_v1() to anon, authenticated;
grant execute on function public.pingmee_get_effective_entitlement_v1(),
  public.pingmee_manage_subscription_seat_v1(text,uuid,uuid),
  public.pingmee_record_sign_in_v1(text,text,text) to authenticated;
grant execute on function public.pingmee_web_join_waitlist(text,text),
  public.pingmee_web_record_contact(text,text,text,text,text) to service_role;

commit;
