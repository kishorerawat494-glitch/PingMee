import assert from 'node:assert/strict';
import test from 'node:test';
import { handleForm, supabaseWriter } from './forms.mjs';

const origin = 'https://www.pingmeeapp.in';
function request(kind, payload, from = origin) {
  return new Request('https://example.invalid/functions/v1/pingmee-website-forms?kind=' + kind, {
    method: 'POST',
    headers: { origin: from, 'content-type': 'application/json' },
    body: JSON.stringify(payload),
  });
}

test('legacy waitlist route validates and normalizes a synthetic submission', async () => {
  const response = await handleForm(request('waitlist', { email: '  Example@example.invalid  ' }), async (kind, payload) => {
    assert.equal(kind, 'waitlist');
    assert.deepEqual(payload, { email: 'example@example.invalid' });
    return 'ok';
  });
  assert.equal(response.status, 200);
  assert.deepEqual(await response.json(), { ok: true });
});

test('invalid, honeypot, and foreign-origin submissions never write', async () => {
  const write = () => assert.fail('unexpected write');
  assert.equal((await handleForm(request('waitlist', { email: 'invalid' }), write)).status, 400);
  assert.equal((await handleForm(request('waitlist', { email: 'a@example.invalid', website: 'bot' }), write)).status, 400);
  assert.equal((await handleForm(request('waitlist', { email: 'a@example.invalid' }, 'https://example.invalid'), write)).status, 403);
});

test('legacy writer uses only its expected server RPC contract', async () => {
  const write = supabaseWriter('https://example.invalid', 'synthetic-key', async (url, init) => {
    assert.equal(url.pathname, '/rest/v1/rpc/pingmee_website_submit_v1');
    assert.equal(init.headers.Authorization, 'Bearer synthetic-key');
    assert.deepEqual(JSON.parse(init.body), { p_kind: 'waitlist', p_payload: { email: 'a@example.invalid' } });
    return Response.json('ok');
  });
  assert.equal(await write('waitlist', { email: 'a@example.invalid' }), 'ok');
});
