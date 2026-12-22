-- 029_expenses_sync.sql
-- Additive, isolated private schema for signed-in Expenses cloud archive & preferences.
-- Never collides with legacy public.expenses / expense_categories / expense_budgets (004_utilities_and_habits.sql).
-- Guest/anonymous JWTs are rejected; all access goes through owner-scoped security definer RPCs.

begin;

create schema if not exists pingmee_expenses_private;
revoke all on schema pingmee_expenses_private from public, anon, authenticated;
grant usage on schema pingmee_expenses_private to service_role;

create table if not exists pingmee_expenses_private.expenses (
  id uuid not null,
  owner_auth_id uuid not null references auth.users(id) on delete cascade,
  amount numeric(14,2) not null check (amount > 0),
  note text not null check (char_length(note) between 1 and 120),
  category text not null check (char_length(trim(category)) between 1 and 32),
  currency_code text not null check (currency_code in ('INR','USD','EUR','GBP','AED','SAR','JPY','AUD','CAD','SGD')),
  spent_on date not null,
  source_reminder_id text check (source_reminder_id is null or char_length(source_reminder_id) <= 128),
  mutation_id uuid not null,
  deleted boolean not null default false,
  updated_at timestamptz not null default now(),
  primary key (owner_auth_id, id)
);

create index if not exists idx_pingmee_expenses_owner_date
  on pingmee_expenses_private.expenses (owner_auth_id, spent_on desc, id desc);

alter table pingmee_expenses_private.expenses enable row level security;
revoke all on table pingmee_expenses_private.expenses from public, anon, authenticated;

create table if not exists pingmee_expenses_private.expense_preferences (
  owner_auth_id uuid primary key references auth.users(id) on delete cascade,
  currency_code text not null default 'INR' check (currency_code in ('INR','USD','EUR','GBP','AED','SAR','JPY','AUD','CAD','SGD')),
  monthly_budget numeric(14,2) not null default 25000 check (monthly_budget > 0),
  updated_at timestamptz not null default now()
);

alter table pingmee_expenses_private.expense_preferences enable row level security;
revoke all on table pingmee_expenses_private.expense_preferences from public, anon, authenticated;

create or replace function pingmee_expenses_private.require_verified_owner()
returns uuid
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_owner uuid;
begin
  select u.id into v_owner
  from auth.users u
  where u.id = auth.uid()
    and coalesce(u.is_anonymous, false) is false
    and u.deleted_at is null
    and u.email_confirmed_at is not null;
  if v_owner is null then
    raise exception 'verified_account_required' using errcode = '42501';
  end if;
  return v_owner;
end;
$$;

revoke all on function pingmee_expenses_private.require_verified_owner() from public, anon, authenticated;

create or replace function public.pingmee_expenses_read_v1(
  p_from date,
  p_to date,
  p_limit integer default 500
)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_owner uuid := pingmee_expenses_private.require_verified_owner();
  v_limit integer := least(greatest(coalesce(p_limit, 500), 1), 500);
  v_has_prefs boolean := false;
  v_currency text := null;
  v_budget numeric(14,2) := null;
  v_items jsonb := '[]'::jsonb;
begin
  if p_from is null or p_to is null or p_from > p_to then
    raise exception 'invalid_date_range' using errcode = '22023';
  end if;

  select p.currency_code, p.monthly_budget
    into v_currency, v_budget
  from pingmee_expenses_private.expense_preferences p
  where p.owner_auth_id = v_owner;

  if found then
    v_has_prefs := true;
  else
    v_has_prefs := false;
    v_currency := null;
    v_budget := null;
  end if;

  select coalesce(jsonb_agg(row_json order by spent_on desc, id desc), '[]'::jsonb)
    into v_items
  from (
    select
      e.spent_on,
      e.id,
      jsonb_build_object(
        'id', e.id,
        'amount', e.amount,
        'note', e.note,
        'category', e.category,
        'currency_code', e.currency_code,
        'date_iso', e.spent_on::text,
        'source_reminder_id', e.source_reminder_id,
        'mutation_id', e.mutation_id,
        'updated_at', e.updated_at
      ) as row_json
    from pingmee_expenses_private.expenses e
    where e.owner_auth_id = v_owner
      and e.deleted is false
      and e.spent_on between p_from and p_to
    order by e.spent_on desc, e.id desc
    limit v_limit
  ) bounded;

  return jsonb_build_object(
    'has_prefs', v_has_prefs,
    'currency_code', v_currency,
    'monthly_budget', v_budget,
    'items', v_items
  );
end;
$$;

create or replace function public.pingmee_expenses_upsert_v1(
  p_id uuid,
  p_mutation_id uuid,
  p_amount numeric,
  p_note text,
  p_category text,
  p_currency_code text,
  p_spent_on date,
  p_source_reminder_id text default null
)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_owner uuid := pingmee_expenses_private.require_verified_owner();
  v_note text := trim(coalesce(p_note, ''));
  v_category text := trim(coalesce(p_category, 'Other'));
  v_currency text := upper(trim(coalesce(p_currency_code, 'INR')));
  v_source text := nullif(trim(coalesce(p_source_reminder_id, '')), '');
  v_row pingmee_expenses_private.expenses%rowtype;
