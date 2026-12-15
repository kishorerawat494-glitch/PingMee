import { webcrypto } from "node:crypto";
if (!globalThis.crypto) globalThis.crypto = webcrypto;
import assert from "node:assert/strict";
import test from "node:test";
import { createMediaHandler } from "./core.mjs";

const ENV = {
  SUPABASE_URL: "https://example.supabase.co",
  SUPABASE_ANON_KEY: "sb_publishable_test_key",
  R2_ACCOUNT_ID: "0123456789abcdef0123456789abcdef",
  R2_ACCESS_KEY_ID: "test-access-key",
  R2_SECRET_ACCESS_KEY: "test-secret-key-at-least-32-chars-long",
  R2_BUCKET: "pingmee-media",
};
const env = (k) => ENV[k];
const GROUP_ID = "12345678-1234-4123-8123-123456789abc";
const USER_ID = "aaaaaaaa-bbbb-4ccc-8ddd-eeeeeeeeeeee";
const fakeAccess = { verifyAccount: async () => USER_ID };

function makeReq(body) {
  return new Request("https://example.supabase.co/functions/v1/pingmee-media-url", {
    method: "POST",
    headers: { "content-type": "application/json", authorization: "Bearer a.b.c" },
    body: JSON.stringify(body),
  });
}

test("owner can get presigned R2 PUT URL for family cover", async () => {
  const handler = createMediaHandler({
    env,
    access: fakeAccess,
    clock: () => new Date("2026-12-14T08:00:00Z"),
    request: async () => Response.json([{ id: GROUP_ID, owner: true }]),
  });
  const res = await handler(makeReq({ action: "family_cover_upload", group_id: GROUP_ID }));
  assert.equal(res.status, 200);
  const data = await res.json();
  assert.equal(data.method, "PUT");
  assert.equal(data.key, `family-covers/${GROUP_ID}/cover.webp`);
  assert.match(data.url, /^https:\/\/0123456789abcdef0123456789abcdef\.r2\.cloudflarestorage\.com\/pingmee-media\/family-covers\//);
  assert.match(data.url, /X-Amz-Signature=[0-9a-f]{64}$/);
});

test("non-owner member cannot upload family cover, but can download", async () => {
  const handler = createMediaHandler({
    env,
    access: fakeAccess,
    request: async () => Response.json([{ id: GROUP_ID, owner: false }]),
  });
  const up = await handler(makeReq({ action: "family_cover_upload", group_id: GROUP_ID }));
  assert.equal(up.status, 403);
  const dl = await handler(makeReq({ action: "family_cover_download", group_id: GROUP_ID }));
  assert.equal(dl.status, 200);
  const data = await dl.json();
  assert.equal(data.method, "GET");
});

test("task_icons returns unchanged when revision matches, or presigned URLs when newer", async () => {
  const handler = createMediaHandler({
    env,
    access: fakeAccess,
    request: async () => Response.json({ revision: "v2", icons: ["medicine", "fitness"] }),
  });
  const same = await handler(makeReq({ action: "task_icons", known_revision: "v2" }));
  assert.equal(same.status, 200);
  assert.deepEqual(await same.json(), { revision: "v2", unchanged: true });

  const fresh = await handler(makeReq({ action: "task_icons", known_revision: "v1" }));
  assert.equal(fresh.status, 200);
  const data = await fresh.json();
  assert.equal(data.revision, "v2");
  assert.equal(data.unchanged, false);
  assert.match(data.urls.medicine, /task-icons\/v2\/medicine\.webp\?/);
  assert.match(data.urls.fitness, /task-icons\/v2\/fitness\.webp\?/);
});

test("supports all 79 current icons", async () => {
  const icons = Array.from({length:79}, (_,i)=>`icon-${i}`);
  const h = createMediaHandler({env,access:fakeAccess,request:async()=>Response.json({revision:"v1",icons})});
  const response=await h(makeReq({action:"task_icons"}));
  assert.equal(response.status,200);
  assert.equal(Object.keys((await response.json()).urls).length,79);
});
test("rejects duplicate, empty and oversized manifests", async () => {
  for (const icons of [[], ["gym","gym"],Array.from({length:257},(_,i)=>`icon-${i}`)]) {
    const h=createMediaHandler({env,access:fakeAccess,request:async()=>Response.json({revision:"v1",icons})});
    assert.equal((await h(makeReq({action:"task_icons"}))).status,503);
  }
});

test("authenticated user can get presigned R2 PUT and GET URLs for own profile photo", async () => {
  const handler = createMediaHandler({
    env,
    access: fakeAccess,
    clock: () => new Date("2026-12-14T08:00:00Z"),
  });
  const up = await handler(makeReq({ action: "profile_photo_upload" }));
  assert.equal(up.status, 200);
  const upData = await up.json();
  assert.equal(upData.method, "PUT");
  assert.equal(upData.key, `profile-photos/${USER_ID}/avatar.webp`);
  assert.match(upData.url, /^https:\/\/0123456789abcdef0123456789abcdef\.r2\.cloudflarestorage\.com\/pingmee-media\/profile-photos\//);
  assert.match(upData.url, /X-Amz-Signature=[0-9a-f]{64}$/);

  const dl = await handler(makeReq({ action: "profile_photo_download" }));
  assert.equal(dl.status, 200);
  const dlData = await dl.json();
  assert.equal(dlData.method, "GET");
  assert.equal(dlData.key, `profile-photos/${USER_ID}/avatar.webp`);
});

test("unauthenticated request cannot get profile photo URL", async () => {
  const handler = createMediaHandler({
    env,
    access: { verifyAccount: async () => null },
  });
  const res = await handler(makeReq({ action: "profile_photo_upload" }));
  assert.equal(res.status, 401);
});

test("profile photo deletion uses only the verified account's R2 key", async () => {
  const calls = [];
  const handler = createMediaHandler({ env, access: fakeAccess, request: async (url, init) => {
    calls.push([new URL(url).pathname, init.method, init.redirect]);
    return new Response(null, { status: 204 });
  } });
  const response = await handler(makeReq({ action: "profile_photo_delete" }));
  assert.deepEqual(await response.json(), { ok: true });
  assert.equal(response.status, 200);
  assert.deepEqual(calls, [[`/pingmee-media/profile-photos/${USER_ID}/avatar.webp`, "DELETE", "error"]]);
});

test("profile photo deletion rejects a supplied target and does not touch storage", async () => {
  const handler = createMediaHandler({ env, access: fakeAccess, request: async () => assert.fail("unexpected R2 request") });
  assert.equal((await handler(makeReq({ action: "profile_photo_delete", user_id: GROUP_ID }))).status, 400);
  const signedOut = createMediaHandler({ env, access: { verifyAccount: async () => null }, request: async () => assert.fail("unexpected R2 request") });
  assert.equal((await signedOut(makeReq({ action: "profile_photo_delete" }))).status, 401);
});

test("profile photo deletion is idempotent but does not confirm R2 failures", async () => {
  for (const [r2Status, expected] of [[404, 200], [403, 503], [500, 503]]) {
    const handler = createMediaHandler({ env, access: fakeAccess, request: async () => new Response(null, { status: r2Status }) });
    const response = await handler(makeReq({ action: "profile_photo_delete" }));
    assert.equal(response.status, expected);
    if (expected === 200) assert.deepEqual(await response.json(), { ok: true });
  }
});
