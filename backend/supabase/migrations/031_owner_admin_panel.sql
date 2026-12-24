-- Owner-only admin catalog management. Local release candidate; do not deploy without approval.
-- No owner is seeded and no payment or entitlement-enforcement switch is exposed.
begin;
create schema pingmee_admin_private;
revoke all on schema pingmee_admin_private from public, anon, authenticated, service_role;

create table pingmee_admin_private.owners (
  user_auth_id uuid primary key references auth.users(id) on delete cascade,
  is_active boolean not null default true,
  granted_at timestamptz not null default now()
);
create table pingmee_admin_private.price_drafts (
  draft_id uuid primary key,
  plan_id text not null references pingmee_billing_private.billing_plans(plan_id) on delete restrict,
  billing_cycle text not null check (billing_cycle in ('monthly','semi_annual','annual')),
  currency text not null check (currency = 'INR'),
  amount_minor bigint not null check (amount_minor between 1 and 9007199254740991),
  expected_active_price_id text references pingmee_billing_private.billing_prices(price_id) on delete restrict,
  created_by uuid references auth.users(id) on delete set null,
  created_at timestamptz not null default now(),
  published_price_id text unique references pingmee_billing_private.billing_prices(price_id) on delete restrict,
  published_at timestamptz,
  check ((published_price_id is null) = (published_at is null))
);
create table pingmee_admin_private.catalog_audit (
  audit_id uuid primary key default gen_random_uuid(),
  actor_auth_id uuid references auth.users(id) on delete set null,
  action text not null check (action in ('plan_updated','price_draft_saved','price_published')),
  target_key text not null,
  change jsonb not null check (jsonb_typeof(change) = 'object'),
  created_at timestamptz not null default now()
);
create index pingmee_admin_audit_recent on pingmee_admin_private.catalog_audit(created_at desc);
create index pingmee_admin_drafts_recent on pingmee_admin_private.price_drafts(created_at desc);
create index pingmee_admin_sign_in_recent on pingmee_billing_private.user_sign_in_events(signed_in_at desc);
create index pingmee_admin_waitlist_recent on pingmee_forms_private.waitlist_signups(created_at desc);
create index pingmee_admin_contact_recent on pingmee_forms_private.contact_submissions(created_at desc);
alter table pingmee_admin_private.owners enable row level security;
alter table pingmee_admin_private.price_drafts enable row level security;
alter table pingmee_admin_private.catalog_audit enable row level security;
revoke all on all tables in schema pingmee_admin_private from public, anon, authenticated, service_role;

-- The RPC owner can read private tables, so every entry point must call this guard.
-- Evaluate server-backed membership, verified email, the actual unrevoked session, and MFA.
create function pingmee_admin_private.require_owner(p_require_mfa boolean) returns uuid
language plpgsql security definer set search_path = ''
as $$
declare
  actor uuid := pingmee_billing_private.require_actor();
  session_key text := auth.jwt()->>'session_id';
begin
  if not exists (
    select 1 from pingmee_admin_private.owners o
    join auth.users u on u.id = o.user_auth_id
    where o.user_auth_id = actor and o.is_active and u.email_confirmed_at is not null
  ) or session_key is null
  or session_key !~ '^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$'
  then raise insufficient_privilege; end if;
  if not exists (select 1 from auth.sessions s where s.id = session_key::uuid and s.user_id = actor)
  then raise insufficient_privilege; end if;
  if p_require_mfa and (
    coalesce(auth.jwt()->>'aal','aal1') <> 'aal2'
    or not exists (select 1 from auth.mfa_factors f
      where f.user_id = actor and f.status::text = 'verified' and f.factor_type::text = 'totp')
  ) then raise insufficient_privilege; end if;
  return actor;
end;
$$;

create function pingmee_admin_private.audit(p_actor uuid, p_action text, p_target text, p_change jsonb)
returns void language sql set search_path = ''
as $$
  insert into pingmee_admin_private.catalog_audit(actor_auth_id,action,target_key,change)
  values (p_actor,p_action,p_target,p_change);
$$;

-- Owner-only AAL1 preflight. Returns no private customer or catalog data.
create function public.pingmee_admin_access_v1() returns jsonb
language plpgsql security definer set search_path = ''
as $$
declare actor uuid := pingmee_admin_private.require_owner(false);
begin
  return jsonb_build_object('ready', coalesce(auth.jwt()->>'aal','aal1') = 'aal2'
    and exists (select 1 from auth.mfa_factors f
      where f.user_id=actor and f.status::text='verified' and f.factor_type::text='totp'));
