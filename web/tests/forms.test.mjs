import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { DatabaseSync } from 'node:sqlite';
import { handleForm } from '../server/forms.mjs';

const origin = 'https://www.pingmeeapp.in';
const contact = { name: 'Kavya', email: 'example+test@example.org', topic: 'support', message: "App's reminder did not ring.", website: '' };
const schema = readFileSync(new URL('../migrations/0001_pingmee_forms.sql', import.meta.url), 'utf8');
function dbSetup() {
  const db = new DatabaseSync(':memory:');
  db.exec(schema);
  return {
    db,
    env: {
      PINGMEE_FORMS: {
        prepare(sql) {
          return {
            bind(...values) {
              return {
                async run() {
                  db.prepare(sql).run(...values);
                  return { success: true };
                },
              };
            },
          };
        },
      },
    },
  };
}
function submit(kind, data, env, headers = {}, method = 'POST') {
  const body = method === 'POST' ? (typeof data === 'string' ? data : JSON.stringify(data)) : undefined;
  return handleForm({
    request: new Request(origin + '/api/' + kind, {
      method, body, headers: { Origin: origin, 'Content-Type': 'application/json', ...headers },
    }),
    env,
  }, kind);
}

test('contact persists validated fields; it returns success only after the write', async () => {
  const { db, env } = dbSetup();
  const res = await submit('contact', contact, env);
  assert.equal(res.status, 200);
  assert.equal(res.headers.get('cache-control'), 'no-store');
  assert.deepEqual(await res.json(), { ok: true });
  assert.deepEqual({ ...db.prepare('SELECT name,email,topic,message FROM contact_submissions').get() },
    Object.fromEntries(Object.entries(contact).filter(([key]) => key !== 'website')));
  db.close();
});

test('case-variant waitlist signup is idempotent and does not expose prior signup', async () => {
  const { db, env } = dbSetup();
  for (const email of ['HELLO@example.org', 'hello@example.org']) {
    const res = await submit('waitlist', { email, website: '' }, env);
    assert.equal(res.status, 200);
    assert.deepEqual(await res.json(), { ok: true });
  }
  assert.deepEqual(db.prepare('SELECT email FROM waitlist_signups').all().map(x => x.email), ['hello@example.org']);
  db.close();
});

test('invalid fields, unsupported topic and honeypot never write', async () => {
  const { db, env } = dbSetup();
  for (const invalid of [
    { ...contact, email: 'name@example' },
    { ...contact, email: '.name@example.org' },
    { ...contact, topic: 'spoof' },
    { ...contact, message: ' ' },
    { ...contact, message: 'x'.repeat(3001) },
    { ...contact, name: 'x'.repeat(121) },
    { ...contact, website: 'spam' },
  ]) {
    const res = await submit('contact', invalid, env);
    assert.equal(res.status, 400);
    assert.equal(typeof (await res.json()).error, 'string');
  }
  assert.equal(db.prepare('SELECT count(*) AS count FROM contact_submissions').get().count, 0);
  db.close();
});

test('rejects cross-origin requests, non-JSON, malformed JSON, oversized bodies and invalid methods', async () => {
  const { env, db } = dbSetup();
  const checks = [
    [403, contact, { Origin: 'https://outside.example' }],
    [403, contact, { Origin: 'null' }],
    [403, contact, { 'Sec-Fetch-Site': 'cross-site' }],
    [415, contact, { 'Content-Type': 'text/plain' }],
    [400, '{', {}],
    [400, '[]', {}],
    [413, { message: '🦜'.repeat(5000) }, {}],
    [413, contact, { 'Content-Length': '17000' }],
    [405, contact, {}, 'GET'],
  ];
  for (const [status, data, headers, method] of checks) {
    const res = await submit('contact', data, env, headers, method);
    assert.equal(res.status, status);
    assert.equal(typeof (await res.json()).error, 'string');
  }
  assert.equal(db.prepare('SELECT count(*) AS count FROM contact_submissions').get().count, 0);
  db.close();
});

test('missing binding, failed result and thrown errors never report success', async () => {
  for (const env of [
    undefined,
    { PINGMEE_FORMS: { prepare() { throw new Error('storage unavailable'); } } },
    { PINGMEE_FORMS: { prepare: () => ({ bind: () => ({ run: async () => ({ success: false }) }) }) } },
  ]) {
    for (const [kind, payload] of [['contact', contact], ['waitlist', { email: contact.email }]]) {
      const res = await submit(kind, payload, env);
      assert.equal(res.status, 503);
      assert.equal(typeof (await res.json()).error, 'string');
    }
  }
});
