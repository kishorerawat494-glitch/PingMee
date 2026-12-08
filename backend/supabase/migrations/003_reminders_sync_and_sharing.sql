-- 003_reminders_sync_and_sharing.sql
-- Idempotent migration for reminders sync, checklists, reminder sharing, and per-user classification rules.

create table if not exists public.reminders (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  local_id bigint not null,
  title text not null,
  due_ms bigint not null,
  anchor_ms bigint,
  repeat_rule text,
  zone text,
  priority text,
  category text,
  event_type text,
  advance_days int,
  notes text,
  state text,
  rev int not null default 1,
  deleted_at timestamptz,
  updated_at timestamptz not null default now(),
  unique (user_id, local_id)
);

create index if not exists idx_reminders_user_updated
  on public.reminders (user_id, updated_at desc);

create index if not exists idx_reminders_user_due
  on public.reminders (user_id, due_ms);

create table if not exists public.checklists (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  client_id text not null,
  title text not null,
  steps jsonb not null default '[]'::jsonb,
  deleted_at timestamptz,
  updated_at timestamptz not null default now(),
  unique (user_id, client_id)
);

create table if not exists public.reminder_shares (
  id uuid primary key default gen_random_uuid(),
  reminder_id uuid not null references public.reminders(id) on delete cascade,
  owner_id uuid not null references auth.users(id) on delete cascade,
  shared_with_user_id uuid references auth.users(id) on delete cascade,
  shared_with_email text,
  role text not null default 'viewer' check (role in ('viewer', 'editor')),
  status text not null default 'pending' check (status in ('pending', 'accepted', 'declined')),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create index if not exists idx_reminder_shares_shared_with_user
  on public.reminder_shares (shared_with_user_id);

create index if not exists idx_reminder_shares_reminder_id
  on public.reminder_shares (reminder_id);

create table if not exists public.user_classification_rules (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  keyword text not null,
  gravity text not null check (gravity in ('normal', 'high', 'urgent')),
  category text not null check (category in ('Personal', 'Work', 'Health', 'Study', 'Bills', 'Other')),
  urgent_window_minutes int not null default 720 check (urgent_window_minutes > 0),
  active boolean not null default true,
  updated_at timestamptz not null default now(),
  unique (user_id, keyword)
);

-- Enable RLS on all 4 tables
alter table public.reminders enable row level security;
alter table public.checklists enable row level security;
alter table public.reminder_shares enable row level security;
alter table public.user_classification_rules enable row level security;

-- Reminders RLS (owner CRUD + accepted share viewer/editor access)
drop policy if exists "reminders_select_own_or_shared" on public.reminders;
create policy "reminders_select_own_or_shared"
  on public.reminders
  for select
  to authenticated
  using (
    (select auth.uid()) = user_id
    or exists (
      select 1
        from public.reminder_shares s
       where s.reminder_id = reminders.id
         and s.shared_with_user_id = (select auth.uid())
         and s.status = 'accepted'
    )
  );

drop policy if exists "reminders_insert_own" on public.reminders;
create policy "reminders_insert_own"
  on public.reminders
  for insert
  to authenticated
  with check ((select auth.uid()) = user_id);

drop policy if exists "reminders_update_own_or_editor" on public.reminders;
create policy "reminders_update_own_or_editor"
  on public.reminders
  for update
  to authenticated
  using (
    (select auth.uid()) = user_id
    or exists (
      select 1
        from public.reminder_shares s
       where s.reminder_id = reminders.id
         and s.shared_with_user_id = (select auth.uid())
         and s.status = 'accepted'
         and s.role = 'editor'
    )
  )
  with check (
    (select auth.uid()) = user_id
    or exists (
      select 1
        from public.reminder_shares s
       where s.reminder_id = reminders.id
         and s.shared_with_user_id = (select auth.uid())
         and s.status = 'accepted'
         and s.role = 'editor'
    )
  );

drop policy if exists "reminders_delete_own" on public.reminders;
create policy "reminders_delete_own"
  on public.reminders
  for delete
  to authenticated
  using ((select auth.uid()) = user_id);

-- Checklists RLS (owner CRUD)
drop policy if exists "checklists_select_own" on public.checklists;
create policy "checklists_select_own"
  on public.checklists
  for select
  to authenticated
  using ((select auth.uid()) = user_id);

drop policy if exists "checklists_insert_own" on public.checklists;
create policy "checklists_insert_own"
  on public.checklists
  for insert
  to authenticated
  with check ((select auth.uid()) = user_id);

drop policy if exists "checklists_update_own" on public.checklists;
create policy "checklists_update_own"
  on public.checklists
  for update
  to authenticated
  using ((select auth.uid()) = user_id)
  with check ((select auth.uid()) = user_id);

drop policy if exists "checklists_delete_own" on public.checklists;
create policy "checklists_delete_own"
  on public.checklists
  for delete
  to authenticated
  using ((select auth.uid()) = user_id);

-- Reminder Shares RLS (owner manages shares; recipient can view and accept/decline)
drop policy if exists "reminder_shares_select_participants" on public.reminder_shares;
create policy "reminder_shares_select_participants"
  on public.reminder_shares
  for select
  to authenticated
  using (
    (select auth.uid()) = owner_id
    or (select auth.uid()) = shared_with_user_id
  );

drop policy if exists "reminder_shares_insert_owner" on public.reminder_shares;
create policy "reminder_shares_insert_owner"
  on public.reminder_shares
  for insert
  to authenticated
  with check (
    (select auth.uid()) = owner_id
    and exists (
      select 1
        from public.reminders r
       where r.id = reminder_id
         and r.user_id = (select auth.uid())
    )
  );

drop policy if exists "reminder_shares_update_participants" on public.reminder_shares;
create policy "reminder_shares_update_participants"
  on public.reminder_shares
  for update
  to authenticated
  using (
    (select auth.uid()) = owner_id
    or (select auth.uid()) = shared_with_user_id
  )
  with check (
    (select auth.uid()) = owner_id
    or (select auth.uid()) = shared_with_user_id
  );

drop policy if exists "reminder_shares_delete_owner" on public.reminder_shares;
create policy "reminder_shares_delete_owner"
  on public.reminder_shares
  for delete
  to authenticated
  using ((select auth.uid()) = owner_id);

-- User Classification Rules RLS (owner CRUD)
drop policy if exists "user_classification_rules_select_own" on public.user_classification_rules;
create policy "user_classification_rules_select_own"
  on public.user_classification_rules
  for select
  to authenticated
  using ((select auth.uid()) = user_id);

drop policy if exists "user_classification_rules_insert_own" on public.user_classification_rules;
create policy "user_classification_rules_insert_own"
  on public.user_classification_rules
  for insert
  to authenticated
  with check ((select auth.uid()) = user_id);

drop policy if exists "user_classification_rules_update_own" on public.user_classification_rules;
create policy "user_classification_rules_update_own"
  on public.user_classification_rules
  for update
  to authenticated
  using ((select auth.uid()) = user_id)
  with check ((select auth.uid()) = user_id);

drop policy if exists "user_classification_rules_delete_own" on public.user_classification_rules;
create policy "user_classification_rules_delete_own"
  on public.user_classification_rules
  for delete
  to authenticated
  using ((select auth.uid()) = user_id);
