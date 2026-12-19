const { test } = require('node:test')
const assert = require('node:assert/strict')
const { readFileSync } = require('node:fs')
const { join } = require('node:path')
const { PGlite } = require('@electric-sql/pglite')

test('withdrawal RPC with disposable PostgreSQL and synthetic identities', async t => {
  const db = new PGlite()
  t.after(() => db.close())
  const a = '00000000-0000-4000-a000-000000000001'
  const b = '00000000-0000-4000-a000-000000000002'
  const id = '11111111-1111-4111-a111-111111111111'
  await db.exec(`
    create role anon;
    create role authenticated;
    create schema auth;
    create table auth.users(id uuid primary key);
    insert into auth.users values ('${a}'), ('${b}');
    create function auth.uid() returns uuid language sql as
      $$ select current_setting('test.uid', true)::uuid $$;
    create function auth.jwt() returns jsonb language sql as
      $$ select jsonb_build_object('is_anonymous', current_setting('test.guest', true)::boolean) $$;
    grant usage on schema auth to authenticated;
  `)
  for (const file of ['023_user_consent_audit.sql', '024_voice_withdrawal_events.sql']) {
    await db.exec(readFileSync(join(__dirname, '../../migrations', file), 'utf8'))
  }
  const send = (notice = 2) => db.query(
    "select public.pingmee_record_voice_withdrawal($1, '2026-12-18T10:00:00Z', $2, 124) as result",
    [id, notice])
  const rows = async () => (await db.query('select * from public.user_consent_audit where event_id is not null')).rows
  await db.exec("set role anon")
  await assert.rejects(send(), { code: '42501' })
  await db.exec(`set role authenticated; set test.uid = '${a}'; set test.guest = 'true'`)
  await assert.rejects(send(), { code: '42501' })
  await db.exec(`set test.guest = 'false';
    select public.pingmee_record_user_consent('[{"consent_key":"voice_ai","granted":true}]')`)
  await assert.rejects(send(0), { code: '22023' })
  assert.equal((await send()).rows[0].result.event_id, id)
  await send()
  await assert.rejects(send(3), { code: '22023' })
  const events = await rows()
  assert.equal(events.length, 1)
  assert.equal(events[0].event_type, 'VOICE_AI_WITHDRAWN')
  assert.equal(events[0].granted, false)
  assert.equal(events[0].user_id, a)
  assert.equal((await db.query('select granted from public.user_consent_state')).rows[0].granted, true)
  await db.exec(`set test.uid = '${b}'`)
  assert.equal((await rows()).length, 0)
  await send()
  assert.equal((await rows())[0].user_id, b)
  await assert.rejects(db.exec('delete from public.user_consent_audit'), { code: '42501' })
})
