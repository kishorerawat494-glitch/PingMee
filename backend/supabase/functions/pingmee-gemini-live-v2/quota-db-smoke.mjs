// Run with local PGlite already installed: pass its ESM dist/index.js path.
import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";
import { pathToFileURL } from "node:url";

const pglite=process.argv[2];
if(!pglite)throw new Error("Supply local PGlite dist/index.js (no remote connection needed)");
const {PGlite}=await import(pathToFileURL(pglite));
const db=new PGlite();
const alpha="12345678-90ab-cdef-1234-567890abcdef";
const beta="12345678-90ab-cdef-1234-000000000000";
const id=n=>"00000000-0000-4000-a000-"+String(n).padStart(12,"0");
const begin=(owner,n)=>db.query("select public.pingmee_begin_gemini_live($1,$2) ok",[owner,id(n)]).then(r=>r.rows[0].ok);
const finish=(owner,n,success)=>db.query("select public.pingmee_settle_gemini_live($1,$2,$3) ok",[owner,id(n),success]).then(r=>r.rows[0].ok);
const sum=table=>db.query("select coalesce(sum(used),0)::integer n from pingmee_private."+table).then(r=>r.rows[0].n);

try {
  await db.exec("create role anon; create role authenticated; create role service_role bypassrls");
  for(const name of ["gemini-usage.sql","gemini-live-quota.sql"]){
    const file=new URL("../../setup/"+name, import.meta.url);
    await db.exec(await readFile(file,"utf8"));
  }
  for(const role of ["anon","authenticated"]){
    await db.exec("set role "+role);
    await assert.rejects(begin(alpha,1),/permission denied/);
    await assert.rejects(finish(alpha,1,false),/permission denied/);
    await db.exec("reset role");
  }
  await db.exec("set role service_role");
  assert.equal(await begin(alpha,1),true);
  assert.equal(await begin(alpha,1),false);
  assert.equal(await sum("gemini_usage"),4);
  assert.equal(await finish(beta,1,false),false);
  assert.equal(await sum("gemini_usage"),4);
  assert.equal(await finish(alpha,1,false),true);
  assert.equal(await finish(alpha,1,false),true);
  assert.equal(await finish(alpha,1,true),false);
  assert.equal(await sum("gemini_usage"),0);
  assert.equal(await sum("gemini_live_attempts"),4);
  assert.equal(await begin(alpha,2),true);
  assert.equal(await finish(alpha,2,true),true);
  assert.equal(await finish(alpha,2,true),true);
  assert.equal(await finish(alpha,2,false),false);
  assert.equal(await sum("gemini_usage"),4);
  assert.equal(await begin(alpha,3),true);
  assert.equal(await finish(alpha,3,false),true);
  assert.equal(await begin(alpha,4),true);
  assert.equal(await finish(alpha,4,false),true);
  assert.equal(await begin(alpha,5),false); // still rate limited despite refund
  assert.equal(await sum("gemini_usage"),4);
  assert.equal(await begin(beta,5),true); // per-account attempts are independent
  await db.exec("update pingmee_private.gemini_live_holds set expires_at = clock_timestamp() - interval '1 second' where state = 'held'");
  assert.equal(await begin(beta,6),true); // expired hold reclaims beta's quota
  assert.equal(await sum("gemini_usage"),8); // alpha committed + beta held
  assert.equal(await finish(beta,5,true),false);
  assert.equal(await finish(beta,5,false),true);

  // A late refund does not change any counter already overwritten in a newer window.
  await db.exec(`update pingmee_private.gemini_usage set started_at=started_at+interval '1 day',used=10`);
  const before=await sum("gemini_usage");
  assert.equal(await finish(beta,6,false),true);
  assert.equal(await sum("gemini_usage"),before);
  console.log("PASS: database RPC grants, shared hold accounting, owner isolation, double-settlement safety, refunds, attempt limit, abandoned holds, and later windows");
} finally { await db.close(); }
