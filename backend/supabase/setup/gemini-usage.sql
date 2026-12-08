-- Server-only rate counters. Stores no reminder text or audio.
begin;
create schema if not exists pingmee_private;
revoke all on schema pingmee_private from public, anon, authenticated;
create table if not exists pingmee_private.gemini_usage (
 bucket text primary key, started_at timestamptz not null, used integer not null
);
alter table pingmee_private.gemini_usage enable row level security;
grant usage on schema pingmee_private to service_role;
grant select, insert, update on pingmee_private.gemini_usage to service_role;
create or replace function public.pingmee_reserve_gemini(account_id uuid)
returns boolean language plpgsql security invoker set search_path = '' as $$
declare
 t timestamptz := statement_timestamp();
 m timestamptz := date_trunc('minute', t, 'UTC');
 d timestamptz := date_trunc('day', t, 'UTC');
begin
 if account_id is null then return false; end if;
 -- Serialise reservations to apply project and per-account caps together.
 perform pg_catalog.pg_advisory_xact_lock(672032, 19425);
 if exists (
  select 1 from pingmee_private.gemini_usage where
   (bucket='minute' and started_at=m and used>=20) or
   (bucket='day' and started_at=d and used>=500) or
   (bucket='minute:'||account_id and started_at=m and used>=4) or
   (bucket='day:'||account_id and started_at=d and used>=30)
 ) then return false; end if;
 insert into pingmee_private.gemini_usage as q(bucket,started_at,used)
 values ('minute',m,1),('day',d,1),('minute:'||account_id,m,1),('day:'||account_id,d,1)
 on conflict (bucket) do update set started_at=excluded.started_at,
 used=case when q.started_at=excluded.started_at then q.used+1 else 1 end;
 return true;
end;
$$;
revoke all on function public.pingmee_reserve_gemini(uuid) from public, anon, authenticated;
grant execute on function public.pingmee_reserve_gemini(uuid) to service_role;
commit;