end;
$$;

create function public.pingmee_admin_dashboard_v1() returns jsonb
language plpgsql security definer set search_path = ''
as $$
declare
  actor uuid := pingmee_admin_private.require_owner(true);
  at_time timestamptz := clock_timestamp();
begin
  return jsonb_build_object(
    'checked_at', at_time,
    'runtime', (select jsonb_build_object('enforcement_enabled',enforcement_enabled,'free_launch_mode',free_launch_mode)
      from pingmee_billing_private.billing_runtime_config where id=1),
    'metrics',jsonb_build_object(
      'registered_accounts',(select count(*) from auth.users u where u.deleted_at is null and u.is_anonymous is false),
      'signed_in_7d',(select count(distinct e.user_auth_id) from pingmee_billing_private.user_sign_in_events e
        join auth.users u on u.id=e.user_auth_id where e.signed_in_at > at_time - interval '7 days' and u.deleted_at is null and u.is_anonymous is false),
      'signed_in_30d',(select count(distinct e.user_auth_id) from pingmee_billing_private.user_sign_in_events e
        join auth.users u on u.id=e.user_auth_id where e.signed_in_at > at_time - interval '30 days' and u.deleted_at is null and u.is_anonymous is false),
      'active_subscriptions',(select count(*) from pingmee_billing_private.user_subscriptions s
        where s.status='active' and s.starts_at<=at_time and s.current_period_end>at_time),
      'active_seats',(select count(*) from pingmee_billing_private.subscription_seats seat
        join pingmee_billing_private.user_subscriptions s using(subscription_id)
        join auth.users u on u.id=seat.member_auth_id and u.deleted_at is null and u.is_anonymous is false
        where seat.status='active' and s.status='active' and s.starts_at<=at_time and s.current_period_end>at_time),
      'waitlist_total',(select count(*) from pingmee_forms_private.waitlist_signups),
      'waitlist_30d',(select count(*) from pingmee_forms_private.waitlist_signups where created_at>at_time-interval '30 days'),
      'contact_total',(select count(*) from pingmee_forms_private.contact_submissions),
      'contact_30d',(select count(*) from pingmee_forms_private.contact_submissions where created_at>at_time-interval '30 days')
    ),
    'plans',coalesce((select jsonb_agg(jsonb_build_object(
      'plan_id',p.plan_id,'display_key',p.display_key,'is_paid',p.is_paid,'is_active',p.is_active,
      'min_members',p.min_members,'max_members',p.max_members,'feature_flags',p.feature_flags,
      'sort_order',p.sort_order,'updated_at',p.updated_at,
      'active_subscriptions',(select count(*) from pingmee_billing_private.user_subscriptions s
        where s.plan_id=p.plan_id and s.status='active' and s.starts_at<=at_time and s.current_period_end>at_time)
    ) order by p.sort_order,p.plan_id) from pingmee_billing_private.billing_plans p),'[]'::jsonb),
    'prices',coalesce((select jsonb_agg(jsonb_build_object(
      'price_id',p.price_id,'plan_id',p.plan_id,'billing_cycle',p.billing_cycle,
      'duration_months',p.duration_months,'currency',p.currency,'amount_minor',p.amount_minor::text
    ) order by p.plan_id,p.billing_cycle,p.currency) from pingmee_billing_private.billing_prices p where p.is_active),'[]'::jsonb),
    'drafts',coalesce((select jsonb_agg(jsonb_build_object(
      'draft_id',d.draft_id,'plan_id',d.plan_id,'billing_cycle',d.billing_cycle,'currency',d.currency,
      'amount_minor',d.amount_minor::text,'created_at',d.created_at,'published_price_id',d.published_price_id
    ) order by d.created_at desc) from (select * from pingmee_admin_private.price_drafts order by created_at desc limit 50) d),'[]'::jsonb),
    'contact_topics',coalesce((select jsonb_agg(jsonb_build_object('topic',c.topic,'count',c.n) order by c.topic)
      from (select topic,count(*) n from pingmee_forms_private.contact_submissions group by topic) c),'[]'::jsonb),
    'audit',coalesce((select jsonb_agg(jsonb_build_object('action',a.action,'target_key',a.target_key,'created_at',a.created_at)
      order by a.created_at desc) from (select * from pingmee_admin_private.catalog_audit order by created_at desc limit 20) a),'[]'::jsonb)
  );
end;
$$;

