import assert from "node:assert/strict";
import { generateKeyPairSync } from "node:crypto";
import test from "node:test";
import { makeHandler } from "./index.ts";

const { privateKey } = generateKeyPairSync("rsa", { modulusLength: 2048 });
const serviceAccount = JSON.stringify({
  type: "service_account",
  project_id: "pingmee-d2876",
  client_email: "fcm-worker@pingmee-d2876.iam.gserviceaccount.com",
  private_key: privateKey.export({ type: "pkcs8", format: "pem" }).toString(),
});

const SUPABASE_URL = "https://project.example.invalid";
const WORKER_SECRET = "w".repeat(32);
const EVENT_ID = "11111111-1111-4111-8111-111111111111";
const LEASE_ID = "22222222-2222-4222-8222-222222222222";
const TOKEN_A = "fcm_token_device_alpha_0123456789";
const TOKEN_B = "fcm_token_device_bravo_0123456789";
const TICKET = "a".repeat(64);
const FUTURE_ISO = () => new Date(Date.now() + 600_000).toISOString();

function makeEnv(overrides = {}) {
  const values = {
    PINGMEE_FCM_WORKER_SECRET: WORKER_SECRET,
    PINGMEE_ALLOW_MANUAL_PUSH: "true",
    FCM_SERVICE_ACCOUNT_JSON: serviceAccount,
    SUPABASE_URL,
    SUPABASE_SERVICE_ROLE_KEY: "service-role-fixture",
    ...overrides,
  };
  return (name) => values[name];
}

function makeFixture({
  envOverrides = {},
  ticketMode = "dispatch",
  events = [],
  authorize = () => true,
  recordDevice = () => true,
  recordResult = () => true,
  fcmReply = () => new Response(JSON.stringify({ name: "projects/pingmee-d2876/messages/1" }), { status: 200 }),
} = {}) {
  const rpcs = [];
  const fcmCalls = [];
  let oauthCalls = 0;

  const request = async (url, init) => {
    if (url === "https://oauth2.googleapis.com/token") {
      oauthCalls++;
      return Response.json({ access_token: "ya29.fixture-access-token" });
    }
    if (url === "https://fcm.googleapis.com/v1/projects/pingmee-d2876/messages:send") {
      const payload = JSON.parse(init.body);
      fcmCalls.push({ headers: init.headers, payload });
      return fcmReply(payload.message.token, fcmCalls.length);
    }
    if (url.startsWith(SUPABASE_URL + "/rest/v1/rpc/")) {
      const name = url.slice((SUPABASE_URL + "/rest/v1/rpc/").length);
      const args = JSON.parse(init.body);
      rpcs.push({ name, args });
      if (name === "pingmee_redeem_push_ticket") return Response.json(ticketMode);
      if (name === "pingmee_claim_assignment_push_v2") return Response.json(events);
      if (name === "pingmee_authorize_family_push_device_ws02") return Response.json(authorize(args.p_token));
      if (name === "pingmee_record_family_push_device_result_ws02") return Response.json(recordDevice(args));
      if (name === "pingmee_record_family_push_result") return Response.json(recordResult(args));
    }
    throw new Error("Unexpected request: " + url);
  };

  const handler = makeHandler(makeEnv(envOverrides), request);
  const post = (headers = { "x-pingmee-worker-secret": WORKER_SECRET }, method = "POST") =>
    handler(new Request("https://edge.example.invalid/functions/v1/pingmee-family-push", { method, headers }));

  return { post, rpcs, fcmCalls, get oauthCalls() { return oauthCalls; } };
}

