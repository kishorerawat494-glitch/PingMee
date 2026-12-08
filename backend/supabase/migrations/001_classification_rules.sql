create table if not exists public.classification_rules (
  id uuid primary key default gen_random_uuid(),
  keyword text unique not null,
  gravity text not null check (gravity in ('normal', 'high', 'urgent')),
  category text not null check (category in ('Personal', 'Work', 'Health', 'Study', 'Bills', 'Other')),
  urgent_window_minutes int not null default 720 check (urgent_window_minutes > 0),
  active boolean not null default true,
  updated_at timestamptz not null default now()
);

alter table public.classification_rules enable row level security;

drop policy if exists "classification_rules_authenticated_read" on public.classification_rules;
create policy "classification_rules_authenticated_read"
  on public.classification_rules
  for select
  to authenticated
  using (active = true);

insert into public.classification_rules (keyword, gravity, category, urgent_window_minutes)
values
  ('hospital', 'high', 'Health', 720),
  ('अस्पताल', 'high', 'Health', 720),
  ('doctor', 'high', 'Health', 720),
  ('डॉक्टर', 'high', 'Health', 720),
  ('medicine', 'high', 'Health', 720),
  ('dawai', 'high', 'Health', 720),
  ('दवाई', 'high', 'Health', 720),
  ('emergency', 'urgent', 'Health', 720),
  ('urgent', 'urgent', 'Personal', 720),
  ('zaroori', 'high', 'Personal', 720),
  ('ज़रूरी', 'high', 'Personal', 720),
  ('flight', 'high', 'Personal', 720),
  ('train', 'high', 'Personal', 720),
  ('exam', 'high', 'Study', 720),
  ('interview', 'high', 'Work', 720),
  ('emi', 'high', 'Bills', 720),
  ('bill', 'high', 'Bills', 720),
  ('deadline', 'high', 'Work', 720),
  ('tax', 'high', 'Bills', 720),
  ('meeting', 'high', 'Work', 720)
on conflict (keyword) do nothing;
