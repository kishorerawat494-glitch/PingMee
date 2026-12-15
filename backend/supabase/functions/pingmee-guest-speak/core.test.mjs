import assert from "node:assert/strict";
import test from "node:test";
import {createGuestHandler,makeAttestationVerifier} from "./core.mjs";
import {guestTokens} from "./guest-token.mjs";
import {TOKEN_ENDPOINT} from "../pingmee-gemini-live/core.mjs";
import {accountAccess} from "../reminder-assistant/account-access.mjs";

const install="42345678-90ab-4def-8234-567890abcdef", other="66885678-90ab-4def-8234-567890abcdef";
const op="00000000-0000-4000-a000-000000000001";
const now=new Date("2026-12-11T12:00:00Z");
const env=n=>({
  PINGMEE_GUEST_ID_KEY:Buffer.alloc(32,33).toString("base64url"),
  PINGMEE_GUEST_SIGNING_KEY:Buffer.alloc(32,44).toString("base64url"),
  SUPABASE_URL:"https://db.example.invalid",
  SUPABASE_SERVICE_ROLE_KEY:"service-fixture-only",
  GEMINI_API_KEY:"gemini-fixture-only"
})[n];
const cfg={action:"mint",timezone:"Asia/Kolkata",locale:"ta-IN",current_datetime:"2026-12-11T17:30:00+05:30"};
const bootstrap={action:"bootstrap",installation_id:install,attestation:"proof-fixture"};
function fixture({attest=async()=>true,http=()=>null}={}){
  const hits=[];
  const request=async(url,init)=>{
    const body=JSON.parse(init.body);
    hits.push({url,init,body});
    const override=http(url,body);
    if(override)return override;
    if(url===TOKEN_ENDPOINT)return Response.json({name:"auth_tokens/test_guest_token"});
    return Response.json(url.endsWith("_reserve")?{status:"ok",granted:2}:{status:"ok"});
  };
  const handler=createGuestHandler({env,request,attest,clock:()=>now});
  const post=(body,auth=null)=>handler(new Request("https://edge.example.invalid",{method:"POST",headers:{
    "content-type":"application/json",...(auth?{authorization:"Bearer "+auth}:{})
  },body:JSON.stringify(body)}));
  return {post,hits};
}

test("bootstrap is gated by admission before proof and stable for the installation",async()=>{
  let f,count=0;
  f=fixture({attest:async(id,proof)=>{
    count++;assert.equal(id,install);assert.equal(proof,"proof-fixture");
    assert.match(f.hits.at(-1).url,/bootstrap_begin$/);
    return true;
  }});
  const a=await f.post(bootstrap), b=await f.post(bootstrap);
  assert.equal(a.status,200);
  assert.equal(a.headers.get("cache-control"),"no-store");
  const guest=await a.json();
  assert.equal((await b.json()).guest_id,guest.guest_id);
  assert.notEqual(guest.guest_id,install);
  assert.match(guest.guest_token,/^pmg1_/);
  assert.deepEqual(f.hits.map(r=>r.body),Array(4).fill({p_guest:guest.guest_id}));
  assert.equal(count,2);
  assert.equal(await accountAccess(env,async()=>assert.fail("guest token must not reach verified user lookup"))
    .verifyAccount(new Request("https://edge.example.invalid",{headers:{authorization:"Bearer "+guest.guest_token}})),null);
});

test("tampered, unrelated JWT, expired, and signing-key rotated guest tokens do not authorize",async()=>{
  const f=fixture();
  const {guest_token,guest_id}=await (await f.post(bootstrap)).json();
  const token=await guestTokens(env), claimed=await token.verify("Bearer "+guest_token,now);
  assert.equal(claimed,guest_id);
  let [payload,mac]=guest_token.split(".");
  mac=(mac[0]==="a"?"b":"a")+mac.slice(1);
  for(const broken of [`${payload}.${mac}`,"aaa.bbb.ccc",guest_token+"A"]){
    assert.equal((await f.post(cfg,broken)).status,401);
  }
  assert.equal(await token.verify("Bearer "+guest_token,new Date(+now+181*86400*1000)),null);
  assert.notEqual(await token.installationId(other),claimed);
  const rotated=await guestTokens(n=>n==="PINGMEE_GUEST_SIGNING_KEY"?Buffer.alloc(32,13).toString("base64url"):env(n));
  assert.equal(await rotated.verify("Bearer "+guest_token,now),null);
  assert.equal(await rotated.installationId(install),claimed);
});

