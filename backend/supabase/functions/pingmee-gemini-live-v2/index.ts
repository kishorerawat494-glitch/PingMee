// Deploy this slug only. The legacy hosted slug still serves installed Build 105.
import { createSessionHandler, readJson } from "../pingmee-gemini-live/core.mjs";

const env = (name: string) => Deno.env.get(name);

// Only this native reminder lane accepts Supabase anonymous sessions.
// Legacy endpoints keep their existing account checks and quota contracts.
async function enabled(signal: AbortSignal) {
  if (env("PINGMEE_SPEAK_ENABLED") === "false") return false;
  const base = env("SUPABASE_URL");
  const key = env("SUPABASE_SERVICE_ROLE_KEY");
  if (!base || !key) return false;
  const url = new URL("/rest/v1/app_config", base);
  url.searchParams.set("select", "key,value");
  url.searchParams.set("key", "eq.speak_enabled");
  const timeout = AbortSignal.timeout(3000);
  const response = await fetch(url, {
    headers: { apikey: key, Authorization: "Bearer " + key, accept: "application/vnd.pgrst.object+json" },
    redirect: "error", signal: AbortSignal.any([signal, timeout]),
  });
  if (!response.ok) {
    void response.body?.cancel().catch(() => {});
    return false;
  }
  const row = await readJson(response, 1024, 3000, 503);
  return row.key === "speak_enabled" && row.value === true;
}

Deno.serve(createSessionHandler({ env, allowBlocking: true, openReminderV1: true, enabled }));
