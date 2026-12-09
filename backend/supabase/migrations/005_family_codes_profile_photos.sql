-- Additive: existing install versions keep their original invite RPC.
BEGIN;
CREATE TABLE pingmee_v2.permanent_family_codes (
  family_id uuid PRIMARY KEY REFERENCES public.family_groups(family_id) ON DELETE CASCADE,
  code text UNIQUE NOT NULL CHECK(code ~ '^[23456789ABCDEFGHJKLMNPQRSTUVWXYZ]{8}$')
);
ALTER TABLE pingmee_v2.permanent_family_codes ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON pingmee_v2.permanent_family_codes FROM PUBLIC, anon, authenticated;
CREATE TABLE pingmee_v2.permanent_family_join_window (
  profile_id bigint PRIMARY KEY REFERENCES public.profiles(user_id) ON DELETE CASCADE,
  attempts int NOT NULL,
  window_at timestamptz NOT NULL
);
ALTER TABLE pingmee_v2.permanent_family_join_window ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON pingmee_v2.permanent_family_join_window FROM PUBLIC, anon, authenticated;

CREATE FUNCTION public.pingmee_permanent_family_code(p_action text,p_args jsonb)
RETURNS jsonb LANGUAGE plpgsql SECURITY DEFINER SET search_path='' AS $fn$
DECLARE me bigint:=pingmee_v2.current_profile_id(); g uuid; candidate text; current_code text;
  letters constant text:='23456789ABCDEFGHJKLMNPQRSTUVWXYZ'; bytes bytea; attempts int; i int;
  prior_status text; now_at timestamptz:=statement_timestamp();
BEGIN
  IF auth.uid() IS NULL OR me IS NULL THEN RAISE insufficient_privilege; END IF;
  IF p_action IN ('code','rotate_code') THEN
    IF coalesce(p_args->>'group_id','') !~* '^[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}$' THEN
      RETURN jsonb_build_object('ok',false,'reason','invalid');
    END IF;
    g:=(p_args->>'group_id')::uuid;
    PERFORM 1 FROM public.family_groups f WHERE f.family_id=g AND f.owner_id=me FOR UPDATE;
    IF NOT FOUND THEN RAISE insufficient_privilege; END IF;
    IF NOT EXISTS (SELECT 1 FROM public.family_members m WHERE m.family_id=g AND m.relative_id=me AND m.status='active') THEN RAISE insufficient_privilege; END IF;
    SELECT c.code INTO current_code FROM pingmee_v2.permanent_family_codes c WHERE c.family_id=g;
    IF current_code IS NOT NULL AND p_action='code' THEN RETURN jsonb_build_object('ok',true,'token',current_code); END IF;
    FOR attempt IN 1..8 LOOP
      candidate:='';bytes:=uuid_send(gen_random_uuid());
      FOR i IN 0..7 LOOP
        candidate:=candidate||substr(letters,get_byte(bytes,CASE WHEN i<6 THEN i ELSE i+1 END)%32+1,1);
      END LOOP;
      IF candidate=current_code THEN CONTINUE; END IF;
      BEGIN
        INSERT INTO pingmee_v2.permanent_family_codes (family_id,code) VALUES(g,candidate)
          ON CONFLICT(family_id) DO UPDATE SET code=excluded.code;
        RETURN jsonb_build_object('ok',true,'token',candidate);
      EXCEPTION WHEN unique_violation THEN NULL;
      END;
    END LOOP;
    RETURN jsonb_build_object('ok',false,'reason','unavailable');
  ELSIF p_action='join_code' THEN
    INSERT INTO pingmee_v2.permanent_family_join_window AS w(profile_id,attempts,window_at)
      VALUES(me,1,now_at)
      ON CONFLICT(profile_id) DO UPDATE SET
        attempts=CASE WHEN w.window_at<now_at-interval '15 minutes' THEN 1 ELSE least(7,w.attempts+1) END,
        window_at=CASE WHEN w.window_at<now_at-interval '15 minutes' THEN now_at ELSE w.window_at END
      RETURNING w.attempts INTO attempts;
    IF attempts>6 THEN RETURN jsonb_build_object('ok',false,'reason','try_later'); END IF;
    candidate:=upper(btrim(coalesce(p_args->>'token','')));
    IF candidate!~'^[23456789ABCDEFGHJKLMNPQRSTUVWXYZ]{8}$' THEN RETURN jsonb_build_object('ok',false,'reason','invite_unavailable'); END IF;
    SELECT c.family_id INTO g FROM pingmee_v2.permanent_family_codes c WHERE c.code=candidate;
    IF g IS NULL THEN RETURN jsonb_build_object('ok',false,'reason','invite_unavailable'); END IF;
    PERFORM 1 FROM public.family_groups f WHERE f.family_id=g FOR UPDATE;
    IF NOT EXISTS(SELECT 1 FROM pingmee_v2.permanent_family_codes c WHERE c.family_id=g AND c.code=candidate) THEN
      RETURN jsonb_build_object('ok',false,'reason','invite_unavailable');
    END IF;
    SELECT m.status INTO prior_status FROM public.family_members m WHERE m.family_id=g AND m.relative_id=me;
    IF FOUND AND prior_status='active' THEN RETURN jsonb_build_object('ok',true,'id',g,'already_member',true); END IF;
    -- A previously removed member cannot regain access using a saved permanent code.
    IF FOUND THEN RETURN jsonb_build_object('ok',false,'reason','invite_unavailable'); END IF;
    INSERT INTO public.family_members(family_id,relative_id,joined_at,status) VALUES(g,me,now_at,'active');
    RETURN jsonb_build_object('ok',true,'id',g);
  END IF;
  RETURN jsonb_build_object('ok',false,'reason','invalid');
END;
$fn$;
REVOKE ALL ON FUNCTION public.pingmee_permanent_family_code(text,jsonb) FROM PUBLIC, anon, authenticated;
GRANT EXECUTE ON FUNCTION public.pingmee_permanent_family_code(text,jsonb) TO authenticated;

INSERT INTO storage.buckets(id,name,public,file_size_limit,allowed_mime_types)
VALUES('pingmee-profile-photos','pingmee-profile-photos',false,262144,ARRAY['image/jpeg']);
CREATE POLICY pingmee_photo_read_own ON storage.objects FOR SELECT TO authenticated
  USING(bucket_id='pingmee-profile-photos' AND name=(SELECT auth.uid())::text||'/avatar.jpg');
CREATE POLICY pingmee_photo_insert_own ON storage.objects FOR INSERT TO authenticated
  WITH CHECK(bucket_id='pingmee-profile-photos' AND name=(SELECT auth.uid())::text||'/avatar.jpg');
CREATE POLICY pingmee_photo_update_own ON storage.objects FOR UPDATE TO authenticated
  USING(bucket_id='pingmee-profile-photos' AND name=(SELECT auth.uid())::text||'/avatar.jpg')
  WITH CHECK(bucket_id='pingmee-profile-photos' AND name=(SELECT auth.uid())::text||'/avatar.jpg');
CREATE POLICY pingmee_photo_delete_own ON storage.objects FOR DELETE TO authenticated
  USING(bucket_id='pingmee-profile-photos' AND name=(SELECT auth.uid())::text||'/avatar.jpg');
COMMIT;
