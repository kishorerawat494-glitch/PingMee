// Disposable database smoke. Supply local PGlite dist/index.js; never contacts Supabase.
import assert from 'node:assert/strict';
import {readFile} from 'node:fs/promises';
import {pathToFileURL} from 'node:url';
const pglite=process.argv[2];if(!pglite)throw Error('Supply local PGlite dist/index.js');
const {PGlite}=await import(pathToFileURL(pglite));const db=new PGlite();let checks=0;
const eq=(a,b)=>{assert.deepEqual(a,b);checks++};
const ok=x=>{assert.ok(x);checks++};
const rejected=async(fn,msg)=>{await assert.rejects(fn,msg);checks++};
const id=n=>'00000000-0000-4000-a000-'+String(n).padStart(12,'0');
const owner=id(1),user=id(2),member=id(3),guest=id(4),deleted=id(5),unverified=id(6),session=id(11),sub=id(20);
const q=async(sql,params=[])=>db.query(sql,params).then(r=>r.rows);
const rpc=(sql,params=[])=>q('select public.'+sql+' result',params).then(r=>r[0].result);
const claims=async(a=owner,level='aal2',sid=session,anon=false)=>q("select set_config('request.jwt.claims',$1,false)",[JSON.stringify({sub:a,session_id:sid,aal:level,is_anonymous:anon,user_metadata:{role:'owner'}})]);
const auth=async(a=owner,level='aal2',sid=session,anon=false)=>{await db.exec('reset role; set role authenticated');await claims(a,level,sid,anon);};
const reset=()=>db.exec('reset role');
const access=()=>rpc('pingmee_admin_access_v1()');
const dashboard=()=>rpc('pingmee_admin_dashboard_v1()');
const draft=(d,amt,expected=null)=>rpc("pingmee_admin_save_price_draft_v1($1,'family','monthly','INR',$2,$3)",[d,amt,expected]);
const publish=d=>rpc('pingmee_admin_publish_price_v1($1)',[d]);
const plan=(when,max=3,flags={ready:true},min=1)=>rpc("pingmee_admin_update_plan_v1('family',$1,$2,$3,$4)",[when,min,max,flags]);
try{
 await db.exec(`
 create role anon;create role authenticated;create role service_role bypassrls;
 create schema auth;
 create table auth.users(id uuid primary key,deleted_at timestamptz,is_anonymous boolean not null default false,email_confirmed_at timestamptz default now());
 create table auth.sessions(id uuid primary key,user_id uuid not null references auth.users(id) on delete cascade);
 create table auth.mfa_factors(id uuid primary key,user_id uuid not null references auth.users(id) on delete cascade,status text,factor_type text);
 create function auth.jwt() returns jsonb language sql stable as $$select coalesce(nullif(current_setting('request.jwt.claims',true),'')::jsonb,'{}'::jsonb)$$;
 create function auth.uid() returns uuid language sql stable as $$select nullif(auth.jwt()->>'sub','')::uuid$$;
 create table public.family_groups(family_id uuid primary key);
 create table public.profiles(user_id uuid primary key,uuid uuid);
 create table public.family_members(family_id uuid,relative_id uuid,status text);
 `);
 for(const name of ['027_billing_tracking_and_web_forms.sql','028_consolidate_user_subscriptions.sql','031_owner_admin_panel.sql','032_owner_catalog_controls.sql']){
  await db.exec(await readFile(new URL('../../migrations/'+name,import.meta.url),'utf8'));
 }

const controls=()=>rpc('pingmee_admin_catalog_controls_v1()');
const catalog=()=>rpc('pingmee_get_billing_catalog_v1()');
const visibility=(plan,listed,when)=>rpc('pingmee_admin_set_plan_visibility_v1($1,$2,$3)',[plan,listed,when]);
const coupon=(cid,code='FAMILY20',discount='percent',val=20,plans=['family'],from='2027-01-01T00:00:00Z',until='2027-02-01T00:00:00Z',limit=500,enabled=true,expected=null)=>rpc('pingmee_admin_save_coupon_v1($1,$2,$3,$4,$5,$6,$7,$8,$9,$10)',[cid,code,discount,val,plans,from,until,limit,enabled,expected]);
for(const a of [owner,user])await q('insert into auth.users(id) values($1)',[a]);
await q('insert into auth.sessions(id,user_id) values($1,$2),($3,$4)',[session,owner,id(12),user]);
await q('insert into pingmee_admin_private.owners(user_auth_id) values($1)',[owner]);
await q("insert into auth.mfa_factors(id,user_id,status,factor_type) values($1,$2,'verified','totp')",[id(13),owner]);
await db.exec("update pingmee_billing_private.billing_prices set is_active=true,amount_minor=9000 where price_id='family_1m_inr'");
await q("insert into pingmee_billing_private.user_subscriptions(subscription_id,owner_auth_id,plan_id,price_id,status,current_period_end) values($1,$2,'family','family_1m_inr','active',now()+interval '30 days')",[sub,user]);
await auth(user,'aal2',id(12));const beforeEntitlement=await rpc('pingmee_get_effective_entitlement_v1()');
eq(beforeEntitlement.plan_id,'family');
for(const role of ['anon','service_role']){await db.exec('reset role;set role '+role);await rejected(controls,{code:'42501'});}
await auth(user,'aal2',id(12));await rejected(controls,{code:'42501'});await rejected(()=>coupon(id(21)),{code:'42501'});
await auth(owner,'aal1');await rejected(controls,{code:'42501'});await rejected(()=>visibility('family',false,null),{code:'42501'});
await auth();await rejected(()=>q('select * from pingmee_admin_private.coupons'),{code:'42501'});
await rejected(()=>q("update pingmee_admin_private.plan_visibility set listed=false"),{code:'42501'});
const x=await controls(), family=x.plans.find(p=>p.plan_id==='family'), starter=x.plans.find(p=>p.plan_id==='starter_free');
eq(x.plans.length,4);eq(x.coupons,[]);
await rejected(()=>visibility('starter_free',false,starter.updated_at),{code:'22023'});
await rejected(()=>visibility('family',false,'2020-01-01'),{code:'40001'});
await visibility('family',false,family.updated_at);
const hidden=await catalog();eq(hidden.plans.some(p=>p.plan_id==='family'),false);eq(hidden.prices.monthly.some(p=>p.plan_id==='family'),false);
eq(hidden.enforcement_enabled,false);eq(hidden.free_launch_mode,true);
await auth(user,'aal2',id(12));eq(await rpc('pingmee_get_effective_entitlement_v1()'),beforeEntitlement);
await reset();eq((await q("select is_active from pingmee_billing_private.billing_plans where plan_id='family'"))[0].is_active,true);
await auth();
for(const trial of [
 ()=>coupon(id(21),'bad#code'),()=>coupon(id(21),'OKAY','percent',101),
 ()=>coupon(id(21),'OKAY','fixed_inr',0),()=>coupon(id(21),'OKAY','percent',20,['starter_free']),
 ()=>coupon(id(21),'OKAY','percent',20,['family','family']),()=>coupon(id(21),'OKAY','percent',20,[]),
 ()=>coupon(id(21),'OKAY','percent',20,['family'],'2027-02-01','2027-01-01'),
 ()=>coupon(id(21),'OKAY','percent',20,['family'],'2027-01-01','2027-02-01',0)
])await rejected(trial,{code:'22023'});
const created=await coupon(id(21),' family20 ');eq(created.ok,true);
const list=(await controls()).coupons;eq(list[0].code,'FAMILY20');eq(list[0].plan_ids,['family']);
await rejected(()=>coupon(id(22),'family20'),{code:'23505'});
await rejected(()=>coupon(id(21),'FAMILY20','percent',30,['family'],'2027-01-01','2027-02-01',500,false,'2020-01-01'),{code:'40001'});
await coupon(id(21),'FAMILY20','fixed_inr',500,['family','individual'],'2027-01-01','2027-02-01',500,false,list[0].updated_at);
const disabled=(await controls()).coupons[0];eq(disabled.enabled,false);eq(disabled.discount_value,500);eq(disabled.plan_ids,['family','individual']);
await reset();eq((await q("select count(*)::int n from pingmee_admin_private.catalog_audit where action='plan_visibility_updated'"))[0].n,1);
eq((await q("select count(*)::int n from pingmee_admin_private.catalog_audit where action='coupon_saved'"))[0].n,2);
await db.exec('set role anon');eq((await catalog()).plans.some(p=>p.plan_id==='starter_free'),true);ok(!JSON.stringify(await catalog()).includes('FAMILY20'));
console.log('032 owner catalog checks passed:',checks);
} finally { await db.close(); }
