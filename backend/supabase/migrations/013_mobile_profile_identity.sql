-- Preserve the existing verified profile RPC and add the caller's own numeric ID.
begin;
create function pingmee_v2.mobile_profile_with_id(p_profile jsonb)
returns jsonb language plpgsql security definer set search_path='' as $$
declare who bigint:=pingmee_v2.current_profile_id();
begin
 return pingmee_v2.mobile_profile(p_profile)||jsonb_build_object('user_id',who);
end $$;
revoke all on function pingmee_v2.mobile_profile_with_id(jsonb) from public,anon,authenticated,service_role;
grant execute on function pingmee_v2.mobile_profile_with_id(jsonb) to authenticated;
create or replace function public.pingmee_mobile_profile_v2(p_profile jsonb default null)
returns jsonb language sql set search_path='' as $$ select pingmee_v2.mobile_profile_with_id(p_profile) $$;

-- Only initialize a new profile for the verified caller. Metadata is display-only.
create function pingmee_v2.initial_profile_fields() returns trigger
language plpgsql security definer set search_path='' as $$
declare attrs jsonb; display text; country text; phone text;
begin
 if new.uuid is distinct from auth.uid() then return new; end if;
 select raw_user_meta_data into attrs from auth.users where id=new.uuid and is_anonymous=false
   and email_confirmed_at is not null and deleted_at is null;
 if not found then return new; end if;
 display:=btrim(coalesce(attrs->>'display_name',attrs->>'full_name',attrs->>'name'));
 country:=upper(btrim(attrs->>'country_code'));
 phone:=attrs->>'phone';
 if new.display_name is null and length(display) between 1 and 60 and display !~ '[[:cntrl:]]'
 then new.display_name:=display; end if;
 if new.country_code is null and country ~ '^[A-Z]{2}$' then new.country_code:=country; end if;
 if new.contact_number is null and phone ~ '^[+][1-9][0-9]{6,14}$' then new.contact_number:=substr(phone,2)::bigint; end if;
 return new;
end $$;
revoke all on function pingmee_v2.initial_profile_fields() from public,anon,authenticated,service_role;
create trigger pingmee_initial_profile_fields before insert on public.profiles
 for each row execute function pingmee_v2.initial_profile_fields();
commit;