test("rejects unauthorized methods, bad/conflicting auth headers, and missing config; probe skips queue", async () => {
  const f = makeFixture();
  assert.equal((await f.post({}, "GET")).status, 405);
  assert.equal((await f.post({ "x-pingmee-worker-secret": "wrong" })).status, 401);
  assert.equal((await f.post({ "x-pingmee-scheduler-ticket": "not-hex" })).status, 401);
  assert.equal(
    (await f.post({ "x-pingmee-scheduler-ticket": TICKET, "x-pingmee-worker-secret": WORKER_SECRET })).status,
    401,
  );

  const missingCreds = makeFixture({ envOverrides: { FCM_SERVICE_ACCOUNT_JSON: "" } });
  assert.equal((await missingCreds.post()).status, 503);

  const probe = makeFixture({ ticketMode: "probe" });
  const probeRes = await probe.post({ "x-pingmee-scheduler-ticket": TICKET });
  assert.equal(probeRes.status, 200);
  assert.deepEqual(await probeRes.json(), { firebase_oauth: "verified", notification_sent: false });
  assert.equal(probe.oauthCalls, 1);
  assert.deepEqual(probe.fcmCalls, []);
  assert.deepEqual(probe.rpcs.map((r) => r.name), ["pingmee_redeem_push_ticket"]);
});

test("deduplicates duplicate tokens and enforces lock-screen privacy with generic data-only FCM payload", async () => {
  const event = {
    event_id: EVENT_ID,
    lease_id: LEASE_ID,
    expires_at: FUTURE_ISO(),
    receipt_version: 2,
    already_accepted: false,
    tokens: [TOKEN_A, TOKEN_A, TOKEN_B],
  };
  const f = makeFixture({ events: [event] });
  const res = await f.post();
  assert.equal(res.status, 200);
  assert.deepEqual(await res.json(), { processed: 1, outcome: "fcm_accepted" });
  assert.equal(f.fcmCalls.length, 2);
  for (const call of f.fcmCalls) {
    assert.deepEqual(call.payload.message.data, { type: "family_sync" });
    assert.equal(call.payload.message.notification, undefined);
    assert.equal(call.payload.message.android.collapse_key, "family_sync");
    assert.equal(call.payload.message.android.priority, "NORMAL");
    assert.match(call.payload.message.android.ttl, /^\d+s$/);
  }
  const deviceResults = f.rpcs.filter((r) => r.name === "pingmee_record_family_push_device_result_ws02");
  assert.equal(deviceResults.length, 2);
  assert.ok(deviceResults.every((r) => r.args.p_outcome === "accepted"));
  assert.deepEqual(
    f.rpcs.find((r) => r.name === "pingmee_record_family_push_result")?.args,
    { p_event: EVENT_ID, p_lease: LEASE_ID, p_outcome: "fcm_accepted" },
  );
});

