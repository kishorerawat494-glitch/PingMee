import { createClient } from "npm:@supabase/supabase-js@2.109.0";
import { purgeHandler } from "./core.mjs";
import { deleteR2Objects, readR2Config, toR2Key } from "../_shared/r2.mjs";

const env = (name: string) => Deno.env.get(name);
const r2Config = (() => {
  try {
    return readR2Config(env);
  } catch {
    return null;
  }
})();

const admin = createClient(Deno.env.get("SUPABASE_URL")!, Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!, {
  auth: { persistSession: false, autoRefreshToken: false },
  global: { fetch: (url, init) => fetch(url, { ...init, signal: AbortSignal.timeout(5000) }) },
});

// Track family group IDs for each active actor during this purge request so R2-only
// family covers (not tracked in Supabase storage.objects) are also deleted before Auth purge.
const pendingFamilyIdsByActor = new Map<string, string[]>();

Deno.serve(purgeHandler({
  secret: Deno.env.get("PINGMEE_ACCOUNT_PURGE_OPERATOR_SECRET"),
  prepare: async (id: string, transfers: Record<string, string>, lease: string) => {
    const { data, error } = await admin.rpc("pingmee_prepare_confirmed_purge", {
      p_request: id,
      p_transfers: transfers,
      p_lease: lease,
    });
    if (error) throw error;
    if (data && typeof data.actor === "string") {
      pendingFamilyIdsByActor.set(data.actor.toLowerCase(), Object.keys(transfers || {}));
    }
    return data;
  },
  remove: async (bucket: string, paths: string[]) => {
    // Delete R2 copies first (404 treated as already deleted).
    if (r2Config) {
      const keys = paths.map((path) => toR2Key(bucket, path));
      await deleteR2Objects({ config: r2Config, keys });
    }
    // Strict legacy Supabase Storage cleanup (required for DB Auth delete trigger check).
    const { error } = await admin.storage.from(bucket).remove(paths);
    if (error) throw error;
  },
  deleteAuth: async (actor: string) => {
    const actorId = actor.toLowerCase();
    const familyIds = pendingFamilyIdsByActor.get(actorId) ?? [];
    try {
      // Proactively delete R2-only user profile photo & owned family covers (404 ignored).
      if (r2Config) {
        const keys = [
          `profile-photos/${actorId}/avatar.webp`,
          ...familyIds.map((gid) => `family-covers/${gid.toLowerCase()}/cover.webp`),
        ];
        await deleteR2Objects({ config: r2Config, keys });
      }
      const { error } = await admin.auth.admin.deleteUser(actor, false);
      if (error) throw error;
    } finally {
      pendingFamilyIdsByActor.delete(actorId);
    }
  },
}));
