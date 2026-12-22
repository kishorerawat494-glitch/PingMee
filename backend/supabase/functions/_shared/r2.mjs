const enc = new TextEncoder();

function hex(buf) {
  return [...new Uint8Array(buf)].map((b) => b.toString(16).padStart(2, "0")).join("");
}

async function sha256Hex(data) {
  const bytes = typeof data === "string" ? enc.encode(data) : data;
  return hex(await crypto.subtle.digest("SHA-256", bytes));
}

async function hmac(key, data) {
  const rawKey = typeof key === "string" ? enc.encode(key) : key;
  const cryptoKey = await crypto.subtle.importKey(
    "raw",
    rawKey,
    { name: "HMAC", hash: "SHA-256" },
    false,
    ["sign"],
  );
  return new Uint8Array(await crypto.subtle.sign("HMAC", cryptoKey, enc.encode(data)));
}

function rfc3986(str) {
  return encodeURIComponent(str).replace(/[!'()*]/g, (c) => "%" + c.charCodeAt(0).toString(16).toUpperCase());
}

function encodePath(key) {
  return key.split("/").map(rfc3986).join("/");
}

function formatAmzDate(now) {
  const iso = now.toISOString().replace(/[:-]|\.\d{3}/g, "");
  return { amzDate: iso, dateStamp: iso.slice(0, 8) };
}

export function readR2Config(env) {
  const accountId = (env("R2_ACCOUNT_ID") || "").trim();
  const accessKeyId = (env("R2_ACCESS_KEY_ID") || "").trim();
  const secretAccessKey = (env("R2_SECRET_ACCESS_KEY") || "").trim();
  const bucket = (env("R2_BUCKET") || "").trim();
  if (!accountId || !accessKeyId || !secretAccessKey || !bucket) return null;
  if (!/^[a-f0-9]{16,64}$/i.test(accountId) || !/^[a-z0-9][a-z0-9-]{1,61}[a-z0-9]$/.test(bucket)) {
    throw new Error("Invalid R2 configuration");
  }
  return {
    accountId,
    accessKeyId,
    secretAccessKey,
    bucket,
    host: `${accountId}.r2.cloudflarestorage.com`,
  };
}

async function signingKey(secretAccessKey, dateStamp) {
  const kDate = await hmac("AWS4" + secretAccessKey, dateStamp);
  const kRegion = await hmac(kDate, "auto");
  const kService = await hmac(kRegion, "s3");
  return hmac(kService, "aws4_request");
}

/** Generate a short-lived Cloudflare R2 presigned URL (GET or PUT). */
export async function presignR2({ config, method, key, expiresSeconds = 60, contentType = null, now = new Date() }) {
  const verb = method.toUpperCase();
  if (verb !== "GET" && verb !== "PUT" && verb !== "DELETE") throw new Error("Unsupported R2 method");
  if (!key || key.startsWith("/") || key.includes("..")) throw new Error("Invalid R2 key");

  const { amzDate, dateStamp } = formatAmzDate(now);
  const credentialScope = `${dateStamp}/auto/s3/aws4_request`;
  const canonicalUri = `/${rfc3986(config.bucket)}/${encodePath(key)}`;

  const signedHeadersList = contentType ? ["content-type", "host"] : ["host"];
  const signedHeaders = signedHeadersList.join(";");

  const queryParams = new Map([
    ["X-Amz-Algorithm", "AWS4-HMAC-SHA256"],
    ["X-Amz-Credential", `${config.accessKeyId}/${credentialScope}`],
    ["X-Amz-Date", amzDate],
    ["X-Amz-Expires", String(Math.max(10, Math.min(300, Math.floor(expiresSeconds))))],
    ["X-Amz-SignedHeaders", signedHeaders],
  ]);

  const canonicalQuery = [...queryParams.entries()]
    .sort(([a], [b]) => (a < b ? -1 : a > b ? 1 : 0))
    .map(([k, v]) => `${rfc3986(k)}=${rfc3986(v)}`)
    .join("&");

  const canonicalHeaders = contentType
    ? `content-type:${contentType.trim()}\nhost:${config.host}\n`
    : `host:${config.host}\n`;

  const canonicalRequest = [
    verb,
    canonicalUri,
    canonicalQuery,
    canonicalHeaders,
    signedHeaders,
    "UNSIGNED-PAYLOAD",
  ].join("\n");

  const stringToSign = [
    "AWS4-HMAC-SHA256",
    amzDate,
    credentialScope,
    await sha256Hex(canonicalRequest),
  ].join("\n");

  const kSigning = await signingKey(config.secretAccessKey, dateStamp);
  const signature = hex(await hmac(kSigning, stringToSign));

  return `https://${config.host}${canonicalUri}?${canonicalQuery}&X-Amz-Signature=${signature}`;
}

/** Fetch a small JSON manifest directly from private R2 using a presigned GET URL. */
export async function fetchR2Json({ config, key, request = fetch, now = new Date(), maxBytes = 65536 }) {
  const url = await presignR2({ config, method: "GET", key, expiresSeconds: 30, now });
  const res = await request(url, {
    method: "GET",
    redirect: "error",
    signal: AbortSignal.timeout(6000),
    headers: { Accept: "application/json" },
  });
  if (res.status === 404) {
    void res.body?.cancel().catch(() => {});
    return null;
  }
  if (!res.ok) {
    void res.body?.cancel().catch(() => {});
    throw new Error(`R2 GET failed (${res.status})`);
  }
  const text = await res.text();
  if (text.length > maxBytes) throw new Error("R2 JSON exceeds size limit");
  return JSON.parse(text);
}

/** Delete one or more keys from Cloudflare R2 (404 treated as already deleted). */
export async function deleteR2Objects({ config, keys, request = fetch, now = new Date(), strict = false }) {
  for (const key of keys) {
    const url = await presignR2({ config, method: "DELETE", key, expiresSeconds: 30, now });
    const res = await request(url, {
      method: "DELETE",
      redirect: "error",
      signal: AbortSignal.timeout(6000),
    });
    // An unknown bucket or endpoint must never authorize permanent account deletion.
    if (strict && res.status === 404) {
      if (!/<Code>\s*NoSuchKey\s*<\/Code>/.test(await res.text())) throw Error("R2 absence unconfirmed");
      continue;
    }
    void res.body?.cancel().catch(() => {});
    if (!res.ok && res.status !== 404) {
      throw new Error(`R2 DELETE failed for ${key} (${res.status})`);
    }
  }
}

/** Map legacy Supabase bucket+path records into R2 object keys for purge compatibility. */
export function toR2Key(bucket, path) {
  const clean = String(path || "").replace(/^\/+/, "");
  if (!clean || clean.includes("..")) throw new Error("Invalid media path");
  if (bucket === "pingmee-family-photos") return `family-covers/${clean}`;
  if (bucket === "pingmee-profile-photos") return `profile-photos/${clean}`;
  return `${bucket}/${clean}`;
}