test("marks only confirmed 404 UNREGISTERED tokens invalid; transient failures trigger retry without deletion", async () => {
  const unregistered = () =>
    Response.json(
      {
        error: {
          code: 404,
          details: [{ "@type": "type.googleapis.com/google.firebase.fcm.v1.FcmError", errorCode: "UNREGISTERED" }],
        },
      },
      { status: 404 },
    );
  const fInvalid = makeFixture({
    events: [{
      event_id: EVENT_ID,
      lease_id: LEASE_ID,
      expires_at: FUTURE_ISO(),
      receipt_version: 2,
      already_accepted: false,
      tokens: [TOKEN_A],
    }],
    fcmReply: unregistered,
  });
  const resInvalid = await fInvalid.post();
  assert.equal(resInvalid.status, 200);
  assert.deepEqual(await resInvalid.json(), { processed: 1, outcome: "failed" });
  assert.deepEqual(
    fInvalid.rpcs.find((r) => r.name === "pingmee_record_family_push_device_result_ws02")?.args,
    { p_event: EVENT_ID, p_lease: LEASE_ID, p_token: TOKEN_A, p_outcome: "invalid" },
  );

  // 403 SENDER_ID_MISMATCH and 400 INVALID_ARGUMENT (registration token) also mark token invalid.
  for (const [status, errorCode, message] of [
    [403, "SENDER_ID_MISMATCH", "SenderId mismatch"],
    [400, "INVALID_ARGUMENT", "The registration token is not a valid FCM registration token"],
  ]) {
    const fBad = makeFixture({
      events: [{
        event_id: EVENT_ID,
        lease_id: LEASE_ID,
        expires_at: FUTURE_ISO(),
        receipt_version: 2,
        already_accepted: false,
        tokens: [TOKEN_A],
      }],
      fcmReply: () => Response.json(
        {
          error: {
            code: status,
            message,
            details: [{ "@type": "type.googleapis.com/google.firebase.fcm.v1.FcmError", errorCode }],
          },
        },
        { status },
      ),
    });
    const resBad = await fBad.post();
    assert.equal(resBad.status, 200);
    assert.deepEqual(await resBad.json(), { processed: 1, outcome: "failed" });
    assert.deepEqual(
      fBad.rpcs.find((r) => r.name === "pingmee_record_family_push_device_result_ws02")?.args,
      { p_event: EVENT_ID, p_lease: LEASE_ID, p_token: TOKEN_A, p_outcome: "invalid" },
    );
  }

  // Generic 404 without UNREGISTERED, unrelated 400 INVALID_ARGUMENT, or 503 must retry without invalidating token.
  for (const [status, payload] of [
    [404, { error: { code: 404 } }],
    [400, { error: { code: 400, message: "Invalid JSON payload", details: [{ "@type": "type.googleapis.com/google.firebase.fcm.v1.FcmError", errorCode: "INVALID_ARGUMENT" }] } }],
    [503, { error: { code: 503 } }],
  ]) {
    const fRetry = makeFixture({
      events: [{
        event_id: EVENT_ID,
        lease_id: LEASE_ID,
        expires_at: FUTURE_ISO(),
        receipt_version: 2,
        already_accepted: false,
        tokens: [TOKEN_A],
      }],
      fcmReply: () => Response.json(payload, { status }),
    });
    const resRetry = await fRetry.post();
    assert.equal(resRetry.status, 200);
    assert.deepEqual(await resRetry.json(), { processed: 1, outcome: "retry" });
    assert.equal(
      fRetry.rpcs.some((r) => r.name === "pingmee_record_family_push_device_result_ws02"),
      false,
    );
  }
});

test("skips FCM and forces retry when membership/device authorization is revoked mid-dispatch", async () => {
  const f = makeFixture({
    events: [{
      event_id: EVENT_ID,
      lease_id: LEASE_ID,
      expires_at: FUTURE_ISO(),
      receipt_version: 2,
      already_accepted: false,
      tokens: [TOKEN_A, TOKEN_B],
    }],
    authorize: (token) => token === TOKEN_B,
  });
  const res = await f.post();
  assert.equal(res.status, 200);
  assert.deepEqual(await res.json(), { processed: 1, outcome: "retry" });
  assert.deepEqual(f.fcmCalls.map((c) => c.payload.message.token), [TOKEN_B]);
  assert.deepEqual(
    f.rpcs.find((r) => r.name === "pingmee_record_family_push_result")?.args,
    { p_event: EVENT_ID, p_lease: LEASE_ID, p_outcome: "retry" },
  );
});

test("skips expired push events, rejects malformed queue payloads, and returns 409 on unrecorded lease", async () => {
  const expired = makeFixture({
    events: [{
      event_id: EVENT_ID,
      lease_id: LEASE_ID,
      expires_at: new Date(Date.now() - 5_000).toISOString(),
      receipt_version: 2,
      already_accepted: false,
      tokens: [TOKEN_A],
    }],
  });
  const expiredRes = await expired.post();
  assert.equal(expiredRes.status, 200);
  assert.deepEqual(await expiredRes.json(), { processed: 1, outcome: "failed" });
  assert.deepEqual(expired.fcmCalls, []);

  const malformed = makeFixture({
    events: [{
      event_id: EVENT_ID,
      lease_id: LEASE_ID,
      expires_at: FUTURE_ISO(),
      receipt_version: 1,
      already_accepted: false,
      tokens: [TOKEN_A],
    }],
  });
  assert.equal((await malformed.post()).status, 503);

  const leaseConflict = makeFixture({
    events: [{
      event_id: EVENT_ID,
      lease_id: LEASE_ID,
      expires_at: FUTURE_ISO(),
      receipt_version: 2,
      already_accepted: false,
      tokens: [TOKEN_A],
    }],
    recordResult: () => false,
  });
  assert.equal((await leaseConflict.post()).status, 409);
});
