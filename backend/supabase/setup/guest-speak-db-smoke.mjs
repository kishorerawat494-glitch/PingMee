// Disposable Postgres/WASM. This script does not make any remote connection.
import {readFile} from "node:fs/promises";
import {pathToFileURL} from "node:url";
import assert from "node:assert/strict";
const {PGlite}=await import(pathToFileURL(process.argv[2]).href);
const db=new PGlite();
const migration=await readFile(new URL("../migrations/007_guest_speak_quota.sql",import.meta.url),"utf8");
const id=n=>n.toString(16).padStart(8,"0")+"-0000-4000-8000-000000000000";
const call=async(name,...params)=>(await db.query("select public.pingmee_guest_"+name+"("+params.map((_,i)=>"$"+(i+1)).join(",")+") as result",params)).rows[0].result;
const ok={status:"ok"}, grants=n=>({status:"ok",granted:n});
const exhausted={status:"exhausted"}, conflicts={status:"conflict"}, missing={status:"not_found"};
try {
  await db.exec("create role anon; create role authenticated; create role service_role;");
  await db.exec(migration);await db.exec(migration); // idempotent rollout
  const privileges=(await db.query(`select
      has_function_privilege('anon','public.pingmee_guest_reserve(uuid,uuid,int)','execute') as anon,
      has_function_privilege('authenticated','public.pingmee_guest_bootstrap_finish(uuid)','execute') as signed_in,
      has_function_privilege('service_role','public.pingmee_guest_mint(uuid)','execute') as server,
      has_table_privilege('service_role','pingmee_private.guest_speak_accounts','UPDATE') as direct_table`)).rows[0];
  assert.deepEqual(privileges,{anon:false,signed_in:false,server:true,direct_table:false});
  await db.exec("set role service_role");
  const a=id(1),b=id(2),c=id(3),op1=id(101),op2=id(102),op3=id(103),op4=id(104);
  for(const u of [a,b,c]){
    assert.deepEqual(await call("bootstrap_begin",u),ok);
    assert.deepEqual(await call("bootstrap_finish",u),ok);
  }
  assert.deepEqual(await call("reserve",a,op1,4),grants(0)); // never issued a provider attempt
  assert.deepEqual(await call("mint",a),ok);
  // Serialized in the DB under an account row lock. These two writes cannot total more than five.
  const [one,two]=await Promise.all([call("reserve",a,op1,4),call("reserve",a,op2,4)]);
  assert.deepEqual([one,two],[grants(4),grants(1)]);
  assert.deepEqual(await call("reserve",a,op3,4),grants(0));
  assert.deepEqual(await call("reserve",a,op1,4),grants(4)); // same unfinished operation replays
  assert.deepEqual(await call("reserve",a,op1,3),conflicts); // parameter tampering
  assert.deepEqual(await call("settle",b,op1,2),missing); // different guest cannot settle
  assert.deepEqual(await call("settle",a,op2,2),conflicts); // cannot exceed awarded hold
  assert.deepEqual(await call("settle",a,op1,2),ok); // two saves, release two unused
  assert.deepEqual(await call("settle",a,op1,2),ok); // repeat success does not count twice
  assert.deepEqual(await call("settle",a,op1,1),conflicts);
  assert.deepEqual(await call("reserve",a,op1,4),grants(0)); // settled never a fresh authorization
  assert.deepEqual(await call("reserve",a,op3,4),grants(2));
  assert.deepEqual(await call("settle",a,op2,0),ok); // durable local failure releases capacity only once
  assert.deepEqual(await call("reserve",a,op4,4),grants(1));
  assert.deepEqual(await call("mint",a),exhausted); // used+held=5, do not mint a useless session
  assert.deepEqual(await call("settle",a,op3,2),ok);
  assert.deepEqual(await call("settle",a,op4,1),ok);
  assert.deepEqual(await call("reserve",a,id(105),1),grants(0));
  assert.deepEqual(await call("bootstrap_finish",a),ok); // retry/bootstrap cannot reset lifetime count

  // An unresolved, even ancient, hold does not release or result in a second grant.
  assert.deepEqual(await call("mint",c),ok);
  assert.deepEqual(await call("reserve",c,op1,5),grants(5));
  await db.exec("reset role");
  await db.query("update pingmee_private.guest_speak_holds set created_at=now()-interval '500 days' where guest_id=$1",[c]);
  await db.exec("set role service_role");
  assert.deepEqual(await call("reserve",c,op2,1),grants(0));
  assert.deepEqual(await call("reserve",c,op1,5),grants(5));

  // Distinct per-guest and global limits, then test lifetime independently of rate windows.
  assert.deepEqual(await call("mint",b),ok);
  assert.deepEqual(await call("mint",b),ok);
  assert.deepEqual(await call("mint",b),ok);
  assert.deepEqual(await call("mint",b),{status:"rate_limited"});
  for(let i=3;i<12;i++){
    await db.exec("reset role");
    await db.exec("delete from pingmee_private.guest_speak_rates where bucket like 'mint%'");
    await db.exec("set role service_role");
    assert.deepEqual(await call("mint",b),ok);
  }
  assert.deepEqual(await call("mint",b),exhausted);
  for(let i=0;i<17;i++)assert.deepEqual(await call("bootstrap_begin",id(200+i)),ok);
  assert.deepEqual(await call("bootstrap_begin",id(217)),{status:"rate_limited"});
  await db.exec("reset role");
  const ledger=(await db.query("select saved_count,mint_attempts from pingmee_private.guest_speak_accounts where guest_id=$1",[a])).rows[0];
  assert.deepEqual(ledger,{saved_count:5,mint_attempts:1});
  console.log("PASS: isolated service-only Guest Speak SQL, lifetime and minute caps, atomic partial holds, same-ID retries, zero settlement, and no expiry-based refund");
} finally {await db.close();}
