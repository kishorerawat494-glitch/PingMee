import { serviceHeaders, serviceKey } from "../_shared/account-access.mjs";

const uuid = /^[\da-f]{8}(?:-[\da-f]{4}){3}-[\da-f]{12}$/i;

/** Server-only transactional usage reservations; failed mints do not count as successes. */
export function liveQuota(env, request = fetch) {
  const base = env("SUPABASE_URL")?.replace(/\/$/, "");
  const service = serviceKey(env);
  async function rpc(name, owner, reservation, extra = {}) {
    if (!base || !service || !uuid.test(owner) || !uuid.test(reservation)) throw new Error("Usage unavailable");
    const response = await request(base + "/rest/v1/rpc/" + name, {
      method: "POST",
      headers: serviceHeaders(service, { "content-type": "application/json" }),
      body: JSON.stringify({ p_account: owner, p_reservation: reservation, ...extra }),
      redirect: "error", signal: AbortSignal.timeout(4000),
    });
    if (!response.ok) {
      void response.body?.cancel().catch(() => {});
      throw new Error("Usage unavailable");
    }
    const result = await response.json();
    if (typeof result !== "boolean") throw new Error("Invalid usage result");
    return result;
  }
  return {
    begin: (owner, reservation) => rpc("pingmee_begin_gemini_live", owner, reservation),
    settle: (owner, reservation, success) => rpc("pingmee_settle_gemini_live", owner, reservation, { p_success: success }),
  };
}
