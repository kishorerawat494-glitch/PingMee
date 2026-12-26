-- Local release candidate. Requires 027/028 and 031; no owner seed, payment, redemption or entitlement changes.
begin;
create table pingmee_admin_private.plan_visibility (
  plan_id text primary key references pingmee_billing_private.billing_plans(plan_id) on delete restrict,
  listed boolean not null default true,
  updated_at timestamptz not null default clock_timestamp(),
  check (plan_id <> 'starter_free' or listed)
);
insert into pingmee_admin_private.plan_visibility(plan_id)
  select plan_id from pingmee_billing_private.billing_plans;
create table pingmee_admin_private.coupons (
  coupon_id uuid primary key,
  code text not null unique check(code ~ '^[A-Z0-9][A-Z0-9_-]{2,31}$'),
  discount_kind text not null check(discount_kind in ('percent','fixed_inr')),
  discount_value int not null check (
    (discount_kind='percent' and discount_value between 1 and 100) or
    (discount_kind='fixed_inr' and discount_value between 1 and 100000000)),
  plan_ids text[] not null check(cardinality(plan_ids)>0),
  starts_at timestamptz not null,
  ends_at timestamptz not null check(isfinite(starts_at) and isfinite(ends_at) and ends_at>starts_at),
  usage_limit int not null check(usage_limit between 1 and 1000000),
  enabled boolean not null default false,
  updated_at timestamptz not null default clock_timestamp()
);
alter table pingmee_admin_private.plan_visibility enable row level security;
alter table pingmee_admin_private.coupons enable row level security;
revoke all on pingmee_admin_private.plan_visibility,pingmee_admin_private.coupons from public,anon,authenticated,service_role;
alter table pingmee_admin_private.catalog_audit drop constraint catalog_audit_action_check;
alter table pingmee_admin_private.catalog_audit add constraint catalog_audit_action_check
  check(action in ('plan_updated','price_draft_saved','price_published','plan_visibility_updated','coupon_saved'));

create function public.pingmee_admin_catalog_controls_v1() returns jsonb
language plpgsql security definer set search_path='' as $$
declare actor uuid := pingmee_admin_private.require_owner(true);
begin
 return jsonb_build_object(
   'plans',coalesce((select jsonb_agg(jsonb_build_object('plan_id',p.plan_id,'listed',coalesce(v.listed,true),
     'updated_at',coalesce(v.updated_at,p.updated_at)) order by p.sort_order,p.plan_id)
     from pingmee_billing_private.billing_plans p left join pingmee_admin_private.plan_visibility v using(plan_id)),'[]'::jsonb),
   'coupons',coalesce((select jsonb_agg(to_jsonb(c) order by c.code) from pingmee_admin_private.coupons c),'[]'::jsonb)
 );
end; $$;

create function public.pingmee_admin_set_plan_visibility_v1(p_plan_id text,p_listed boolean,p_expected_updated_at timestamptz)
returns jsonb language plpgsql security definer set search_path='' as $$
declare actor uuid := pingmee_admin_private.require_owner(true);
  plan pingmee_billing_private.billing_plans%rowtype;
  old pingmee_admin_private.plan_visibility%rowtype;
  changed_at timestamptz;
begin
 if p_listed is null or (p_plan_id='starter_free' and not p_listed) then raise exception using errcode='22023',message='Invalid visibility'; end if;
 -- Lock parent first, including when a future plan has no visibility row yet.
 select * into plan from pingmee_billing_private.billing_plans where plan_id=p_plan_id for update;
 if not found then raise exception using errcode='22023',message='Unknown plan'; end if;
 select * into old from pingmee_admin_private.plan_visibility where plan_id=p_plan_id for update;
 if p_expected_updated_at is distinct from coalesce(old.updated_at,plan.updated_at) then
   raise exception using errcode='40001',message='Visibility changed; refresh';
 end if;
 if coalesce(old.listed,true)=p_listed then
   return jsonb_build_object('ok',true,'updated_at',coalesce(old.updated_at,plan.updated_at));
 end if;
 insert into pingmee_admin_private.plan_visibility(plan_id,listed,updated_at)
 values(p_plan_id,p_listed,clock_timestamp())
 on conflict(plan_id) do update set listed=excluded.listed,updated_at=excluded.updated_at
 returning updated_at into changed_at;
 perform pingmee_admin_private.audit(actor,'plan_visibility_updated',p_plan_id,
   jsonb_build_object('before',coalesce(old.listed,true),'after',p_listed));
 return jsonb_build_object('ok',true,'updated_at',changed_at);
end; $$;

create function public.pingmee_admin_save_coupon_v1(
 p_coupon_id uuid,p_code text,p_discount_kind text,p_discount_value int,p_plan_ids text[],
 p_starts_at timestamptz,p_ends_at timestamptz,p_usage_limit int,p_enabled boolean,p_expected_updated_at timestamptz
) returns jsonb language plpgsql security definer set search_path='' as $$
declare actor uuid := pingmee_admin_private.require_owner(true);
 normalized_code text := upper(btrim(p_code));
 old pingmee_admin_private.coupons%rowtype;
 saved pingmee_admin_private.coupons%rowtype;
 canonical_plan_ids text[];
