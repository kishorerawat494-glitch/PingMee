-- Forward-compatible, additive rollout. Verify on staging before applying to production.
-- Family cover: one private object at <family_id>/cover.webp. No public/signed URLs or table row rewrites.
BEGIN;

INSERT INTO storage.buckets(id,name,public,file_size_limit,allowed_mime_types)
VALUES ('pingmee-family-photos','pingmee-family-photos',false,262144,ARRAY['image/webp'])
ON CONFLICT (id) DO NOTHING;
DO $bucket_check$
BEGIN
  IF NOT EXISTS(SELECT 1 FROM storage.buckets WHERE id='pingmee-family-photos'
    AND public IS FALSE AND file_size_limit=262144 AND allowed_mime_types=ARRAY['image/webp']) THEN
    RAISE EXCEPTION 'Existing Family Photo bucket does not satisfy private WebP policy';
  END IF;
END;
$bucket_check$;

-- These helpers live outside the exposed public schema and use the existing verified-session profile lookup.
CREATE OR REPLACE FUNCTION pingmee_v2.family_cover_access(object_name text, require_owner boolean)
RETURNS boolean LANGUAGE plpgsql SECURITY DEFINER SET search_path='' AS $body$
DECLARE caller bigint; family uuid;
BEGIN
  IF object_name IS NULL OR object_name !~ '^[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}/cover[.]webp$'
     OR require_owner IS NULL OR auth.uid() IS NULL THEN RETURN false; END IF;
  caller := pingmee_v2.current_profile_id();
  family := split_part(object_name, '/', 1)::uuid;
  RETURN EXISTS (
    SELECT 1 FROM public.family_groups g
    JOIN public.family_members m ON m.family_id=g.family_id
    WHERE g.family_id=family AND m.relative_id=caller AND m.status='active'
      AND (NOT require_owner OR g.owner_id=caller)
  );
EXCEPTION WHEN insufficient_privilege THEN RETURN false;
END;
$body$;

CREATE OR REPLACE FUNCTION pingmee_v2.family_avatar_access(object_name text)
RETURNS boolean LANGUAGE plpgsql SECURITY DEFINER SET search_path='' AS $body$
DECLARE caller bigint; subject uuid;
BEGIN
  IF object_name IS NULL OR object_name !~ '^[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}/avatar[.]jpg$'
     OR auth.uid() IS NULL THEN RETURN false; END IF;
  caller := pingmee_v2.current_profile_id();
  subject := split_part(object_name, '/', 1)::uuid;
  RETURN EXISTS (
    SELECT 1 FROM public.profiles p
    JOIN public.family_members pictured ON pictured.relative_id=p.user_id AND pictured.status='active'
    JOIN public.family_members viewer ON viewer.family_id=pictured.family_id AND viewer.status='active'
    WHERE p.uuid=subject AND viewer.relative_id=caller
  );
EXCEPTION WHEN insufficient_privilege THEN RETURN false;
END;
$body$;

REVOKE ALL ON FUNCTION pingmee_v2.family_cover_access(text,boolean) FROM PUBLIC,anon,authenticated;
REVOKE ALL ON FUNCTION pingmee_v2.family_avatar_access(text) FROM PUBLIC,anon,authenticated;
GRANT EXECUTE ON FUNCTION pingmee_v2.family_cover_access(text,boolean), pingmee_v2.family_avatar_access(text) TO authenticated;

DROP POLICY IF EXISTS pingmee_family_cover_read ON storage.objects;
CREATE POLICY pingmee_family_cover_read ON storage.objects FOR SELECT TO authenticated
  USING(CASE WHEN bucket_id='pingmee-family-photos' THEN pingmee_v2.family_cover_access(name,false) ELSE false END);
DROP POLICY IF EXISTS pingmee_family_cover_insert ON storage.objects;
CREATE POLICY pingmee_family_cover_insert ON storage.objects FOR INSERT TO authenticated
  WITH CHECK(CASE WHEN bucket_id='pingmee-family-photos' THEN pingmee_v2.family_cover_access(name,true) ELSE false END);
DROP POLICY IF EXISTS pingmee_family_cover_update ON storage.objects;
CREATE POLICY pingmee_family_cover_update ON storage.objects FOR UPDATE TO authenticated
  USING(CASE WHEN bucket_id='pingmee-family-photos' THEN pingmee_v2.family_cover_access(name,true) ELSE false END)
  WITH CHECK(CASE WHEN bucket_id='pingmee-family-photos' THEN pingmee_v2.family_cover_access(name,true) ELSE false END);
DROP POLICY IF EXISTS pingmee_family_cover_delete ON storage.objects;
CREATE POLICY pingmee_family_cover_delete ON storage.objects FOR DELETE TO authenticated
  USING(CASE WHEN bucket_id='pingmee-family-photos' THEN pingmee_v2.family_cover_access(name,true) ELSE false END);
DROP POLICY IF EXISTS pingmee_family_member_avatar_read ON storage.objects;
CREATE POLICY pingmee_family_member_avatar_read ON storage.objects FOR SELECT TO authenticated
  USING(CASE WHEN bucket_id='pingmee-profile-photos' THEN pingmee_v2.family_avatar_access(name) ELSE false END);
COMMIT;
