import { test } from 'node:test';
import assert from 'node:assert/strict';
import { handleForm, supabaseFormRepository } from '../server/forms.mjs';
import { onRequest as contactRoute } from '../functions/api/contact.js';
import { onRequest as waitlistRoute } from '../functions/api/waitlist.js';

const origin = 'https://www.pingmeeapp.in';
const project = 'https://project.invalid';
const env = { SUPABASE_URL: project + '/', SUPABASE_SERVICE_ROLE_KEY: 'test.legacy.token' };
const contact = {
  name: ' Kavya ', email: 'Example+test@example.org', topic: 'support',
  message: " App's reminder did not ring. ", website: '', locale: 'hi-in',
};

function request(kind, data, headers = {}, method = 'POST') {
  const body = method === 'POST' ? (typeof data === 'string' ? data : JSON.stringify(data)) : undefined;
  return new Request(origin + '/api/' + kind, {
    method, body, headers: { Origin: origin, 'Content-Type': 'application/json', ...headers },
  });
}

function submit(kind, data, fetchImpl, headers = {}, method = 'POST', bindings = env) {
  return handleForm({ request: request(kind, data, headers, method), env: bindings }, kind, fetchImpl);
}

function noNetwork() { assert.fail('Request should never reach the persistence adapter'); }

test('Pages contact and waitlist routes use the expected RPCs and return only safe success', async (t) => {
  const calls = [];
  t.mock.method(globalThis, 'fetch', async (url, init) => {
    calls.push([url, init]);
    return Response.json({ created: true });
  });
  const res = await contactRoute({ request: request('contact', contact), env });
  assert.equal(res.status, 200);
  assert.equal(res.headers.get('cache-control'), 'no-store');
  assert.equal(res.headers.get('x-content-type-options'), 'nosniff');
  assert.deepEqual(await res.json(), { ok: true });
  const joined = await waitlistRoute({ request: request('waitlist', { email: contact.email }), env });
  assert.equal(joined.status, 200);
  assert.deepEqual(await joined.json(), { ok: true });
  assert.equal(calls.length, 2);
  const [url, init] = calls[0];
  assert.equal(url, project + '/rest/v1/rpc/pingmee_web_record_contact');
  assert.equal(init.method, 'POST');
  assert.equal(init.headers.apikey, env.SUPABASE_SERVICE_ROLE_KEY);
  assert.equal(init.headers.Authorization, 'Bearer ' + env.SUPABASE_SERVICE_ROLE_KEY);
  assert.equal(init.headers['Content-Type'], 'application/json');
  assert.equal(init.headers['Content-Profile'], 'public');
  assert.equal(init.redirect, 'error');
  assert.ok(init.signal instanceof AbortSignal);
  assert.deepEqual(JSON.parse(init.body), {
    p_name: 'Kavya', p_email: contact.email, p_topic: 'support',
    p_message: "App's reminder did not ring.", p_locale_code: 'hi-IN',
  });
  assert.equal(calls[1][0], project + '/rest/v1/rpc/pingmee_web_join_waitlist');
  assert.deepEqual(JSON.parse(calls[1][1].body), { p_email: contact.email.toLowerCase(), p_locale_code: null });
});

test('case-variant duplicate waitlist signup is indistinguishable from an inserted signup', async () => {
  const emailKeys = new Set();
  const mocked = async (url, { body }) => {
    assert.equal(url, project + '/rest/v1/rpc/pingmee_web_join_waitlist');
    const row = JSON.parse(body);
    assert.equal(row.p_locale_code, 'de');
    const created = !emailKeys.has(row.p_email);
    emailKeys.add(row.p_email);
    return Response.json({ created });
  };
  for (const email of ['HELLO@example.org', 'hello@example.org']) {
    const res = await submit('waitlist', { email, website: '', locale: 'de' }, mocked);
    assert.equal(res.status, 200);
    assert.deepEqual(await res.json(), { ok: true });
  }
  assert.deepEqual([...emailKeys], ['hello@example.org']);
});

