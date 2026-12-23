import { accountAccess, serviceHeaders, serviceKey } from "../_shared/account-access.mjs";
import { readJson } from "../pingmee-gemini-live-v2/core.mjs";
import { deleteR2Objects, fetchR2Json, presignR2, readR2Config } from "../_shared/r2.mjs";

const UUID = /^[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}$/i;
const ICON_KEY = /^[a-z0-9][a-z0-9_-]{0,47}$/;
const REVISION = /^[A-Za-z0-9._-]{1,64}$/;
const MAX_COVER = 256 * 1024;

// Validate the bounded WebP container and image chunk before replacing the live key.
function coverBytes(encoded) {
  if (typeof encoded !== "string" || encoded.length > 4 * Math.ceil(MAX_COVER / 3)) return null;
  let raw;
  try { raw = atob(encoded.replaceAll("-", "+").replaceAll("_", "/")); } catch { return null; }
  if (raw.length < 25 || raw.length > MAX_COVER || raw.slice(0, 4) !== "RIFF" ||
      raw.slice(8, 12) !== "WEBP") return null;
  const bytes = Uint8Array.from(raw, c => c.charCodeAt(0));
  const view = new DataView(bytes.buffer);
  if (view.getUint32(4, true) !== bytes.length - 8) return null;
  let offset = 12, image = false;
  while (offset + 8 <= bytes.length) {
    const type = raw.slice(offset, offset + 4);
    const size = view.getUint32(offset + 4, true);
    offset += 8;
    if (offset + size > bytes.length) return null;
    if (type === "VP8 " || type === "VP8L") {
      if (image) return null;
      image = type === "VP8L" ? size > 5 && bytes[offset] === 0x2f :
        size > 10 && raw.slice(offset + 3, offset + 6) === "\x9d\x01\x2a";
      if (!image) return null;
    }
    offset += size + (size & 1);
  }
  return image && offset === bytes.length ? bytes : null;
}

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

    let userId;
    try {
      userId = await access.verifyAccount(req);
    } catch {
      return reply(503, { error: "auth_unavailable" });
    }
    if (!userId) return reply(401, { error: "sign_in_required" });

    const upload = new URL(req.url).searchParams.get("upload");
    const isMediaUploadQuery = upload === "family_cover" || upload === "profile_photo";
    const body = await readJson(req, 4 * Math.ceil(MAX_COVER / 3) + 512, 4000, 400).catch(() => null);
    if (
      !isPlainObject(body) ||
      typeof body.action !== "string" ||
      (upload === "family_cover" && body.action !== "family_cover_upload") ||
      (upload === "profile_photo" && body.action !== "profile_photo_upload") ||
      (upload !== null && !isMediaUploadQuery)
    ) {
      return reply(400, { error: "invalid_request" });
    }

    const now = clock();

    async function mediaWrite(group, action, bytes = null) {
      const service = serviceKey(env);
      if (!service || typeof userId !== "string" || !UUID.test(userId)) throw Error("Media unavailable");
      const response = await request(`${base}/rest/v1/rpc/pingmee_r2_media_write`, {
        method: "POST", redirect: "error", signal: AbortSignal.timeout(5000),
        headers: serviceHeaders(service, { "Content-Type": "application/json" }),
        body: JSON.stringify({ p_actor: userId, p_group: group, p_action: action, p_bytes: bytes }),
      });
      if (!response.ok) {
        void response.body?.cancel().catch(() => {});
        throw Object.assign(Error("Media write failed"), { status: response.status });
      }
      if (await response.json() !== true) throw Error("Media write not confirmed");
    }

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

        const id = groupId.toLowerCase();
        const key = `family-covers/${id}/cover.webp`;
        if (body.action === "family_cover_delete") {
          await mediaWrite(id, "begin");
          await deleteR2Objects({ config: r2, keys: [key], request, now, strict: true });
          await mediaWrite(id, "clear_cover");
          return reply(200, { ok: true, key });
        }
        if (body.action === "family_cover_upload") {
          const hadCanonicalCover = match.cover_path === key;
          const bytes = coverBytes(body.webp_base64);
          if (!bytes) return reply(400, { error: "invalid_cover_webp" });
          await mediaWrite(id, "begin");
          const put = await presignR2({ config: r2, method: "PUT", key, contentType: "image/webp", now });
          const result = await request(put, {
            method: "PUT", redirect: "error", signal: AbortSignal.timeout(6000),
            headers: { "Content-Type": "image/webp" }, body: bytes,
          });
          void result.body?.cancel().catch(() => {});
          if (!result.ok) throw Error("Cover upload failed");
          try {
            try {
              await mediaWrite(id, "set_cover", bytes.length);
            } catch (error) {
              const transient = error instanceof TypeError || error?.name === "TimeoutError" ||
                error?.status === 408 || error?.status === 429 || error?.status >= 500;
              if (!transient) throw error;
              await new Promise(resolve => setTimeout(resolve, 120));
              await mediaWrite(id, "set_cover", bytes.length);
            }
          } catch {
            // The fixed key might already be the published cover. Never delete a replacement.
            if (!hadCanonicalCover) {
              await deleteR2Objects({ config: r2, keys: [key], request, now }).catch(() => {});
            }
            return reply(503, { error: "storage_unavailable" });
          }
          return reply(200, { ok: true, key });
        }
        const legacy = match.cover_path === `${id}/cover.webp`;
        if (!legacy && match.cover_path !== key) return reply(404, { error: "cover_not_found" });
        const url = await presignR2({
          config: r2,
          method: "GET",
          key,
          expiresSeconds: 60,
          now,
        });
        return reply(200, {
          url,
          method: "GET",
          legacy,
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
        await mediaWrite(null, "begin");
        await deleteR2Objects({
          config: r2,
          strict: true,
          keys: [`profile-photos/${userId.toLowerCase()}/avatar.webp`],
          request,
          now,
        });
        return reply(200, { ok: true });
      } catch {
        return reply(503, { error: "storage_unavailable" });
      }
    }

    // Individual Profile Photo Upload (server-validated WebP) / Download (presigned GET)
    if (body.action === "profile_photo_upload") {
      if (typeof userId !== "string" || !UUID.test(userId)) {
        return reply(401, { error: "sign_in_required" });
      }
      if (Object.keys(body).length !== 2 || typeof body.data !== "string") {
        return reply(400, { error: "invalid_request" });
      }
      const bytes = coverBytes(body.data);
      if (!bytes) return reply(400, { error: "invalid_request" });
      try {
        const key = `profile-photos/${userId.toLowerCase()}/avatar.webp`;
        await mediaWrite(null, "begin");
        const put = await presignR2({
          config: r2,
          method: "PUT",
          key,
          expiresSeconds: 60,
          contentType: "image/webp",
          now,
        });
        const result = await request(put, {
          method: "PUT",
          redirect: "error",
          signal: AbortSignal.timeout(6000),
          headers: { "Content-Type": "image/webp" },
          body: bytes,
        });
        void result.body?.cancel().catch(() => {});
        if (!result.ok) throw Error("Profile photo upload failed");
        return reply(200, {
          key,
          bytes: bytes.length,
          content_type: "image/webp",
        });
      } catch {
        return reply(503, { error: "storage_unavailable" });
      }
    }

    if (body.action === "profile_photo_download") {
      if (typeof userId !== "string" || !UUID.test(userId)) {
        return reply(401, { error: "sign_in_required" });
      }
      try {
        const key = `profile-photos/${userId.toLowerCase()}/avatar.webp`;
        const url = await presignR2({
          config: r2,
          method: "GET",
          key,
          expiresSeconds: 60,
          contentType: null,
          now,
        });
        return reply(200, {
          url,
          method: "GET",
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