begin
 if p_coupon_id is null or normalized_code is null or normalized_code !~ '^[A-Z0-9][A-Z0-9_-]{2,31}$'
    or p_discount_kind is null or p_discount_kind not in ('percent','fixed_inr') or p_discount_value is null
    or not ((p_discount_kind='percent' and p_discount_value between 1 and 100) or
       (p_discount_kind='fixed_inr' and p_discount_value between 1 and 100000000))
    or p_enabled is null or p_usage_limit is null or p_usage_limit not between 1 and 1000000
    or p_starts_at is null or p_ends_at is null or not isfinite(p_starts_at) or not isfinite(p_ends_at)
    or p_starts_at>=p_ends_at or p_plan_ids is null or array_ndims(p_plan_ids)<>1
    or cardinality(p_plan_ids) not between 1 and 100 or array_position(p_plan_ids,null) is not null
 then raise exception using errcode='22023',message='Invalid coupon configuration'; end if;
 select array_agg(distinct p order by p) into canonical_plan_ids from unnest(p_plan_ids) p;
 if cardinality(canonical_plan_ids)<>cardinality(p_plan_ids) or
   (select count(*) from pingmee_billing_private.billing_plans p where p.plan_id=any(canonical_plan_ids) and p.is_paid)<>cardinality(p_plan_ids)
 then raise exception using errcode='22023',message='Coupon requires unique paid plan IDs'; end if;
 select * into old from pingmee_admin_private.coupons where coupon_id=p_coupon_id for update;
 if found then
   if p_expected_updated_at is distinct from old.updated_at then
     raise exception using errcode='40001',message='Coupon changed; refresh'; end if;
   update pingmee_admin_private.coupons set code=normalized_code,discount_kind=p_discount_kind,
     discount_value=p_discount_value,plan_ids=canonical_plan_ids,starts_at=p_starts_at,ends_at=p_ends_at,
     usage_limit=p_usage_limit,enabled=p_enabled,updated_at=clock_timestamp()
     where coupon_id=p_coupon_id returning * into saved;
 else
   if p_expected_updated_at is not null then raise exception using errcode='40001',message='Coupon changed; refresh'; end if;
   insert into pingmee_admin_private.coupons(coupon_id,code,discount_kind,discount_value,plan_ids,starts_at,ends_at,usage_limit,enabled)
     values(p_coupon_id,normalized_code,p_discount_kind,p_discount_value,canonical_plan_ids,p_starts_at,p_ends_at,p_usage_limit,p_enabled)
     returning * into saved;
 end if;
 perform pingmee_admin_private.audit(actor,'coupon_saved',p_coupon_id::text,
   jsonb_build_object('before',case when old.coupon_id is null then null else to_jsonb(old) end,'after',to_jsonb(saved)));
 return jsonb_build_object('ok',true,'updated_at',saved.updated_at,'coupon_id',saved.coupon_id);
end; $$;
create or replace function public.pingmee_get_billing_catalog_v1() returns jsonb
language sql stable security definer set search_path = ''
as $$
  select jsonb_build_object(
    'plans', coalesce((select jsonb_agg(jsonb_build_object(
      'plan_id', p.plan_id, 'display_key', p.display_key, 'is_paid', p.is_paid,
      'min_members', p.min_members, 'max_members', p.max_members, 'feature_flags', p.feature_flags,
      'sort_order', p.sort_order
    ) order by p.sort_order, p.plan_id) from pingmee_billing_private.billing_plans p where p.is_active and coalesce((select v.listed from pingmee_admin_private.plan_visibility v where v.plan_id=p.plan_id),true)), '[]'::jsonb),
    'prices', (select jsonb_object_agg(c.cycle, coalesce((
      select jsonb_agg(jsonb_build_object(
        'price_id', x.price_id, 'plan_id', x.plan_id, 'billing_cycle', x.billing_cycle,
        'duration_months', x.duration_months, 'currency', x.currency, 'amount_minor', x.amount_minor
      ) order by p.sort_order, x.currency, x.price_id)
      from pingmee_billing_private.billing_prices x
      join pingmee_billing_private.billing_plans p using (plan_id)
      where x.is_active and p.is_active and coalesce((select v.listed from pingmee_admin_private.plan_visibility v where v.plan_id=p.plan_id),true) and x.billing_cycle = c.cycle
    ), '[]'::jsonb)) from (values ('monthly'),('semi_annual'),('annual')) c(cycle)),
    'enforcement_enabled', coalesce((select enforcement_enabled from pingmee_billing_private.billing_runtime_config where id = 1), false),
    'free_launch_mode', coalesce((select free_launch_mode from pingmee_billing_private.billing_runtime_config where id = 1), true)
  );
$$;

revoke all on function public.pingmee_admin_catalog_controls_v1(),
 public.pingmee_admin_set_plan_visibility_v1(text,boolean,timestamptz),
 public.pingmee_admin_save_coupon_v1(uuid,text,text,int,text[],timestamptz,timestamptz,int,boolean,timestamptz)
 from public,anon,authenticated,service_role;
grant execute on function public.pingmee_admin_catalog_controls_v1(),
 public.pingmee_admin_set_plan_visibility_v1(text,boolean,timestamptz),
 public.pingmee_admin_save_coupon_v1(uuid,text,text,int,text[],timestamptz,timestamptz,int,boolean,timestamptz)
 to authenticated;
commit;
