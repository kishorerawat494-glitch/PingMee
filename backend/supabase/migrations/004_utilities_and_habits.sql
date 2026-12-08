-- 004_utilities_and_habits.sql
-- Relational schema for Smart Expense Calculator (with DB-level auto-category detection),
-- Custom Categories, Monthly Budgets, Focus Sessions, Quick Notes, and Task-Driven Habit View.

create table if not exists public.expense_categories (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  name text not null check (char_length(trim(name)) between 1 and 32),
  is_default boolean not null default false,
  created_at timestamptz not null default now(),
  unique (user_id, name)
);

create table if not exists public.expense_category_rules (
  id uuid primary key default gen_random_uuid(),
  user_id uuid references auth.users(id) on delete cascade, -- null = global default rule
  keyword_pattern text not null,
  category_name text not null,
  priority int not null default 100
);

insert into public.expense_category_rules (user_id, keyword_pattern, category_name, priority) values
  (null, '(electric|bijli|bill|recharge|wifi|broadband|rent|gas|water|emi|dth)', 'Bills', 10),
  (null, '(milk|doodh|sabzi|veg|fruit|grocery|ration|atta|rice|bread|kirana)', 'Grocery', 20),
  (null, '(movie|netflix|cinema|prime|spotify|game|concert|outing)', 'Entertainment', 30),
  (null, '(uber|ola|metro|bus|train|petrol|diesel|fuel|cab|auto|flight)', 'Travel', 40)
on conflict do nothing;

create table if not exists public.expenses (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  category_id uuid references public.expense_categories(id) on delete restrict,
  title text not null check (char_length(trim(title)) between 1 and 120),
  amount numeric(12,2) not null check (amount > 0),
  spent_on date not null default current_date,
  created_at timestamptz not null default now()
);

create index if not exists idx_expenses_user_date on public.expenses (user_id, spent_on desc);
create index if not exists idx_expenses_user_cat on public.expenses (user_id, category_id);

create table if not exists public.expense_budgets (
  user_id uuid primary key references auth.users(id) on delete cascade,
  monthly_limit numeric(12,2) not null check (monthly_limit > 0),
  updated_at timestamptz not null default now()
);

-- Auto-detect category_id from title when omitted on insert
create or replace function public.auto_assign_expense_category()
returns trigger
language plpgsql
security definer
as $$
declare
  matched_name text;
  resolved_id uuid;
begin
  if new.category_id is not null then
    return new;
  end if;

  select r.category_name into matched_name
  from public.expense_category_rules r
  where (r.user_id is null or r.user_id = new.user_id)
    and lower(new.title) ~ r.keyword_pattern
  order by (r.user_id is null) asc, r.priority asc
  limit 1;

  if matched_name is null then
    matched_name := 'Other';
  end if;

  insert into public.expense_categories (user_id, name, is_default)
  values (new.user_id, matched_name, true)
  on conflict (user_id, name) do nothing;

  select id into resolved_id
  from public.expense_categories
  where user_id = new.user_id and name = matched_name;

  new.category_id := resolved_id;
  return new;
end;
$$;

drop trigger if exists trg_expenses_auto_category on public.expenses;
create trigger trg_expenses_auto_category
before insert on public.expenses
for each row execute function public.auto_assign_expense_category();

create table if not exists public.focus_sessions (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  category text not null default 'Focus',
  duration_mins int not null check (duration_mins between 1 and 180),
  completed_at timestamptz not null default now()
);

create index if not exists idx_focus_user_time on public.focus_sessions (user_id, completed_at desc);

create table if not exists public.quick_notes (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  content text not null check (char_length(trim(content)) between 1 and 500),
  created_at timestamptz not null default now()
);

-- Row Level Security (strict per-user isolation)
alter table public.expense_categories enable row level security;
alter table public.expense_category_rules enable row level security;
alter table public.expenses enable row level security;
alter table public.expense_budgets enable row level security;
alter table public.focus_sessions enable row level security;
alter table public.quick_notes enable row level security;

create policy "own_expense_categories" on public.expense_categories
  for all using (auth.uid() = user_id) with check (auth.uid() = user_id);

create policy "read_expense_rules" on public.expense_category_rules
  for select using (user_id is null or auth.uid() = user_id);

create policy "own_expense_rules" on public.expense_category_rules
  for insert with check (auth.uid() = user_id);

create policy "own_expenses" on public.expenses
  for all using (auth.uid() = user_id) with check (auth.uid() = user_id);

create policy "own_expense_budgets" on public.expense_budgets
  for all using (auth.uid() = user_id) with check (auth.uid() = user_id);

create policy "own_focus_sessions" on public.focus_sessions
  for all using (auth.uid() = user_id) with check (auth.uid() = user_id);

create policy "own_quick_notes" on public.quick_notes
  for all using (auth.uid() = user_id) with check (auth.uid() = user_id);

-- Task-driven Habit & Time summary view (aggregates Focus sessions by category)
create or replace view public.habit_focus_summary as
select
  user_id,
  category,
  count(*)::int as session_count,
  coalesce(sum(duration_mins), 0)::int as total_minutes
from public.focus_sessions
group by user_id, category;
