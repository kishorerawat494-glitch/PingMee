import { accountAccess } from "../_shared/account-access.mjs";
import { readJson } from "../pingmee-gemini-live-v2/core.mjs";

const origins = new Set([
  "https://pingmeeapp.in", "https://www.pingmeeapp.in",
  "https://pingmee-d2876.web.app", "https://pingmee-d2876.firebaseapp.com",
]);
const project = Deno.env.get("SUPABASE_URL");
const publicKey = Deno.env.get("SUPABASE_ANON_KEY");
const access = accountAccess((name: string) =>
  name === "SUPABASE_URL" ? project : name === "SUPABASE_ANON_KEY" ? publicKey : undefined
);
const uuid = (id: unknown): id is string =>
  typeof id === "string" && /^[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}$/.test(id);

type Fields = Record<string, unknown>;
function object(value: unknown): value is Fields {
  return !!value && typeof value === "object" && !Array.isArray(value);
}

function receipt(value: unknown) {
  if (!object(value) || !uuid(value.request_id) ||
      (value.status !== "pending" && value.status !== "in_review") ||
      typeof value.requested_at !== "string" || !Number.isFinite(Date.parse(value.requested_at))) {
    throw Error();
  }
  return { request_id: value.request_id, status: value.status, requested_at: value.requested_at };
}

// Confirmation records intent only. The independent operator workflow owns all destructive work.
Deno.serve(async (request: Request) => {
  const origin = request.headers.get("origin");
  const headers = new Headers({
    "Cache-Control": "no-store",
    "X-Content-Type-Options": "nosniff",
    "Vary": "Origin",
  });
  const reply = (status: number, data: Fields) => Response.json(data, { status, headers });
  if (origin !== null) {
    if (!origins.has(origin)) return reply(403, { error: "origin_denied" });
    headers.set("Access-Control-Allow-Origin", origin);
  }
  if (request.method === "OPTIONS") {
    headers.set("Access-Control-Allow-Methods", "POST, OPTIONS");
    headers.set("Access-Control-Allow-Headers", "authorization, apikey, content-type, x-client-info");
    return new Response(null, { status: 204, headers });
  }
  if (request.method !== "POST") {
    headers.set("Allow", "POST, OPTIONS");
    return reply(405, { error: "method_not_allowed" });
  }
  if (!/^application\/json(?:\s*;|$)/i.test(request.headers.get("content-type") ?? "")) {
    return reply(415, { error: "json_required" });
  }
  const authorization = request.headers.get("authorization");
  if (!authorization) return reply(401, { error: "sign_in_required" });
  if (!project || !publicKey) return reply(503, { error: "service_unavailable" });
  const invalid = () => reply(400, { error: "invalid_request" });
  const input: unknown = await readJson(request, 16384, 4000, 400).catch(() => null);
  if (!object(input)) return invalid();
  const { action, confirmation, family_plan, group_id } = input;
  const fields = Object.keys(input).length;
  if (action === "confirm") {
    if (fields !== 3 || confirmation !== "delete permanently" || !object(family_plan) ||
        !Object.entries(family_plan).every(([key, choice]) => uuid(key) && (choice === "dissolve" || uuid(choice)))) {
      return invalid();
    }
  } else if (action === "members") {
    if (fields !== 2 || !uuid(group_id)) return invalid();
  } else if (fields !== 1 || (action !== "status" && action !== "families")) return invalid();

  const rpc = async (name: string, body: Fields): Promise<unknown> => {
    const response = await fetch(new URL("/rest/v1/rpc/" + name, project), {
      method: "POST",
      headers: { authorization, apikey: publicKey, "Content-Type": "application/json" },
      body: JSON.stringify(body), signal: AbortSignal.timeout(6000), redirect: "error",
    });
    if (!response.ok) {
      await response.body?.cancel();
      if (response.status === 401) throw reply(401, { error: "sign_in_required" });
      if (response.status === 403) throw reply(403, { error: "reauthenticate_or_review_plan" });
      if (response.status === 400 || response.status === 409) throw reply(409, { error: "review_family_plan" });
      throw Error();
    }
    return response.status === 204 ? null : response.json();
  };

  try {
    if (!await access.verifyAccount(request)) return reply(401, { error: "sign_in_required" });
    if (action === "status") {
      const result = await rpc("pingmee_account_deletion_status", {});
      return reply(200, { request: result === null ? null : receipt(result) });
    }
    if (action === "confirm") {
      // SQL rechecks session age, current ownership and successor eligibility atomically.
      const result = await rpc("pingmee_confirm_account_deletion", {
        p_confirmation: confirmation, p_family_plan: family_plan,
      });
      return reply(202, { request: receipt(result) });
    }
    const groups = await rpc("pingmee_family_app_v2", { action: "list_groups", args: {} });
    if (!Array.isArray(groups)) throw Error();
    const families = groups.flatMap((group: unknown) => {
      if (!object(group) || !uuid(group.id) || typeof group.label !== "string" || typeof group.owner !== "boolean") {
        throw Error();
      }
      return group.owner ? [{ id: group.id, label: group.label }] : [];
    });
    if (action === "families") return reply(200, { families });
    if (!families.some(group => group.id === group_id)) return reply(403, { error: "owner_required" });
    const rows = await rpc("pingmee_family_app_v2", { action: "members", args: { group_id } });
    if (!Array.isArray(rows)) throw Error();
    const members = rows.map((row: unknown) => {
      if (!object(row) || !uuid(row.id) || typeof row.display_name !== "string") throw Error();
      return { id: row.id, display_name: row.display_name };
    });
    return reply(200, { members });
  } catch (failure) {
    if (failure instanceof Response) return failure;
    return reply(503, { error: "request_unconfirmed" });
  }
});
