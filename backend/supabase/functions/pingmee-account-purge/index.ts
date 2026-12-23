import { createClient } from "npm:@supabase/supabase-js@2.109.0";
import { purgeHandler, stripSecretBearer } from "./core.mjs";
import { deleteR2Objects, readR2Config } from "../_shared/r2.mjs";
import { serviceKey } from "../_shared/account-access.mjs";

const env = (name: string) => Deno.env.get(name);
const serviceRoleKey = serviceKey(env);
const r2Config = (() => {
  try {
    return readR2Config(env);
  } catch {
    return null;
  }
})();

const admin = createClient(Deno.env.get("SUPABASE_URL")!, serviceRoleKey, {
  auth: { persistSession: false, autoRefreshToken: false },
  global: {
    fetch: (url, init) => {
      const headers = stripSecretBearer(init?.headers, serviceRoleKey);
      return fetch(url, { ...init, headers, signal: AbortSignal.timeout(5000) });
    },
  },
});

Deno.serve(purgeHandler({
  secret: Deno.env.get("PINGMEE_ACCOUNT_PURGE_OPERATOR_SECRET"),
  prepare: async (id: string, transfers: Record<string, string>, lease: string) => {
    const { data, error } = await admin.rpc("pingmee_prepare_confirmed_purge", {
      p_request: id,
      p_transfers: transfers,
      p_lease: lease,
    });
    if (error) throw error;
    if (data?.status === "in_review" && !r2Config) throw Error("R2 unavailable");
    return data;
  },
  remove: async (bucket: string, paths: string[]) => {
    // Legacy inventory can include transferred groups. Never derive R2 targets from it.
    const { error } = await admin.storage.from(bucket).remove(paths);
    if (error) throw error;
  },
  removeR2: async (actor: string, dissolved: string[]) => {
    if (!r2Config) throw Error("R2 unavailable");
    await deleteR2Objects({
      config: r2Config,
      strict: true,
      keys: [
        `profile-photos/${actor.toLowerCase()}/avatar.webp`,
        ...dissolved.map(id => `family-covers/${id.toLowerCase()}/cover.webp`),
      ],
    });
  },
  deleteAuth: async (actor: string) => {
    const { error } = await admin.auth.admin.deleteUser(actor, false);
    if (error) throw error;
  },
}));