begin
  if p_id is null or p_mutation_id is null or p_spent_on is null then
    raise exception 'invalid_expense_identity' using errcode = '22023';
  end if;
  if p_amount is null or p_amount in ('NaN'::numeric, 'Infinity'::numeric, '-Infinity'::numeric) then
    raise exception 'invalid_expense_amount' using errcode = '22023';
  end if;
  if round(p_amount, 2) < 0.01 or round(p_amount, 2) > 999999999999.99 then
    raise exception 'invalid_expense_amount' using errcode = '22023';
  end if;
  if char_length(v_note) not between 1 and 120 then
    raise exception 'invalid_expense_note' using errcode = '22023';
  end if;
  if char_length(v_category) not between 1 and 32 then
    raise exception 'invalid_expense_category' using errcode = '22023';
  end if;
  if v_currency not in ('INR','USD','EUR','GBP','AED','SAR','JPY','AUD','CAD','SGD') then
    raise exception 'invalid_currency_code' using errcode = '22023';
  end if;
  if v_source is not null and char_length(v_source) > 128 then
    raise exception 'invalid_source_reminder' using errcode = '22023';
  end if;

  select * into v_row
  from pingmee_expenses_private.expenses e
  where e.owner_auth_id = v_owner and e.id = p_id;

  if found and v_row.mutation_id = p_mutation_id then
    return jsonb_build_object(
      'ok', true,
      'id', v_row.id,
      'mutation_id', v_row.mutation_id,
      'deleted', v_row.deleted,
      'replayed', true
    );
  end if;

  insert into pingmee_expenses_private.expenses (
    id, owner_auth_id, amount, note, category, currency_code,
    spent_on, source_reminder_id, mutation_id, deleted, updated_at
  ) values (
    p_id, v_owner, round(p_amount, 2), v_note, v_category, v_currency,
    p_spent_on, v_source, p_mutation_id, false, now()
  )
  on conflict (owner_auth_id, id) do update set
    amount = excluded.amount,
    note = excluded.note,
    category = excluded.category,
    currency_code = excluded.currency_code,
    spent_on = excluded.spent_on,
    source_reminder_id = excluded.source_reminder_id,
    mutation_id = excluded.mutation_id,
    deleted = false,
    updated_at = now()
  returning * into v_row;

  return jsonb_build_object(
    'ok', true,
    'id', v_row.id,
    'mutation_id', v_row.mutation_id,
    'deleted', v_row.deleted,
    'replayed', false
  );
end;
$$;

create or replace function public.pingmee_expenses_delete_v1(
  p_id uuid,
  p_mutation_id uuid
)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_owner uuid := pingmee_expenses_private.require_verified_owner();
begin
  if p_id is null or p_mutation_id is null then
    raise exception 'invalid_expense_identity' using errcode = '22023';
  end if;

  update pingmee_expenses_private.expenses
  set deleted = true,
      mutation_id = p_mutation_id,
      updated_at = now()
  where owner_auth_id = v_owner
    and id = p_id
    and mutation_id is distinct from p_mutation_id;

  return jsonb_build_object('ok', true, 'id', p_id, 'deleted', true);
end;
$$;

create or replace function public.pingmee_expenses_save_prefs_v1(
  p_currency_code text,
  p_monthly_budget numeric
)
returns jsonb
language plpgsql
security definer
set search_path = ''
as $$
declare
  v_owner uuid := pingmee_expenses_private.require_verified_owner();
  v_currency text := upper(trim(coalesce(p_currency_code, '')));
begin
  if v_currency not in ('INR','USD','EUR','GBP','AED','SAR','JPY','AUD','CAD','SGD') then
    raise exception 'invalid_currency_code' using errcode = '22023';
  end if;
  if p_monthly_budget is null or p_monthly_budget in ('NaN'::numeric, 'Infinity'::numeric, '-Infinity'::numeric) then
    raise exception 'invalid_monthly_budget' using errcode = '22023';
  end if;
  if round(p_monthly_budget, 2) < 0.01 or round(p_monthly_budget, 2) > 999999999999.99 then
    raise exception 'invalid_monthly_budget' using errcode = '22023';
  end if;

  insert into pingmee_expenses_private.expense_preferences (
    owner_auth_id, currency_code, monthly_budget, updated_at
  ) values (
    v_owner, v_currency, round(p_monthly_budget, 2), now()
  )
  on conflict (owner_auth_id) do update set
    currency_code = excluded.currency_code,
    monthly_budget = excluded.monthly_budget,
    updated_at = now();

  return jsonb_build_object(
    'ok', true,
    'currency_code', v_currency,
    'monthly_budget', round(p_monthly_budget, 2)
  );
end;
$$;

revoke all on function public.pingmee_expenses_read_v1(date, date, integer) from public, anon;
revoke all on function public.pingmee_expenses_upsert_v1(uuid, uuid, numeric, text, text, text, date, text) from public, anon;
revoke all on function public.pingmee_expenses_delete_v1(uuid, uuid) from public, anon;
revoke all on function public.pingmee_expenses_save_prefs_v1(text, numeric) from public, anon;

grant execute on function public.pingmee_expenses_read_v1(date, date, integer) to authenticated;
grant execute on function public.pingmee_expenses_upsert_v1(uuid, uuid, numeric, text, text, text, date, text) to authenticated;
grant execute on function public.pingmee_expenses_delete_v1(uuid, uuid) to authenticated;
grant execute on function public.pingmee_expenses_save_prefs_v1(text, numeric) to authenticated;

commit;
