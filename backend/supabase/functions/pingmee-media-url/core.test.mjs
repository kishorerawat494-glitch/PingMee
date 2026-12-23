import { webcrypto } from "node:crypto";
if (!globalThis.crypto) globalThis.crypto = webcrypto;
import assert from "node:assert/strict";
import test from "node:test";
import { createMediaHandler } from "./core.mjs";

const ENV = {
  SUPABASE_URL: "https://example.supabase.co",
  SUPABASE_ANON_KEY: "sb_publishable_test_key",
  SUPABASE_SERVICE_ROLE_KEY: "fixture-only",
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

test("owner cover goes to R2 before metadata, without exposing a writable URL", async () => {
  const calls = [];
  const handler = createMediaHandler({
    env,
    access: fakeAccess,
    clock: () => new Date("2026-12-14T08:00:00Z"),
    request: async (url, init) => {
      if (url.endsWith("/pingmee_family_app_v2")) return Response.json([{ id: GROUP_ID, owner: true }]);
      if (url.endsWith("/pingmee_r2_media_write")) {
        const body = JSON.parse(init.body);
        assert.equal(body.p_actor, USER_ID);
        assert.equal(body.p_group, GROUP_ID);
        calls.push(body.p_action);
        return Response.json(true);
      }
      assert.equal(init.method, "PUT");
      assert.equal(init.headers["Content-Type"], "image/webp");
      assert.ok(new URL(url).pathname.endsWith(`/family-covers/${GROUP_ID}/cover.webp`));
      calls.push("put");
      return new Response(null);
    },
  });
  const upload = webp_base64 => handler(makeReq({ action: "family_cover_upload", group_id: GROUP_ID, webp_base64 }));
  assert.equal((await upload("bm90LXdlYnA=")).status, 400);
  assert.deepEqual(calls, []);
  const res = await upload("UklGRiIAAABXRUJQVlA4IBYAAAAwAQCdASoBAAEADsD+JaQAA3AAAAAA");
  assert.equal(res.status, 200);
  const data = await res.json();
  assert.deepEqual(calls, ["begin", "put", "set_cover"]);
  assert.equal(data.url, undefined);
  assert.equal(data.key, `family-covers/${GROUP_ID}/cover.webp`);
});

test("non-owner member cannot upload family cover, but can download", async () => {
  const handler = createMediaHandler({
    env,
    access: fakeAccess,
    request: async () => Response.json([{ id: GROUP_ID, owner: false, cover_path: `family-covers/${GROUP_ID}/cover.webp` }]),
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

test("authenticated user uploads validated WebP profile photo via server proxy and gets presigned GET for download", async () => {
  const calls = [];
  const webp = "UklGRiIAAABXRUJQVlA4IBYAAAAwAQCdASoBAAEADsD+JaQAA3AAAAAA";
  const handler = createMediaHandler({
    env,
    access: fakeAccess,
    request: async (url, init) => {
      if (url.endsWith("/pingmee_r2_media_write")) {
        const body = JSON.parse(init.body);
        assert.deepEqual(body, { p_actor: USER_ID, p_group: null, p_action: "begin", p_bytes: null });
        calls.push("begin");
        return Response.json(true);
      }
      assert.equal(init.method, "PUT");
      assert.equal(init.headers["Content-Type"], "image/webp");
      assert.ok(new URL(url).pathname.endsWith(`/profile-photos/${USER_ID}/avatar.webp`));
      calls.push("put");
      return new Response(null, { status: 204 });
    },
    clock: () => new Date("2026-12-14T08:00:00Z"),
  });
  assert.equal((await handler(makeReq({ action: "profile_photo_upload" }))).status, 400);
  assert.equal((await handler(makeReq({ action: "profile_photo_upload", data: "bm90LXdlYnA=" }))).status, 400);
  assert.equal((await handler(makeReq({ action: "profile_photo_upload", data: webp, extra: true }))).status, 400);
  assert.deepEqual(calls, []);

  const up = await handler(makeReq({ action: "profile_photo_upload", data: webp }));
  assert.equal(up.status, 200);
  const upData = await up.json();
  assert.deepEqual(calls, ["begin", "put"]);
  assert.equal(upData.url, undefined);
  assert.equal(upData.key, `profile-photos/${USER_ID}/avatar.webp`);
  assert.equal(upData.bytes, 42);
  assert.equal(upData.content_type, "image/webp");

  const dl = await handler(makeReq({ action: "profile_photo_download" }));
  assert.equal(dl.status, 200);
  const dlData = await dl.json();
  assert.equal(dlData.method, "GET");
  assert.equal(dlData.key, `profile-photos/${USER_ID}/avatar.webp`);
});

test("unauthenticated request cannot get profile photo URL and never buffers body", async () => {
  const handler = createMediaHandler({
    env,
    access: { verifyAccount: async () => null },
  });
  let getReaderCalled = false;
  const req = {
    method: "POST",
    url: "https://example.supabase.co/functions/v1/pingmee-media-url?upload=profile_photo",
    headers: new Headers({ "content-type": "application/json", authorization: "Bearer a.b.c" }),
    body: {
      getReader() {
        getReaderCalled = true;
        throw new Error("should not read unauthenticated body");
      },
    },
  };
  const res = await handler(req);
  assert.equal(res.status, 401);
  assert.equal(getReaderCalled, false);
});

test("profile photo deletion uses only the verified account's R2 key", async () => {
  const calls = [];
  const handler = createMediaHandler({ env, access: fakeAccess, request: async (url, init) => {
    if (url.endsWith("/pingmee_r2_media_write")) {
      assert.deepEqual(JSON.parse(init.body), { p_actor: USER_ID, p_group: null, p_action: "begin", p_bytes: null });
      calls.push("begin");
      return Response.json(true);
    }
    calls.push([new URL(url).pathname, init.method, init.redirect]);
    return new Response(null, { status: 204 });
  } });
  const response = await handler(makeReq({ action: "profile_photo_delete" }));
  assert.deepEqual(await response.json(), { ok: true });
  assert.equal(response.status, 200);
  assert.deepEqual(calls, ["begin", [`/pingmee-media/profile-photos/${USER_ID}/avatar.webp`, "DELETE", "error"]]);
});

test("profile photo deletion rejects a supplied target and does not touch storage", async () => {
  const handler = createMediaHandler({ env, access: fakeAccess, request: async () => assert.fail("unexpected R2 request") });
  assert.equal((await handler(makeReq({ action: "profile_photo_delete", user_id: GROUP_ID }))).status, 400);
  const signedOut = createMediaHandler({ env, access: { verifyAccount: async () => null }, request: async () => assert.fail("unexpected R2 request") });
  assert.equal((await signedOut(makeReq({ action: "profile_photo_delete" }))).status, 401);
});

test("profile photo deletion is idempotent but does not confirm R2 failures", async () => {
  for (const [r2Status, expected, body] of [[404, 200, "<Error><Code>NoSuchKey</Code></Error>"],
    [404, 503], [404, 503, "<Code>NoSuchBucket</Code>"], [403, 503], [500, 503]]) {
    const handler = createMediaHandler({ env, access: fakeAccess, request: async url =>
      url.endsWith("/pingmee_r2_media_write") ? Response.json(true) : new Response(body, { status: r2Status }) });
    const response = await handler(makeReq({ action: "profile_photo_delete" }));
    assert.equal(response.status, expected);
    if (expected === 200) assert.deepEqual(await response.json(), { ok: true });
  }
});

test("profile deletion stops when purge blocks the media write", async () => {
  const calls = [];
  const handler = createMediaHandler({ env, access: fakeAccess, request: async url => {
    calls.push(new URL(url).pathname);
    return new Response(null, { status: 403 });
  } });
  assert.equal((await handler(makeReq({ action: "profile_photo_delete" }))).status, 503);
  assert.deepEqual(calls, ["/rest/v1/rpc/pingmee_r2_media_write"]);
});

test("cover metadata retries once and compensates only unpublished first uploads", async () => {
  const key = `family-covers/${GROUP_ID}/cover.webp`;
  for (const [published, statuses, expected, cleanup] of [
    [false, [503, 200], 200, false], [false, [503, 503], 503, true],
    [true, [503, 503], 503, false], [false, [403], 503, true],
  ]) {
    const calls = [];
    let attempt = 0;
    const handler = createMediaHandler({ env, access: fakeAccess, request: async (url, init) => {
      if (url.endsWith("/pingmee_family_app_v2")) {
        return Response.json([{ id: GROUP_ID, owner: true, cover_path: published ? key : null }]);
      }
      if (url.endsWith("/pingmee_r2_media_write")) {
        const { p_action } = JSON.parse(init.body);
        calls.push(p_action);
        return Response.json(true, { status: p_action === "begin" ? 200 : statuses[attempt++] });
      }
      calls.push(init.method);
      assert.equal(new URL(url).pathname, "/pingmee-media/" + key);
      return new Response(null, { status: 204 });
    } });
    const res = await handler(makeReq({ action: "family_cover_upload", group_id: GROUP_ID,
      webp_base64: "UklGRiIAAABXRUJQVlA4IBYAAAAwAQCdASoBAAEADsD+JaQAA3AAAAAA" }));
    assert.equal(res.status, expected);
    assert.deepEqual(calls, ["begin", "PUT", ...statuses.map(() => "set_cover"), ...(cleanup ? ["DELETE"] : [])]);
    if (expected === 503) assert.deepEqual(await res.json(), { error: "storage_unavailable" });
  }
});

test("mediaWrite omits Authorization for sb_secret_ keys and keeps it for legacy JWT keys", async () => {
  for (const [key, expectAuth] of [["sb_secret_test_key", false], ["eyJ.legacy.jwt", true]]) {
    const seen = [];
    const handler = createMediaHandler({
      env: (k) => k === "SUPABASE_SERVICE_ROLE_KEY" ? key : ENV[k],
      access: fakeAccess,
      request: async (url, init) => {
        if (url.endsWith("/pingmee_r2_media_write")) {
          seen.push(init.headers);
          return Response.json(true);
        }
        return new Response(null, { status: 204 });
      },
    });
    assert.equal((await handler(makeReq({ action: "profile_photo_delete" }))).status, 200);
    assert.equal(seen.length, 1);
    assert.equal(seen[0].apikey, key);
    if (expectAuth) assert.equal(seen[0].authorization, `Bearer ${key}`);
    else assert.equal(seen[0].authorization, undefined);
  }
});