create function public.pingmee_admin_update_plan_v1(
  p_plan_id text, p_expected_updated_at timestamptz, p_min_members int, p_max_members int, p_feature_flags jsonb
) returns jsonb language plpgsql security definer set search_path = ''
as $$
declare
  actor uuid := pingmee_admin_private.require_owner(true);
  plan pingmee_billing_private.billing_plans%rowtype;
  occupied bigint;
begin
  if p_min_members is null or p_max_members is null or p_min_members<1 or p_max_members<p_min_members
    or p_feature_flags is null or jsonb_typeof(p_feature_flags)<>'object'
    or octet_length(p_feature_flags::text)>4096 then
    raise exception using errcode='22023',message='Invalid plan settings';
  end if;
  if exists (select 1 from jsonb_each(p_feature_flags) f where f.key !~ '^[a-z][a-z0-9_]{0,63}$' or jsonb_typeof(f.value)<>'boolean')
    then raise exception using errcode='22023',message='Feature metadata must contain boolean flags'; end if;
  select * into plan from pingmee_billing_private.billing_plans p where p.plan_id=p_plan_id for update;
  if not found or not plan.is_active then raise exception using errcode='22023',message='Unknown active plan'; end if;
  if p_expected_updated_at is distinct from plan.updated_at then raise exception using errcode='40001',message='Plan changed; refresh'; end if;
  if p_plan_id='starter_free' and (p_min_members<>1 or p_max_members<>1)
    then raise exception using errcode='22023',message='Starter plan must remain single-member'; end if;
  -- The existing seat RPC takes FOR SHARE on this plan before adding a member.
  -- The owner counts toward capacity. Do not revoke seats or ignore subscription overrides.
  if p_max_members<plan.max_members then
    select coalesce(max(1+(select count(*) from pingmee_billing_private.subscription_seats seat
      join auth.users u on u.id=seat.member_auth_id and u.deleted_at is null and u.is_anonymous is false
      where seat.subscription_id=s.subscription_id and seat.status='active')),0) into occupied
    from pingmee_billing_private.user_subscriptions s where s.plan_id=p_plan_id and s.max_members_override is null
      and s.status in ('active','past_due') and s.current_period_end>clock_timestamp();
    if occupied>p_max_members then raise exception using errcode='23514',message='Seat limit is below current occupancy'; end if;
  end if;
  if plan.min_members=p_min_members and plan.max_members=p_max_members and plan.feature_flags=p_feature_flags then
    return jsonb_build_object('changed',false);
  end if;
  update pingmee_billing_private.billing_plans set min_members=p_min_members,max_members=p_max_members,
    feature_flags=p_feature_flags,updated_at=clock_timestamp() where plan_id=p_plan_id;
  perform pingmee_admin_private.audit(actor,'plan_updated',p_plan_id,jsonb_build_object(
    'before',jsonb_build_object('min_members',plan.min_members,'max_members',plan.max_members,'feature_flags',plan.feature_flags),
    'after',jsonb_build_object('min_members',p_min_members,'max_members',p_max_members,'feature_flags',p_feature_flags)));
  return jsonb_build_object('changed',true);
end;
$$;

create function public.pingmee_admin_save_price_draft_v1(
  p_draft_id uuid,p_plan_id text,p_billing_cycle text,p_currency text,p_amount_minor bigint,p_expected_active_price_id text
) returns jsonb language plpgsql security definer set search_path = ''
as $$
declare
  actor uuid := pingmee_admin_private.require_owner(true);
  plan pingmee_billing_private.billing_plans%rowtype;
  draft pingmee_admin_private.price_drafts%rowtype;
  active_id text;
