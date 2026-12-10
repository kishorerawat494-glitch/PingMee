import { readFileSync } from 'node:fs';
import { pathToFileURL } from 'node:url';
import assert from 'node:assert/strict';
if (!process.argv[2]) throw new Error('Supply the local @electric-sql/pglite dist/index.js path');
const { PGlite } = await import(pathToFileURL(process.argv[2]));
const db = new PGlite();
const ids = ['a','b','c','d'].map(c => c.repeat(8) + '-0000-4000-8000-000000000000');
const group = '10000000-0000-4000-8000-000000000000';
const other = '20000000-0000-4000-8000-000000000000';
const cover = group+'/cover.webp', otherCover=other+'/cover.webp', avatar=ids[1]+'/avatar.jpg';
const sql = readFileSync(new URL('./pingmee-family-media.sql', import.meta.url), 'utf8');
try {
  await db.exec(`
    create role anon; create role authenticated;
    create schema auth; create schema storage; create schema pingmee_v2;
    create table storage.buckets(id text primary key,name text,public boolean,file_size_limit bigint,allowed_mime_types text[]);
    create table storage.objects(bucket_id text, name text, content text, primary key(bucket_id,name));
    alter table storage.objects enable row level security;
    grant usage on schema storage,auth to anon,authenticated;
    grant select,insert,update,delete on storage.objects to anon,authenticated;
    create function auth.uid() returns uuid language sql stable
      as 'select nullif(current_setting(''app.who'',true),'''')::uuid';
    create table public.profiles(uuid uuid primary key, user_id bigint unique);
    create table public.family_groups(family_id uuid primary key,owner_id bigint);
    create table public.family_members(family_id uuid,relative_id bigint,status text,primary key(family_id,relative_id));
    create function pingmee_v2.current_profile_id() returns bigint language plpgsql security definer
      set search_path='' as $fn$
      declare uid bigint;
      begin
        if current_setting('app.revoked',true)='yes' then raise insufficient_privilege; end if;
        select user_id into uid from public.profiles where uuid=auth.uid();
        if uid is null then raise insufficient_privilege; end if;
        return uid;
      end
      $fn$;
    create policy avatar_owner on storage.objects for select to authenticated
      using(bucket_id='pingmee-profile-photos' and name=(select auth.uid())::text||'/avatar.jpg');
    insert into public.profiles values ${ids.map((id,i)=>`('${id}',${i+1})`).join(',')};
    insert into public.family_groups values ('${group}',1),('${other}',3);
    insert into public.family_members values ('${group}',1,'active'),('${group}',2,'active'),
      ('${group}',4,'removed'),('${other}',3,'active');
    insert into storage.objects values ('pingmee-profile-photos','${avatar}','avatar'),
      ('pingmee-profile-photos','${ids[3]}/avatar.jpg','removed'),
      ('pingmee-profile-photos','${ids[1]}/private.jpg','not-avatar'),
      ('pingmee-family-photos','${group}/other.webp','not-cover');
  `);
  await db.exec(sql);
  await db.exec(sql);
  assert.deepEqual((await db.query("select public,file_size_limit,allowed_mime_types from storage.buckets where id='pingmee-family-photos'")).rows,
    [{public:false,file_size_limit:262144,allowed_mime_types:['image/webp']}]);
  const as = async (i,role='authenticated') => {
    await db.exec('reset role; set role '+role);
    await db.query("select set_config('app.who',$1,false)",[i<0?'':ids[i]]);
    await db.query("select set_config('app.revoked','no',false)");
  };
  const read=async (name)=> (await db.query('select content from storage.objects where name=$1',[name])).rows.map(x=>x.content);
  const put=async (name,content)=> db.query(`insert into storage.objects values('pingmee-family-photos',$1,$2)
    on conflict(bucket_id,name) do update set content=excluded.content`,[name,content]);
  await as(0);
  await put(cover,'owner cover');
  assert.deepEqual(await read(cover),['owner cover']);
  assert.deepEqual(await read(avatar),['avatar']);
  assert.deepEqual(await read(ids[1]+'/private.jpg'),[]);
  assert.deepEqual(await read(ids[3]+'/avatar.jpg'),[]);
  assert.deepEqual(await read(group+'/other.webp'),[]);
  await assert.rejects(put(otherCover,'denied'), /row-level security/);
  await assert.rejects(put(group+'/new.webp','denied'), /row-level security/);
  await as(1);
  assert.deepEqual(await read(cover),['owner cover']);
  await assert.rejects(put(cover,'overwrite denied'), /row-level security/);
  assert.equal((await db.query('delete from storage.objects where name=$1 returning name',[cover])).rows.length,0);
  assert.equal((await db.query('update storage.objects set content=$1 where name=$2 returning name',['deny',cover])).rows.length,0);
  assert.deepEqual(await read(avatar),['avatar']);
  await as(2);
  assert.deepEqual(await read(cover),[]);
  assert.deepEqual(await read(avatar),[]);
  await put(otherCover,'other cover');
  await as(3);
  assert.deepEqual(await read(cover),[]);
  assert.deepEqual(await read(avatar),[]);
  await as(-1,'anon');
  assert.deepEqual(await read(cover),[]);
  assert.deepEqual(await read(avatar),[]);
  await as(0);
  await db.query("select set_config('app.revoked','yes',false)");
  assert.deepEqual(await read(cover),[]);
  assert.deepEqual(await read(avatar),[]);
  await assert.rejects(put(cover,'expired session denied'), /row-level security/);
  await as(0);
  await put(cover,'replacement');
  assert.deepEqual(await read(cover),['replacement']);
  assert.equal((await db.query('delete from storage.objects where name=$1 returning name',[cover])).rows.length,1);
  await as(1);
  assert.deepEqual(await read(cover),[]);
  await db.exec('reset role');
  await db.query("update public.family_members set status='removed' where family_id=$1 and relative_id=2",[group]);
  await as(0);
  assert.deepEqual(await read(avatar),[]);
  console.log('PASS: private WebP bucket, owner upload/replace/delete, member-only reads, scoped avatar reads, revoked/anonymous denial, and idempotent setup.');
} finally { await db.close(); }