test('uses opaque server secrets in apikey and never presents them as bearer JWTs', async () => {
  const serviceRoleKey = 'sb_secret_mock_only';
  const mocked = async (url, init) => {
    assert.equal(url, project + '/rest/v1/rpc/pingmee_web_join_waitlist');
    assert.equal(init.headers.apikey, serviceRoleKey);
    assert.equal(init.headers.Authorization, undefined);
    return Response.json({ created: true });
  };
  const repository = supabaseFormRepository({ supabaseUrl: project, serviceRoleKey, fetchImpl: mocked });
  await repository.joinWaitlist({ email: contact.email });
});

test('invalid fields, locale and honeypot never send a storage request', async () => {
  for (const [fields, code] of [
    [{ email: 'name@example' }, 'invalidEmail'],
    [{ email: '.name@example.org' }, 'invalidEmail'],
    [{ topic: 'spoof' }, 'invalidTopic'],
    [{ message: ' ' }, 'invalidMessage'],
    [{ message: 'x'.repeat(3001) }, 'invalidMessage'],
    [{ name: 'x'.repeat(121) }, 'invalidName'],
    [{ website: 'spam' }, 'honeypot'],
    [{ locale: 'hi_<script>' }, 'invalidLocale'],
    [{ locale: 123 }, 'invalidLocale'],
  ]) {
    const res = await submit('contact', { ...contact, ...fields }, noNetwork);
    assert.equal(res.status, 400);
    const result = await res.json();
    assert.equal(result.code, code);
    assert.equal(typeof result.error, 'string');
  }
});

test('rejects requests outside the same-origin bounded JSON POST contract', async () => {
  for (const [status, code, data, headers, method] of [
    [403, 'origin', contact, { Origin: 'https://outside.example' }],
    [403, 'origin', contact, { Origin: 'null' }],
    [403, 'origin', contact, { 'Sec-Fetch-Site': 'cross-site' }],
    [415, 'contentType', contact, { 'Content-Type': 'text/plain' }],
    [400, 'malformedBody', '{', {}],
    [400, 'malformedBody', '[]', {}],
    [413, 'tooLarge', { message: '🦜'.repeat(5000) }, {}],
    [413, 'tooLarge', contact, { 'Content-Length': '17000' }],
    [405, 'method', contact, {}, 'GET'],
  ]) {
    const res = await submit('contact', data, noNetwork, headers, method);
    assert.equal(res.status, status);
    assert.equal((await res.json()).code, code);
    if (status === 405) assert.equal(res.headers.get('Allow'), 'POST');
  }
});

test('missing and unsafe project configuration fail before sending the request', async () => {
  for (const bindings of [
    null, {}, { SUPABASE_URL: project }, { ...env, SUPABASE_URL: 'http://project.invalid' },
    { ...env, SUPABASE_URL: 'https://user:pass@project.invalid' },
    { ...env, SUPABASE_URL: project + '/altered' }, { ...env, SUPABASE_URL: project + '/?other=1' },
    { ...env, SUPABASE_SERVICE_ROLE_KEY: 'sb_publishable_mock' },
  ]) {
    const res = await submit('contact', contact, noNetwork, {}, 'POST', bindings);
    assert.equal(res.status, 503);
    assert.equal((await res.json()).code, 'unavailable');
  }
});

test('rejects HTTP failures, invalid storage acknowledgement and fetch errors without leaking response data', async () => {
  const sensitive = 'untrusted diagnostic with private submission data';
  for (const mocked of [
    async () => Response.json({ hint: sensitive }, { status: 401 }),
    async () => Response.json({ hint: sensitive }, { status: 409 }),
    async () => Response.json({ success: true }),
    async () => new Response(sensitive),
    async () => { throw new Error(sensitive); },
  ]) {
    for (const [kind, payload] of [['contact', contact], ['waitlist', { email: contact.email }]]) {
      const res = await submit(kind, payload, mocked);
      assert.equal(res.status, 503);
      const body = await res.text();
      assert.equal(JSON.parse(body).code, 'writeFailed');
      assert.equal(body.includes(sensitive), false);
      assert.equal(body.includes(contact.email), false);
    }
  }
  const rejected = await submit('contact', contact, async () => Response.json({ created: false }));
  assert.equal(rejected.status, 503);
});