begin
  if p_draft_id is null or p_billing_cycle is null or p_billing_cycle not in ('monthly','semi_annual','annual')
    or p_currency is distinct from 'INR' or p_amount_minor is null or p_amount_minor not between 1 and 9007199254740991
    then raise exception using errcode='22023',message='Invalid price draft'; end if;
  select * into plan from pingmee_billing_private.billing_plans p where p.plan_id=p_plan_id for update;
  if not found or not plan.is_paid or not plan.is_active then raise exception using errcode='22023',message='Unknown active paid plan'; end if;
  select * into draft from pingmee_admin_private.price_drafts d where d.draft_id=p_draft_id;
  if found then
    if draft.plan_id is distinct from p_plan_id or draft.billing_cycle is distinct from p_billing_cycle
      or draft.currency is distinct from p_currency or draft.amount_minor is distinct from p_amount_minor
      or draft.expected_active_price_id is distinct from p_expected_active_price_id then
      raise exception using errcode='22023',message='Draft ID already used';
    end if;
    return jsonb_build_object('draft_id',p_draft_id,'created',false);
  end if;
  select x.price_id into active_id from pingmee_billing_private.billing_prices x where x.plan_id=p_plan_id
    and x.billing_cycle=p_billing_cycle and x.currency=p_currency and x.is_active;
  if active_id is distinct from p_expected_active_price_id then raise exception using errcode='40001',message='Price changed; refresh'; end if;
  insert into pingmee_admin_private.price_drafts(draft_id,plan_id,billing_cycle,currency,amount_minor,expected_active_price_id,created_by)
    values(p_draft_id,p_plan_id,p_billing_cycle,p_currency,p_amount_minor,p_expected_active_price_id,actor);
  perform pingmee_admin_private.audit(actor,'price_draft_saved',p_plan_id,jsonb_build_object('draft_id',p_draft_id,
    'billing_cycle',p_billing_cycle,'currency',p_currency,'amount_minor',p_amount_minor));
  return jsonb_build_object('draft_id',p_draft_id,'created',true);
end;
$$;

create function public.pingmee_admin_publish_price_v1(p_draft_id uuid) returns jsonb
language plpgsql security definer set search_path = ''
as $$
declare
  actor uuid := pingmee_admin_private.require_owner(true);
  draft pingmee_admin_private.price_drafts%rowtype;
  plan pingmee_billing_private.billing_plans%rowtype;
  active_id text;
  new_price_id text := 'price_'||replace(gen_random_uuid()::text,'-','');
  months int;
begin
  select * into draft from pingmee_admin_private.price_drafts d where d.draft_id=p_draft_id;
  if not found then raise exception using errcode='22023',message='Unknown price draft'; end if;
  -- Lock order matches draft creation and plan updates, and serializes price publication.
  select * into strict plan from pingmee_billing_private.billing_plans p where p.plan_id=draft.plan_id for update;
  select * into strict draft from pingmee_admin_private.price_drafts d where d.draft_id=p_draft_id for update;
  if draft.published_price_id is not null then return jsonb_build_object('price_id',draft.published_price_id,'published',false); end if;
  if not plan.is_active or not plan.is_paid then raise exception using errcode='22023',message='Plan unavailable'; end if;
  select x.price_id into active_id from pingmee_billing_private.billing_prices x where x.plan_id=draft.plan_id
    and x.billing_cycle=draft.billing_cycle and x.currency=draft.currency and x.is_active;
  if active_id is distinct from draft.expected_active_price_id then raise exception using errcode='40001',message='Price changed; create a new draft'; end if;
  months := case draft.billing_cycle when 'monthly' then 1 when 'semi_annual' then 6 else 12 end;
  update pingmee_billing_private.billing_prices set is_active=false where price_id=active_id;
  insert into pingmee_billing_private.billing_prices(price_id,plan_id,billing_cycle,duration_months,currency,amount_minor,is_active)
    values(new_price_id,draft.plan_id,draft.billing_cycle,months,draft.currency,draft.amount_minor,true);
  update pingmee_admin_private.price_drafts set published_price_id=new_price_id,published_at=clock_timestamp() where draft_id=p_draft_id;
  perform pingmee_admin_private.audit(actor,'price_published',draft.plan_id,jsonb_build_object('draft_id',p_draft_id,
    'old_price_id',active_id,'new_price_id',new_price_id,'amount_minor',draft.amount_minor));
  return jsonb_build_object('price_id',new_price_id,'published',true);
end;
$$;

revoke all on all functions in schema pingmee_admin_private from public, anon, authenticated, service_role;
revoke all on function public.pingmee_admin_access_v1(),public.pingmee_admin_dashboard_v1(),
 public.pingmee_admin_update_plan_v1(text,timestamptz,int,int,jsonb),
 public.pingmee_admin_save_price_draft_v1(uuid,text,text,text,bigint,text),
 public.pingmee_admin_publish_price_v1(uuid) from public, anon, authenticated, service_role;
grant execute on function public.pingmee_admin_access_v1(),public.pingmee_admin_dashboard_v1(),
 public.pingmee_admin_update_plan_v1(text,timestamptz,int,int,jsonb),
 public.pingmee_admin_save_price_draft_v1(uuid,text,text,text,bigint,text),
 public.pingmee_admin_publish_price_v1(uuid) to authenticated;
commit;
