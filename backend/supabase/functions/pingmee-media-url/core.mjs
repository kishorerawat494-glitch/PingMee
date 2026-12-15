import { accountAccess } from "../_shared/account-access.mjs";
import { readJson } from "../pingmee-gemini-live-v2/core.mjs";
import { deleteR2Objects, fetchR2Json, presignR2, readR2Config } from "../_shared/r2.mjs";

const UUID = /^[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}$/i;
const ICON_KEY = /^[a-z0-9][a-z0-9_-]{0,47}$/;
const REVISION = /^[A-Za-z0-9._-]{1,64}$/;

const reply = (status, body) =>
  Response.json(body, {
    status,
    headers: {
      "Cache-Control": "no-store",
      "X-Content-Type-Options": "nosniff",
    },
  });

function isPlainObject(v) {
  return !!v && typeof v === "object" && !Array.isArray(v);
}

export function createMediaHandler({ env, request = fetch, clock = () => new Date(), access = accountAccess(env, request) }) {
  return async (req) => {
    if (req.method !== "POST") return reply(405, { error: "method_not_allowed" });
    if (!/^application\/json(?:\s*;|$)/i.test(req.headers.get("content-type") ?? "")) {
      return reply(415, { error: "json_required" });
    }
    const authorization = req.headers.get("authorization");
    if (!authorization) return reply(401, { error: "sign_in_required" });

    const base = (env("SUPABASE_URL") || "").replace(/\/$/, "");
    const anonKey = (env("SUPABASE_ANON_KEY") || "").trim();
    let r2;
    try {
      r2 = readR2Config(env);
    } catch {
      return reply(503, { error: "storage_misconfigured" });
    }
    if (!base || !anonKey || !r2) return reply(503, { error: "storage_unavailable" });

    const body = await readJson(req, 8192, 4000, 400).catch(() => null);
    if (!isPlainObject(body) || typeof body.action !== "string") {
      return reply(400, { error: "invalid_request" });
    }

    let userId;
    try {
      userId = await access.verifyAccount(req);
    } catch {
      return reply(503, { error: "auth_unavailable" });
    }
    if (!userId) return reply(401, { error: "sign_in_required" });

    const now = clock();

    // Action 1: Task Icons Catalog (R2 manifest + short-lived presigned GET URLs per icon)
    if (body.action === "task_icons") {
      const known = body.known_revision == null ? null : String(body.known_revision).trim();
      if (known !== null && !REVISION.test(known)) return reply(400, { error: "invalid_revision" });
      try {
        const manifest = await fetchR2Json({ config: r2, key: "task-icons/manifest.json", request, now });
        if (!manifest || typeof manifest.revision !== "string" || !REVISION.test(manifest.revision) || !Array.isArray(manifest.icons)) {
          return reply(404, { error: "icon_manifest_not_found" });
        }
        if (known && manifest.revision === known) {
          return reply(200, { revision: manifest.revision, unchanged: true });
        }
        if (manifest.icons.length < 1 || manifest.icons.length > 256 || new Set(manifest.icons).size !== manifest.icons.length) return reply(503, { error: "icon_manifest_invalid" });
        const urls = {};
        for (const rawKey of manifest.icons) {
          if (typeof rawKey !== "string" || !ICON_KEY.test(rawKey)) {
            return reply(503, { error: "icon_manifest_invalid" });
          }
          urls[rawKey] = await presignR2({
            config: r2,
            method: "GET",
            key: `task-icons/${manifest.revision}/${rawKey}.webp`,
            expiresSeconds: 120,
            now,
          });
        }
        return reply(200, { revision: manifest.revision, unchanged: false, urls });
      } catch {
        return reply(503, { error: "storage_unavailable" });
      }
    }

    // Action 2 & 3: Family Cover Photo Upload / Download / Delete
    if (body.action === "family_cover_upload" || body.action === "family_cover_download" || body.action === "family_cover_delete") {
      const groupId = typeof body.group_id === "string" ? body.group_id.trim() : "";
      if (!UUID.test(groupId)) return reply(400, { error: "invalid_group" });

      try {
        const rpcRes = await request(`${base}/rest/v1/rpc/pingmee_family_app_v2`, {
          method: "POST",
          redirect: "error",
          signal: AbortSignal.timeout(6000),
          headers: {
            authorization,
            apikey: anonKey,
            "Content-Type": "application/json",
          },
          body: JSON.stringify({ action: "list_groups", args: {} }),
        });
        if (!rpcRes.ok) {
          void rpcRes.body?.cancel().catch(() => {});
          return reply(rpcRes.status === 401 ? 401 : 503, {
            error: rpcRes.status === 401 ? "sign_in_required" : "family_check_failed",
          });
        }
        const groups = await rpcRes.json();
        if (!Array.isArray(groups)) return reply(503, { error: "family_check_failed" });
        const match = groups.find((g) => isPlainObject(g) && typeof g.id === "string" && g.id.toLowerCase() === groupId.toLowerCase());
        if (!match) return reply(403, { error: "forbidden" });
        if ((body.action === "family_cover_upload" || body.action === "family_cover_delete") && match.owner !== true) {
          return reply(403, { error: "owner_required" });
        }

        const key = `family-covers/${groupId.toLowerCase()}/cover.webp`;
        if (body.action === "family_cover_delete") {
          await deleteR2Objects({ config: r2, keys: [key], request, now });
          return reply(200, { ok: true, key });
        }
        const isUpload = body.action === "family_cover_upload";
        const url = await presignR2({
          config: r2,
          method: isUpload ? "PUT" : "GET",
          key,
          expiresSeconds: 60,
          contentType: isUpload ? "image/webp" : null,
          now,
        });
        return reply(200, {
          url,
          method: isUpload ? "PUT" : "GET",
          key,
          expires_in: 60,
          content_type: "image/webp",
        });
      } catch {
        return reply(503, { error: "storage_unavailable" });
      }
    }

    // Delete only the authenticated account's own R2 avatar. Never accept a target key or UUID from the caller.
    if (body.action === "profile_photo_delete") {
      if (Object.keys(body).length !== 1) return reply(400, { error: "invalid_request" });
      if (typeof userId !== "string" || !UUID.test(userId)) return reply(401, { error: "sign_in_required" });
      try {
        await deleteR2Objects({
          config: r2,
          keys: [`profile-photos/${userId.toLowerCase()}/avatar.webp`],
          request,
          now,
        });
        return reply(200, { ok: true });
      } catch {
        return reply(503, { error: "storage_unavailable" });
      }
    }

    // Individual Profile Photo Upload / Download (scoped strictly to authenticated userId)
    if (body.action === "profile_photo_upload" || body.action === "profile_photo_download") {
      if (typeof userId !== "string" || !UUID.test(userId)) {
        return reply(401, { error: "sign_in_required" });
      }
      try {
        const key = `profile-photos/${userId.toLowerCase()}/avatar.webp`;
        const isUpload = body.action === "profile_photo_upload";
        const url = await presignR2({
          config: r2,
          method: isUpload ? "PUT" : "GET",
          key,
          expiresSeconds: 60,
          contentType: isUpload ? "image/webp" : null,
          now,
        });
        return reply(200, {
          url,
          method: isUpload ? "PUT" : "GET",
          key,
          expires_in: 60,
          content_type: "image/webp",
        });
      } catch {
        return reply(503, { error: "storage_unavailable" });
      }
    }

    return reply(400, { error: "unsupported_action" });
  };
}
