import assert from "node:assert/strict";
import test from "node:test";
import { createSessionHandler, makeSetup, parseSession, readJson } from "./core.mjs";

const android = {
  mode: "reminder", owner: "12345678-90ab-cdef-1234-567890abcdef",
  timezone: "Asia/Kolkata", current_datetime: "2026-12-12T08:35:00+05:30",
  locale: "hi-IN", thinking_level: "MINIMAL", protocol: "structured-v2",
  announcement_version: "native-v1", calendar_version: "relative-v1", clock_format: "12h",
};

function prompt(body, instant) {
  const session = parseSession(body, new Date(instant), true);
  const { model, setup } = makeSetup(session);
  assert.equal(model, "gemini-4-live");
  return setup.systemInstruction.parts[0].text;
}

test("Android Speak uses current local midnight and noon, ignoring stale device date", () => {
  const midnight = prompt(android, "2026-12-31T18:30:00Z");
  assert.match(midnight, /Friday.*2027-01-01.*12:00:00 AM.*\+05:30/);
  assert.match(midnight, /next_occurrence/);
  assert.match(midnight, /hi-IN/);
  assert.match(prompt(android, "2027-01-01T06:30:00Z"), /12:00:00 PM/);
});

test("Committed mutations receive a short confirmation without a follow-up; clarification stays open", () => {
  const text = prompt(android, "2027-01-01T08:30:00Z");
  assert.match(text, /After a committed mutation receipt, speak one short natural confirmation, without asking whether the user needs anything else/);
  assert.match(text, /Keep the session open for clarification, task listings and family lookups/);
  assert.match(text, /Never ask for an on-screen confirmation unless the app has actually requested one/);
  assert.match(text, /explicitly says goodbye or asks to stop, call end_session/);
  assert.doesNotMatch(text, /briefly ask if the user needs anything else/);
});

test("Speak prompts retain the target offset through daylight saving changes", () => {
  const phone = { ...android, timezone: "America/New_York", locale: "es", clock_format: "24h" };
  assert.match(prompt(phone, "2027-03-14T06:59:59Z"), /01:59:59.*-05:00/);
  assert.match(prompt(phone, "2027-03-14T07:00:00Z"), /03:00:00.*-04:00/);
});

test("Baseline V2 clients still receive the timezone and an unambiguous calendar date", () => {
  const { clock_format, calendar_version, ...baseline } = android;
  const text = prompt(baseline, "2027-01-01T08:30:00Z");
  assert.match(text, /Asia\/Kolkata.*2027-01-01.*14:00:00/);
  assert.doesNotMatch(text, /next_occurrence/);
});

test("Verified family-enabled Speak setup builds valid array schemas without throwing", () => {
  const session = parseSession(android, new Date("2027-01-01T08:30:00Z"), true);
  const { setup } = makeSetup({ ...session, familyEnabled: true, guest: false });
  const decls = setup.tools[0].functionDeclarations;
  const assign = decls.find((d) => d.name === "assign_family_reminder");
  assert.ok(assign);
  for (const field of ["additional_recipients", "notify_recipients"]) {
    const schema = assign.parameters.properties[field];
    assert.equal(schema.type, "ARRAY");
    assert.equal(schema.items.type, "STRING");
    assert.equal(schema.minItems, 1);
    assert.equal(schema.maxItems, 19);
    assert.ok(!assign.parameters.required.includes(field));
  }
  assert.ok(decls.some((d) => d.name === "create_tasks"));
});

test("Guest Speak keeps family tools unavailable", () => {
  const session = parseSession(android, new Date("2027-01-01T08:30:00Z"));
  const { setup } = makeSetup({ ...session, familyEnabled: false, guest: true });
  const tools = setup.tools[0].functionDeclarations;
  assert.ok(tools.some((tool) => tool.name === "create_tasks"));
  assert.ok(!tools.some((tool) => tool.name === "assign_family_reminder" || tool.name === "get_family_members"));
});

test("Fresh anonymous guest with minor Auth clock skew gets an ephemeral token", async () => {
  const clockNow = Date.parse("2027-01-01T08:30:00.000Z");
  const authCreatedAt = new Date(clockNow + 500).toISOString();
  const handler = createSessionHandler({
    env: (k) => (k === "GEMINI_API_KEY" ? "test-key" : undefined),
    clock: () => new Date(clockNow),
    enabled: async () => true,
    access: {
      async verifyAccount(_req, { allowAnonymousSpeak, onAnonymous }) {
        assert.equal(allowAnonymousSpeak, true);
        onAnonymous(authCreatedAt);
        return android.owner;
      },
    },
    quota: { begin: async () => true, settle: async () => true },
    request: async () => Response.json({ name: "auth_tokens/test-guest-token" }),
  });
  const res = await handler(new Request("https://example.invalid/functions/v1/pingmee-gemini-live-v2", {
    method: "POST",
    headers: { "content-type": "application/json" },
    body: JSON.stringify(android),
  }));
  assert.equal(res.status, 200);
  const data = await res.json();
  assert.equal(data.token, "auth_tokens/test-guest-token");
});

for (const [name, body, expected] of [
  ["a legacy field", { mode: "reminder", voiceStyle: "Male" }, "unknown_field"],
  ["a missing protocol", { mode: "reminder", style: "Male" }, "invalid_protocol"],
]) {
  test(`Speak V2 rejects ${name} before quota or token mint`, async () => {
    let downstream = 0;
    const unused = async () => { downstream++; throw new Error("Unexpected downstream call"); };
    const handler = createSessionHandler({
      env: () => "test-only",
      access: { async verifyAccount(_request, { onVerified }) { onVerified(); return android.owner; } },
      quota: { begin: unused, settle: unused },
      enabled: unused,
      request: unused,
    });
    const response = await handler(new Request("https://example.invalid/functions/v1/pingmee-gemini-live-v2", {
      method: "POST",
      headers: { "content-type": "application/json" },
      body: JSON.stringify(body),
    }));
    assert.equal(response.status, 400);
    assert.deepEqual(await response.json(), { error: expected });
    assert.equal(downstream, 0);
  });
}

test("readJson surfaces body_timeout without releaseLock masking it as 503", async () => {
  const stalled = new ReadableStream({ start() {} });
  const msg = { headers: new Headers(), body: stalled };
  await assert.rejects(
    readJson(msg, 1024, 30, 400),
    (err) => err?.status === 400 && err?.message === "body_timeout",
  );
});
