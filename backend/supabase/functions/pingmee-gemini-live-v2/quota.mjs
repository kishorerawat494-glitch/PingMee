const uuid = /^[\da-f]{8}(?:-[\da-f]{4}){3}-[\da-f]{12}$/i;

/** Server-only transactional usage reservations; failed mints do not count as successes. */
export function liveQuota(env, request = fetch) {
  const base = env("SUPABASE_URL")?.replace(/\/$/, "");
  const service = env("SUPABASE_SERVICE_ROLE_KEY");
  async function rpc(name, owner, reservation, extra = {}) {
    if (!base || !service || !uuid.test(owner) || !uuid.test(reservation)) throw new Error("Usage unavailable");
    const headers = { apikey: service, "content-type": "application/json" };
    if (!service.startsWith("sb_secret_")) headers.authorization = "Bearer " + service;
    const response = await request(base + "/rest/v1/rpc/" + name, {
      method: "POST",
      headers,
      body: JSON.stringify({ p_account: owner, p_reservation: reservation, ...extra }),
      redirect: "error", signal: AbortSignal.timeout(4000),
    });
    if (!response.ok) throw new Error("Usage unavailable");
    const result = await response.json();
    if (typeof result !== "boolean") throw new Error("Invalid usage result");
    return result;
  }
  return {
    begin: (owner, reservation) => rpc("pingmee_begin_gemini_live", owner, reservation),
    settle: (owner, reservation, success) => rpc("pingmee_settle_gemini_live", owner, reservation, { p_success: success }),
  };
}
