import { createSessionHandler, readJson } from "./core.mjs";

const env = (name: string) => Deno.env.get(name);

async function enabled(signal: AbortSignal) {
  if (env("PINGMEE_SPEAK_ENABLED") === "false") return false;
  const base = env("SUPABASE_URL");
  const key = env("SUPABASE_SERVICE_ROLE_KEY");
  if (!base || !key) {
    console.warn("speak_enabled_missing_env");
    return false;
  }
  const url = new URL("/rest/v1/app_config", base);
  url.searchParams.set("select", "key,value");
  url.searchParams.set("key", "eq.speak_enabled");
  const timeout = AbortSignal.timeout(3000);
  const response = await fetch(url, {
    headers: { apikey: key, Authorization: "Bearer " + key, accept: "application/vnd.pgrst.object+json" },
    redirect: "error",
    signal: AbortSignal.any([signal, timeout]),
  });
  if (!response.ok) {
    console.warn("speak_enabled_config_unavailable", response.status);
    void response.body?.cancel().catch(() => {});
    return false;
  }
  const row = await readJson(response, 1024, 3000, 503);
  return row.key === "speak_enabled" && row.value === true;
}

Deno.serve(createSessionHandler({ env, enabled }));
