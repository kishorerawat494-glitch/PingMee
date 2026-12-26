-- Role-based admin console. Requires 031 and 032. No identity seed, checkout or enforcement changes.
begin;
alter table pingmee_admin_private.owners add column staff_role text not null default 'admin'
 check (staff_role in ('super_admin','admin'));
-- Existing pre-RBAC owners already had full administrative permissions.
update pingmee_admin_private.owners set staff_role='super_admin';
alter table pingmee_admin_private.owners alter column staff_role drop default;

create function pingmee_admin_private.require_super_admin() returns uuid
language plpgsql security definer set search_path='' as $$
declare actor uuid := pingmee_admin_private.require_owner(true);
begin
 if not exists (select 1 from pingmee_admin_private.owners o where o.user_auth_id=actor and o.is_active and o.staff_role='super_admin')
 then raise insufficient_privilege; end if;
 return actor;
end; $$;
revoke all on function pingmee_admin_private.require_super_admin() from public,anon,authenticated,service_role;

create or replace function public.pingmee_admin_access_v1() returns jsonb
language plpgsql security definer set search_path='' as $$
declare actor uuid := pingmee_admin_private.require_owner(false);
begin
 return jsonb_build_object('role',(select o.staff_role from pingmee_admin_private.owners o where o.user_auth_id=actor and o.is_active),
 'ready',coalesce(auth.jwt()->>'aal','aal1')='aal2' and exists(select 1 from auth.mfa_factors f
 where f.user_id=actor and f.status::text='verified' and f.factor_type::text='totp'));
end; $$;

alter table pingmee_admin_private.catalog_audit drop constraint catalog_audit_action_check;
alter table pingmee_admin_private.catalog_audit add constraint catalog_audit_action_check
 check(action in ('plan_updated','price_draft_saved','price_published','plan_visibility_updated','coupon_saved','plan_created','package_assigned'));