test("guest quota admission gates upstream and keeps pinned native blocking setup",async()=>{
  const f=fixture();
  const {guest_token}=await (await f.post(bootstrap)).json();
  const r=await f.post(cfg,guest_token);
  const body=await r.json();
  assert.equal(r.status,200);
  assert.equal(body.model,"gemini-4-live");
  assert.equal(body.token,"auth_tokens/test_guest_token");
  assert.equal(f.hits.at(-2).url,"https://db.example.invalid/rest/v1/rpc/pingmee_guest_mint");
  assert.equal(f.hits.at(-1).url,TOKEN_ENDPOINT);
  assert.deepEqual(f.hits.at(-1).body.bidiGenerateContentSetup,body.setup);
  assert.equal(f.hits.at(-1).body.uses,1);
  assert.deepEqual(body.setup.generationConfig.responseModalities,["AUDIO"]);
  assert.equal(body.setup.generationConfig.thinkingConfig.thinkingLevel,"MINIMAL");
  const d=body.setup.tools[0].functionDeclarations;
  assert.deepEqual(d.map(x=>x.name),["create_tasks","ask_clarification","end_session"]);
  assert.ok(d.every(x=>x.behavior==="BLOCKING"));
  assert.ok(d[0].parameters.properties.tasks.items.required.includes("announcement_text"));
  assert.equal(d[0].parameters.properties.tasks.maxItems,5);
  assert.ok(body.setup.systemInstruction.parts[0].text.includes("Guest mode only creates personal reminders"));
  assert.equal(JSON.stringify(body).includes("gemini-fixture-only"),false);
});

test("429 mint regardless of provider and no refunds after uncertain upstream response",async()=>{
  const limited=fixture({http:url=>url.endsWith("_mint")?Response.json({status:"exhausted"}):null});
  const token=(await (await limited.post(bootstrap)).json()).guest_token;
  assert.equal((await limited.post(cfg,token)).status,429);
  assert.ok(limited.hits.every(x=>x.url!==TOKEN_ENDPOINT));
  const failing=fixture({http:url=>url===TOKEN_ENDPOINT?new Response(null,{status:504}):null});
  const failedToken=(await (await failing.post(bootstrap)).json()).guest_token;
  assert.equal((await failing.post(cfg,failedToken)).status,502);
  assert.equal(failing.hits.at(-1).url,TOKEN_ENDPOINT);
});

test("reserve and settle are bound to the credential and reject any reminder content",async()=>{
  const f=fixture();
  const {guest_token,guest_id}=await (await f.post(bootstrap)).json();
  for(const x of [
    {action:"reserve",operation_id:op,count:6},
    {action:"reserve",operation_id:op,count:0},
    {action:"reserve",operation_id:op,count:2.5},
    {action:"settle",operation_id:op,count:1,title:"secret"},
    {action:"reserve",operation_id:op,count:1,guest_id:other},
    {...cfg,mode:"translate"}, {...cfg,thinking_level:"HIGH"},
  ])assert.equal((await f.post(x,guest_token)).status,400);
  assert.equal(f.hits.length,2);
  assert.deepEqual(await (await f.post({action:"reserve",operation_id:op,count:4},guest_token)).json(),{granted:2});
  assert.deepEqual(await (await f.post({action:"settle",operation_id:op,count:0},guest_token)).json(),{ok:true});
  assert.deepEqual(f.hits.slice(2).map(r=>r.body),[
    {p_guest:guest_id,p_operation:op,p_count:4},{p_guest:guest_id,p_operation:op,p_count:0}
  ]);
  for(const r of f.hits)assert.equal(r.init.headers.authorization,"Bearer service-fixture-only");
});

test("denied proof and metered bootstrap cannot register account",async()=>{
  const f=fixture({attest:async()=>false});
  assert.equal((await f.post(bootstrap)).status,403);
  assert.equal(f.hits.length,1);
  const stopped=fixture({attest:async()=>assert.fail("do not call verifier when admission limit applies"),
    http:url=>url.endsWith("_bootstrap_begin")?Response.json({status:"rate_limited"}):null});
  assert.equal((await stopped.post(bootstrap)).status,429);
});

test("production attestation cannot be bypassed by dev flag alone",async()=>{
  const values={PINGMEE_GUEST_DEV_UNATTESTED:"true"};
  const att=makeAttestationVerifier(n=>values[n],async()=>assert.fail("missing service is fail-closed"));
  await assert.rejects(()=>att(install,"proof"),/attestation_unavailable/);
  values.PINGMEE_GUEST_ENVIRONMENT="deployment";
  await assert.rejects(()=>att(install,"proof"),/attestation_unavailable/);
  values.PINGMEE_GUEST_ENVIRONMENT="development";
  assert.equal(await att(install,"proof"),true);
});

test("production verifier response must match install and uses strict TLS request",async()=>{
  const values={PINGMEE_GUEST_ATTESTATION_URL:"https://verifier.example.invalid/verify",PINGMEE_GUEST_ATTESTATION_SECRET:"z".repeat(32)};
  const att=makeAttestationVerifier(n=>values[n],async(url,init)=>{
    assert.equal(url,values.PINGMEE_GUEST_ATTESTATION_URL);
    assert.equal(init.redirect,"error");
    assert.deepEqual(JSON.parse(init.body),{installation_id:install,attestation:"proof"});
    return Response.json({verified:true,installation_id:other});
  });
  assert.equal(await att(install,"proof"),false);
  values.PINGMEE_GUEST_ATTESTATION_URL="http://verifier.example.invalid/verify";
  await assert.rejects(()=>att(install,"proof"),/attestation_unavailable/);
});
