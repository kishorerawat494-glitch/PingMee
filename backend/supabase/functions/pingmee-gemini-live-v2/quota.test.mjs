import assert from "node:assert/strict";
import test from "node:test";
import { liveQuota } from "./quota.mjs";

const owner="12345678-90ab-cdef-1234-567890abcdef";
const reservation="00000000-0000-4000-a000-000000000001";
const env=name=>({ SUPABASE_URL:"https://project.invalid/", SUPABASE_SERVICE_ROLE_KEY:"service-only" }[name]);

test("admission and settlement bind owner and reservation via service-only RPCs",async()=>{
  const calls=[];
  const q=liveQuota(env,async(url,init)=>{calls.push({url,init});return Response.json(true);});
  assert.equal(await q.begin(owner,reservation),true);
  assert.equal(await q.settle(owner,reservation,false),true);
  assert.deepEqual(calls.map(call=>[call.url,JSON.parse(call.init.body)]),[
    ["https://project.invalid/rest/v1/rpc/pingmee_begin_gemini_live",{p_account:owner,p_reservation:reservation}],
    ["https://project.invalid/rest/v1/rpc/pingmee_settle_gemini_live",{p_account:owner,p_reservation:reservation,p_success:false}],
  ]);
  for(const {init} of calls){
    assert.equal(init.headers.authorization,"Bearer service-only");
    assert.equal(init.redirect,"error");
    assert.equal(init.method,"POST");
    assert.ok(init.signal instanceof AbortSignal);
  }
});
test("invalid owner, missing RPC, and non-boolean RPC responses fail closed",async()=>{
  const q=liveQuota(env,async()=>new Response(null,{status:404}));
  await assert.rejects(q.begin(owner,reservation),/Usage unavailable/);
  await assert.rejects(liveQuota(env,async()=>Response.json({allowed:true})).begin(owner,reservation),/Invalid usage result/);
  await assert.rejects(liveQuota(env,()=>assert.fail()).begin("invalid",reservation),/Usage unavailable/);
});

test("liveQuota omits authorization for sb_secret_ keys and keeps it for legacy JWT keys", async () => {
  for (const [key, expectAuth] of [["sb_secret_quota_key", false], ["eyJ.legacy.jwt", true]]) {
    const secretEnv = (name) => ({ SUPABASE_URL: "https://project.invalid/", SUPABASE_SERVICE_ROLE_KEY: key }[name]);
    let seen;
    const q = liveQuota(secretEnv, async (_url, init) => { seen = init.headers; return Response.json(true); });
    assert.equal(await q.begin(owner, reservation), true);
    assert.equal(seen.apikey, key);
    if (expectAuth) assert.equal(seen.authorization, "Bearer " + key);
    else assert.equal(seen.authorization, undefined);
  }
});

test("liveQuota reads SUPABASE_SECRET_KEYS default and cancels non-2xx body", async () => {
  let cancelled = 0;
  let seen;
  const secretEnv = (name) => ({
    SUPABASE_URL: "https://project.invalid/",
    SUPABASE_SECRET_KEYS: JSON.stringify({ default: "sb_secret_from_json" }),
  }[name]);
  const q = liveQuota(secretEnv, async (_url, init) => {
    seen = init.headers;
    return { ok: false, status: 503, body: { cancel: async () => { cancelled++; } } };
  });
  await assert.rejects(q.begin(owner, reservation), /Usage unavailable/);
  assert.equal(seen.apikey, "sb_secret_from_json");
  assert.equal(seen.authorization, undefined);
  assert.equal(cancelled, 1);
});