create or replace function public.pingmee_admin_save_coupon_v1(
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
   -- A regular Admin may edit an existing coupon but cannot change its identity.
   if normalized_code is distinct from old.code then perform pingmee_admin_private.require_super_admin(); end if;
   if p_expected_updated_at is distinct from old.updated_at then
     raise exception using errcode='40001',message='Coupon changed; refresh'; end if;
   update pingmee_admin_private.coupons set code=normalized_code,discount_kind=p_discount_kind,
     discount_value=p_discount_value,plan_ids=canonical_plan_ids,starts_at=p_starts_at,ends_at=p_ends_at,
     usage_limit=p_usage_limit,enabled=p_enabled,updated_at=clock_timestamp()
     where coupon_id=p_coupon_id returning * into saved;
 else
   perform pingmee_admin_private.require_super_admin();
   if p_expected_updated_at is not null then raise exception using errcode='40001',message='Coupon changed; refresh'; end if;
   insert into pingmee_admin_private.coupons(coupon_id,code,discount_kind,discount_value,plan_ids,starts_at,ends_at,usage_limit,enabled)
     values(p_coupon_id,normalized_code,p_discount_kind,p_discount_value,canonical_plan_ids,p_starts_at,p_ends_at,p_usage_limit,p_enabled)
     returning * into saved;
 end if;
 perform pingmee_admin_private.audit(actor,'coupon_saved',p_coupon_id::text,
   jsonb_build_object('before',case when old.coupon_id is null then null else to_jsonb(old) end,'after',to_jsonb(saved)));
 return jsonb_build_object('ok',true,'updated_at',saved.updated_at,'coupon_id',saved.coupon_id);
end; $$;

-- New packages are hidden until an authorized staff member explicitly lists them.
create function public.pingmee_admin_create_plan_v1(p_plan_id text,p_min_members int,p_max_members int)
returns jsonb language plpgsql security definer set search_path='' as $$
declare actor uuid := pingmee_admin_private.require_super_admin();
 next_order int;
begin
 if p_plan_id is null or p_plan_id !~ '^[a-z][a-z0-9_]{2,39}$' or p_min_members is null or p_max_members is null
 or p_min_members<1 or p_max_members<p_min_members then raise exception using errcode='22023',message='Invalid package'; end if;
 -- Serialize order allocation; no public visibility or price is automatically created.
 perform pg_catalog.pg_advisory_xact_lock(583919034);
 select coalesce(max(sort_order),0)+10 into next_order from pingmee_billing_private.billing_plans;
 insert into pingmee_billing_private.billing_plans(plan_id,display_key,is_paid,min_members,max_members,sort_order)
 values(p_plan_id,p_plan_id,true,p_min_members,p_max_members,next_order);
 insert into pingmee_admin_private.plan_visibility(plan_id,listed) values(p_plan_id,false);
 perform pingmee_admin_private.audit(actor,'plan_created',p_plan_id,jsonb_build_object('min_members',p_min_members,'max_members',p_max_members,'listed',false));
 return jsonb_build_object('ok',true,'plan_id',p_plan_id);
end; $$;

-- A complimentary manual assignment: no payment event or provider charge. Preserve any existing
-- open subscription instead of silently replacing its terms, seats, or payment history.
create function public.pingmee_admin_assign_package_v1(p_grant_id uuid,p_email text,p_plan_id text,p_billing_cycle text)
returns jsonb language plpgsql security definer set search_path='' as $$
declare actor uuid := pingmee_admin_private.require_super_admin();
 target uuid;
 plan pingmee_billing_private.billing_plans%rowtype;
 existing pingmee_billing_private.user_subscriptions%rowtype;
 grant_price text;
 months int;
 at_time timestamptz := clock_timestamp();
begin
 if p_grant_id is null or p_email is null or length(btrim(p_email)) not between 3 and 320
 or p_plan_id is null or p_billing_cycle is null or p_billing_cycle not in ('monthly','semi_annual','annual')
 then raise exception using errcode='22023',message='Invalid assignment'; end if;
 -- Exact verified account lookup only. No user enumeration, no anonymous or deleted accounts.
 select u.id into strict target from auth.users u where lower(u.email)=lower(btrim(p_email))
 and u.email_confirmed_at is not null and u.is_anonymous is false and u.deleted_at is null for update;
 select * into plan from pingmee_billing_private.billing_plans p where p.plan_id=p_plan_id for update;
 if not found or not plan.is_active or not plan.is_paid then raise exception using errcode='22023',message='Choose an active paid package'; end if;
 months := case p_billing_cycle when 'monthly' then 1 when 'semi_annual' then 6 else 12 end;
 grant_price := 'manual_grant_'||p_plan_id||'_'||months||'m';
 select * into existing from pingmee_billing_private.user_subscriptions s where s.subscription_id=p_grant_id;
 if found then
   if existing.owner_auth_id<>target or existing.plan_id<>p_plan_id or existing.price_id<>grant_price
   or existing.provider<>'admin_grant' then raise exception using errcode='22023',message='Assignment ID already used'; end if;
   return jsonb_build_object('ok',true,'subscription_id',p_grant_id,'created',false,'current_period_end',existing.current_period_end);
 end if;
 if exists(select 1 from pingmee_billing_private.user_subscriptions s where s.owner_auth_id=target and s.status in ('active','past_due'))
 then raise exception using errcode='23505',message='Existing subscription must be reviewed first'; end if;
 -- A private zero-price reference, always inactive so it cannot appear in public catalog.
 insert into pingmee_billing_private.billing_prices(price_id,plan_id,billing_cycle,duration_months,currency,amount_minor,is_active)
 values(grant_price,p_plan_id,p_billing_cycle,months,'INR',0,false) on conflict(price_id) do nothing;
 if not exists(select 1 from pingmee_billing_private.billing_prices p where p.price_id=grant_price and p.plan_id=p_plan_id
 and p.billing_cycle=p_billing_cycle and p.duration_months=months and p.currency='INR' and p.amount_minor=0 and not p.is_active)
 then raise exception using errcode='22023',message='Assignment price reference unavailable'; end if;
 insert into pingmee_billing_private.user_subscriptions(subscription_id,owner_auth_id,plan_id,price_id,status,provider,starts_at,current_period_end)
 values(p_grant_id,target,p_plan_id,grant_price,'active','admin_grant',at_time,at_time+make_interval(months=>months));
 perform pingmee_admin_private.audit(actor,'package_assigned',p_grant_id::text,jsonb_build_object('plan_id',p_plan_id,'billing_cycle',p_billing_cycle,'complimentary',true));
 return jsonb_build_object('ok',true,'subscription_id',p_grant_id,'created',true,'current_period_end',at_time+make_interval(months=>months));
exception when no_data_found or too_many_rows then
 raise exception using errcode='22023',message='No unique verified account matches';
end; $$;

revoke all on function public.pingmee_admin_create_plan_v1(text,int,int),
 public.pingmee_admin_assign_package_v1(uuid,text,text,text) from public,anon,authenticated,service_role;
grant execute on function public.pingmee_admin_create_plan_v1(text,int,int),
 public.pingmee_admin_assign_package_v1(uuid,text,text,text) to authenticated;
commit;
