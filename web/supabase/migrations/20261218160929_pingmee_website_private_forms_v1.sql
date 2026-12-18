begin;
create schema pingmee_website_forms;
revoke all on schema pingmee_website_forms from public, anon, authenticated;
grant usage on schema pingmee_website_forms to service_role;

create table pingmee_website_forms.waitlist_signups (
 id uuid primary key default gen_random_uuid(),
 email text not null unique check (email = lower(btrim(email)) and char_length(email) between 3 and 254),
 created_at timestamptz not null default now()
);
create table pingmee_website_forms.contact_submissions (
 id uuid primary key default gen_random_uuid(),
 name text not null check (char_length(btrim(name)) between 1 and 120),
 email text not null check (char_length(email) between 3 and 254),
 topic text not null check (topic in ('support','waitlist','business','privacy','general')),
 message text not null check (char_length(btrim(message)) between 1 and 3000),
 created_at timestamptz not null default now()
);
create index pingmee_website_waitlist_created_idx on pingmee_website_forms.waitlist_signups (created_at);
create index pingmee_website_contact_created_idx on pingmee_website_forms.contact_submissions (created_at);
create index pingmee_website_contact_email_created_idx on pingmee_website_forms.contact_submissions ((lower(email)), created_at);
alter table pingmee_website_forms.waitlist_signups enable row level security;
alter table pingmee_website_forms.contact_submissions enable row level security;
revoke all on all tables in schema pingmee_website_forms from public, anon, authenticated;
grant select, insert on all tables in schema pingmee_website_forms to service_role;

create function public.pingmee_website_submit_v1(p_kind text, p_payload jsonb)
returns text
language plpgsql
security invoker
set search_path = pg_catalog
as $$
declare
 v_email text := btrim(p_payload->>'email');
begin
 if p_kind not in ('waitlist','contact') or p_kind is null or v_email is null
    or char_length(v_email) not between 3 and 254 or position('@' in v_email) = 0 then
  return 'invalid';
 end if;

 if not pg_catalog.pg_try_advisory_xact_lock(1282107401, case when p_kind='waitlist' then 1 else 2 end) then
  return 'limited';
 end if;

 if p_kind = 'waitlist' then
  v_email := lower(v_email);
  if exists (select 1 from pingmee_website_forms.waitlist_signups where email = v_email) then
   return 'ok';
  end if;
  if (select count(*) from pingmee_website_forms.waitlist_signups where created_at > now()-interval '15 minutes') >= 120 then
   return 'limited';
  end if;
  insert into pingmee_website_forms.waitlist_signups(email) values (v_email) on conflict (email) do nothing;
 else
  if (select count(*) from pingmee_website_forms.contact_submissions where created_at > now()-interval '15 minutes') >= 120
     or (select count(*) from pingmee_website_forms.contact_submissions
       where lower(email) = lower(v_email) and created_at > now()-interval '1 hour') >= 5 then
   return 'limited';
  end if;
  insert into pingmee_website_forms.contact_submissions (name,email,topic,message)
    values (p_payload->>'name',v_email,p_payload->>'topic',p_payload->>'message');
 end if;
 return 'ok';
end;
$$;
revoke all on function public.pingmee_website_submit_v1(text,jsonb) from public, anon, authenticated;
grant execute on function public.pingmee_website_submit_v1(text,jsonb) to service_role;
commit;
