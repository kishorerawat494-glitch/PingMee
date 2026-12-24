import { createSessionHandler, readJson } from "./core.mjs";
import { serviceHeaders, serviceKey } from "../_shared/account-access.mjs";

const env = (name: string) => Deno.env.get(name);
let cachedSpeakEnabled: { value: boolean; expiresAt: number } | null = null;
const ENABLED_CACHE_MS = 30_000;

async function enabled(signal: AbortSignal) {
  if (env("PINGMEE_SPEAK_ENABLED") === "false") return false;
  const now = Date.now();
  if (cachedSpeakEnabled && now < cachedSpeakEnabled.expiresAt) return cachedSpeakEnabled.value;
  const base = env("SUPABASE_URL");
  const key = serviceKey(env);
  if (!base || !key) {
    console.warn("speak_enabled_missing_env");
    return false;
  }
  const url = new URL("/rest/v1/app_config", base);
  url.searchParams.set("select", "key,value");
  url.searchParams.set("key", "eq.speak_enabled");
  const timeout = AbortSignal.timeout(3000);
  const response = await fetch(url, {
    headers: serviceHeaders(key, { accept: "application/vnd.pgrst.object+json" }),
    redirect: "error",
    signal: AbortSignal.any([signal, timeout]),
  });
  if (!response.ok) {
    console.warn("speak_enabled_config_unavailable", response.status);
    void response.body?.cancel().catch(() => {});
    return false;
  }
  const row = await readJson(response, 1024, 3000, 503);
  const value = row.key === "speak_enabled" && row.value === true;
  cachedSpeakEnabled = { value, expiresAt: now + ENABLED_CACHE_MS };
  return value;
}

Deno.serve(createSessionHandler({ env, enabled }));
