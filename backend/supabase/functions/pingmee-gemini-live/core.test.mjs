import assert from "node:assert/strict";
import test from "node:test";
import { createSessionHandler, LIVE_MODEL, TRANSLATE_MODEL, TOKEN_ENDPOINT } from "./core.mjs";
const owner="12345678-90ab-cdef-1234-567890abcdef", other="12345678-90ab-cdef-1234-000000000000";
const reservation="00000000-0000-4000-a000-000000000001";
const clock=()=>new Date("2026-12-10T22:55:00.000Z");
const legacy={mode:"reminder",voiceStyle:"Male"};
const structured={mode:"reminder",protocol:"structured-v1",owner,style:"Female",timezone:"Asia/Kolkata",locale:"hi-IN",
  current_datetime:"2026-12-11T04:25:00+05:30[Asia/Kolkata]"};
const ok = (name="auth_tokens/ephemeral-unit-test")=>Response.json({name});
function fixture({account=owner, allowBlocking=false, quota=true, key="backend-test-key", provider=()=>ok(), settleResponse=()=>true}={}) {
  let auth=0,reserved=[],settled=[],out=[],warnings=[];
  const handler=createSessionHandler({env:n=>n==="GEMINI_API_KEY"?key:undefined,clock,allowBlocking,id:()=>reservation,
    access:{async verifyAccount(){auth++;return account;}},
    quota:{async begin(v,id){reserved.push([v,id]);return quota;},
      async settle(v,id,success){settled.push([v,id,success]);return settleResponse(success, settled.length);}},
    warn:event=>warnings.push(event),
    request:async (url,init)=>{out.push({url,init});return provider();}});
  const post=(body,headers={"content-type":"application/json"})=>handler(new Request("https://example.invalid/functions/v1/pingmee-gemini-live-v2",
    {method:"POST",headers,body:typeof body==="string"?body:JSON.stringify(body)}));
  return {handler,post,out,reserved,settled,warnings,get auth(){return auth;}};
}
test("legacy Build 105 reminder contract is rejected before quota or mint",async()=>{
 const f=fixture(),r=await f.post(legacy);
 assert.equal(r.status,400);
 assert.deepEqual(await r.json(),{error:"invalid_protocol"});
 assert.deepEqual(f.reserved,[]);
 assert.deepEqual(f.out,[]);
});
test("structured token single use, short lived, locked to identical setup",async()=>{
 const f=fixture(), r=await f.post(structured),data=await r.json();
 assert.equal(r.status,200);
 const x=f.out[0],payload=JSON.parse(x.init.body);
 assert.equal(x.url,TOKEN_ENDPOINT);assert.equal(x.init.redirect,"error");
 assert.equal(x.init.headers["x-goog-api-key"],"backend-test-key");
 assert.equal(payload.uses,1);
 assert.equal(payload.expireTime,"2026-12-10T23:05:00.000Z");
 assert.equal(payload.newSessionExpireTime,"2026-12-10T22:56:00.000Z");
 assert.deepEqual(payload.bidiGenerateContentSetup,data.setup);
 assert.equal(data.setup.model,"models/"+LIVE_MODEL);
 assert.deepEqual(data.setup.inputAudioTranscription,{});
 assert.deepEqual(data.setup.outputAudioTranscription,{});
 assert.deepEqual(data.setup.generationConfig.responseModalities,["AUDIO"]);
 assert.match(data.setup.systemInstruction.parts[0].text,/2026-12-11T04:25:00\+05:30/);
 assert.match(data.setup.systemInstruction.parts[0].text,/Asia\/Kolkata/);
 assert.match(data.setup.systemInstruction.parts[0].text,/Hinglish/);
 assert.equal(data.setup.generationConfig.thinkingConfig.thinkingLevel,"MINIMAL");
 assert.deepEqual(data.setup.tools[0].functionDeclarations.map(x=>[x.name,x.behavior]),[
   ["create_tasks","NON_BLOCKING"],["ask_clarification","NON_BLOCKING"],["update_or_cancel_task","NON_BLOCKING"]]);
 const taskItems=data.setup.tools[0].functionDeclarations[0].parameters.properties.tasks.items;
 assert.equal(taskItems.required.length,9);
 assert.deepEqual(taskItems.properties.priority.enum,["Low","Normal","High","Urgent"]);
 assert.deepEqual(f.reserved,[[owner,reservation]]);
 assert.deepEqual(f.settled,[[owner,reservation,true]]);
 assert.equal(r.headers.get("cache-control"),"no-store");
 assert.doesNotMatch(JSON.stringify(data),/backend-test-key|12345678/);
});
test("reminder setup redirects off-topic speech and requires a matching commit receipt",async()=>{
 const r=await fixture().post(structured);
 assert.equal(r.status,200);
 const text=(await r.json()).setup.systemInstruction.parts[0].text;
 assert.match(text,/only for reminders and task planning, not general assistant chat/);
 assert.match(text,/one short, polite, localized sentence redirecting to reminders; do not call any tool/);
 assert.match(text,/wait silently for the matching client tool result/);
 assert.match(text,/Only status "committed" for that tool call authorizes a claim/);
 assert.match(text,/Status "needs_review" means no mutation was made: ask the user in one short sentence to confirm the details on screen/);
 assert.match(text,/Never say or imply the task was saved, updated, cancelled, or completed/);
 assert.match(text,/"awaiting_user", "rejected", "duplicate", "busy", or a missing or unknown status, do not claim mutation success/);
 assert.match(text,/do not promise exact timing or alarm delivery/);
});
test("allow LOW and MEDIUM only for the new structured lifecycle",async()=>{
 for(const thinking_level of ["LOW","MEDIUM"]){
  const r=await fixture().post({...structured,thinking_level});
  assert.equal((await r.json()).setup.generationConfig.thinkingConfig.thinkingLevel,thinking_level);
 }
 assert.equal((await fixture().post({...structured,thinking_level:"HIGH"})).status,400);
 assert.equal((await fixture().post({...legacy,thinking_level:"LOW"})).status,400);
});
test("client clock cannot change relative-date anchor",async()=>{
 const r=await fixture().post({...structured,current_datetime:"2030-01-01T00:00:00+05:30"});
 assert.match((await r.json()).setup.systemInstruction.parts[0].text,/2026-12-11T04:25:00\+05:30/);
});
test("reminder setup includes weekday, anchored next occurrence, and safe follow-up clock context",async()=>{
 const r=await fixture().post({...structured,current_datetime:"2030-01-01T00:00:00+05:30"});
 const policy=(await r.json()).setup.systemInstruction.parts[0].text;
 assert.match(policy,/Session local weekday: Friday/);
 assert.match(policy,/2026-12-11T04:25:00\+05:30/);
 assert.match(policy,/an undated 02:00 alarm means tomorrow at 02:00/);
 assert.match(policy,/Never roll forward an explicit date/);
 assert.match(policy,/device_clock.*never permission/);
});
test("translation keeps separate model and validates target",async()=>{
 const r=await fixture().post({mode:"translate",targetLanguage:"ta",voiceStyle:"Female"});
 const data=await r.json();assert.equal(data.model,TRANSLATE_MODEL);
 assert.deepEqual(data.setup.translationConfig,{targetLanguageCode:"ta",echoTargetLanguage:false});
 assert.equal(data.setup.tools,undefined);
 assert.equal((await fixture().post({mode:"translate",targetLanguage:"bogus"})).status,400);
});
test("talk does not expose mutation tools",async()=>{
 const r=await fixture().post({mode:"live"});
 const {setup}=await r.json();
 assert.equal(setup.tools,undefined);
 assert.doesNotMatch(setup.systemInstruction.parts[0].text,/matching client tool result|redirecting to reminders/);
});
test("anonymous and mismatched account cannot consume quota or mint",async()=>{
 for(const [account,status] of [[null,401],[other,403]]) {
  const f=fixture({account});
  assert.equal((await f.post(structured)).status,status);
  assert.deepEqual(f.reserved,[]);assert.deepEqual(f.out,[]);
 }
});
test("quota or missing deployment key fail closed",async()=>{
 for(const [options,status] of [[{quota:false},429],[{key:""},503]]){
  const f=fixture(options), r=await f.post(structured);assert.equal(r.status,status);assert.deepEqual(f.out,[]);
 }
});
test("invalid IANA zone, mismatching bracket, stale intent and unknown payload fields are rejected",async()=>{
 for(const x of [{timezone:"Not/AZone"},{timezone:"America/New_York"},{protocol:"future"},{locale:"hi\nmalicious"},{owner:"someone"},{plaintext:"not allowed"}]){
  const f=fixture();assert.equal((await f.post({...structured,...x})).status,400);assert.deepEqual(f.reserved,[]);
 }
});
test("non-JSON, array, missing fields, invalid date format and excessive request",async()=>{
 for(const x of ["nope","[]","{".repeat(4500),{mode:"reminder",protocol:"structured-v1"},
   {...structured,current_datetime:"2026-12-10"}, {...structured,current_datetime:"2026-02-30T04:00:00+05:30"}]) assert.equal((await fixture().post(x)).status,400);
 assert.equal((await fixture().post(structured,{"content-type":"text/plain"})).status,415);
});
test("unsuccessful upstream mint returns its public error and releases quota",async()=>{
 for(const [provider,status,tag] of [
  [()=>Response.json({error:"raw-provider-detail"},{status:403}),502,"gemini_key_or_model_access_denied"],
  [()=>Response.json({error:"raw-provider-detail"},{status:429}),429,"gemini_busy"],
  [()=>Response.json({error:"raw-provider-detail"},{status:502}),502,"gemini_setup_rejected"],
  [()=>Response.json({error:"raw-provider-detail"},{status:503}),502,"gemini_setup_rejected"],
  [()=>{throw new DOMException("simulated timeout","TimeoutError");},502,"gemini_unavailable"],
  [()=>new Response("not JSON"),502,"invalid_json"],
  [()=>ok("api-key-should-not-leak"),502,"gemini_invalid_token"],
  [()=>{throw Error("raw-provider-detail");},502,"gemini_unavailable"]]){
  const f=fixture({provider}), r=await f.post(structured);
  assert.equal(r.status,status);assert.deepEqual(await r.json(),{error:tag});
  assert.deepEqual(f.reserved,[[owner,reservation]]);
  assert.deepEqual(f.settled,[[owner,reservation,false]]);
 }
});
test("a lost settlement response is retried with the original reservation",async()=>{
 const f=fixture({settleResponse:(_success,call)=>{if(call===1)throw Error("response lost");return true;}});
 assert.equal((await f.post(structured)).status,200);
 assert.deepEqual(f.settled,[[owner,reservation,true],[owner,reservation,true]]);
});
test("no token or setup is returned without a confirmed commit",async()=>{
 const f=fixture({settleResponse:success=>!success});
 const response=await f.post(structured);
 assert.equal(response.status,503);
 assert.deepEqual(await response.json(),{error:"usage_check_unavailable"});
 assert.deepEqual(f.settled,[[owner,reservation,true],[owner,reservation,false]]);
});
test("unreachable release is retried and reported without leaking upstream error or account",async()=>{
 const f=fixture({provider:()=>new Response("",{status:502}),settleResponse:()=>{throw Error("unavailable");}});
 assert.deepEqual(await (await f.post(structured)).json(),{error:"gemini_setup_rejected"});
 assert.deepEqual(f.settled,[[owner,reservation,false],[owner,reservation,false]]);
 assert.deepEqual(f.warnings,["live_quota_release_unconfirmed","live_quota_hold_not_released"]);
});
test("method not allowed without touching auth",async()=>{
 const f=fixture(),r=await f.handler(new Request("https://example.invalid"));
 assert.equal(r.status,405);assert.equal(r.headers.get("allow"),"POST");assert.equal(f.auth,0);
});

test("v2 entrypoint requires the current protocol, Speak flag, and quota reservation", async (t) => {
 const fakeOrigin = "https://staging.example.invalid", calls=[], handlers=[];
 const configuration = {
  SUPABASE_URL: fakeOrigin, SUPABASE_ANON_KEY: "fixture-public",
  SUPABASE_SERVICE_ROLE_KEY: "fixture-server", GEMINI_API_KEY: "fixture-upstream"
 };
 const authUrl=fakeOrigin+"/auth/v1/user", flagUrl=fakeOrigin+"/rest/v1/app_config";
 const beginUrl=fakeOrigin+"/rest/v1/rpc/pingmee_begin_gemini_live", settleUrl=fakeOrigin+"/rest/v1/rpc/pingmee_settle_gemini_live";
 let speak=true;
 t.mock.method(globalThis,"fetch",async (url,init) => {
  const path = url instanceof URL ? url.origin+url.pathname : url;
  calls.push(path);
  if(path===authUrl) return Response.json({id:owner,is_anonymous:false,email_confirmed_at:clock().toISOString()});
  if(path===beginUrl || path===settleUrl) return Response.json(true);
  if(path===TOKEN_ENDPOINT) return ok();
  assert.equal(path,flagUrl);
  assert.equal(url.searchParams.get("key"),"eq.speak_enabled");
  assert.equal(init.headers.apikey,configuration.SUPABASE_SERVICE_ROLE_KEY);
  return Response.json({key:"speak_enabled",value:speak});
 });
 const deno = { env:{get: k=>configuration[k]}, serve: fn=>handlers.push(fn) };
 Object.defineProperty(globalThis,"Deno",{value:deno,configurable:true});
 try {
  await import("../pingmee-gemini-live-v2/index.ts");
  assert.equal(handlers.length,1);
  const post=body=>handlers[0](new Request(fakeOrigin+"/functions/v1/pingmee-gemini-live-v2",{
   method:"POST",headers:{"content-type":"application/json",authorization:"Bearer fixture.jwt.signature"},
   body:JSON.stringify(body)
  }));
  const response=await post(legacy);
  assert.equal(response.status,400);
  assert.deepEqual(await response.json(),{error:"invalid_protocol"});
  assert.deepEqual(calls,[authUrl]);
  calls.length=0;
  const accepted=await post(structured);
  assert.equal(accepted.status,400);
  assert.deepEqual(await accepted.json(),{error:"structured_reminder_required"});
  assert.deepEqual(calls,[authUrl]);
  calls.length=0;
  const v2={...structured,protocol:"structured-v2",announcement_version:"native-v1",clock_format:"12h"};
  const current=await post(v2);
  assert.equal(current.status,200);
  const data=await current.json();
  assert.equal(data.model,LIVE_MODEL);
  assert.ok(data.setup.tools[0].functionDeclarations.every(t=>t.behavior==="BLOCKING"));
  assert.ok(data.setup.tools[0].functionDeclarations.some(t=>t.name.includes("family")));
  assert.deepEqual(calls,[authUrl,flagUrl,beginUrl,TOKEN_ENDPOINT,settleUrl]);
  calls.length=0;
  speak="true";
  const disabled=await post(v2);
  assert.equal(disabled.status,503);
  assert.deepEqual(await disabled.json(),{error:"speak_disabled"});
  assert.deepEqual(calls,[authUrl,flagUrl]);
 } finally {
  delete globalThis.Deno;
 }
});

test("guest tokens are personal-only and never returned after their start deadline",async()=>{
 const createdAt=new Date("2026-12-07T22:55:00.000Z").getTime();
 const cutoff=clock().getTime();
 const v2={...structured,protocol:"structured-v2",announcement_version:"native-v1"};
 let now=cutoff-5000, mint, providerCalls=0, providerDelay=0, trialStartedAt=new Date(createdAt).toISOString();
 const handler=createSessionHandler({env:()=>"fixture-key",clock:()=>new Date(now),allowBlocking:true,openReminderV1:true,
  enabled:async()=>true,
  access:{async verifyAccount(_request,{onAnonymous}){onAnonymous(trialStartedAt);return owner;}},
  quota:{begin:async()=>true,settle:async()=>true},
  request:async(_url,init)=>{providerCalls++;mint=JSON.parse(init.body);now+=providerDelay;return ok();}});
 const post=(body=v2,signal)=>handler(new Request("https://example.invalid",{
  method:"POST",headers:{"content-type":"application/json"},body:JSON.stringify(body),signal}));
 const first=await post();
 assert.equal(first.status,200);
 assert.ok((await first.json()).setup.tools[0].functionDeclarations.every(t=>!t.name.includes("family")));
 assert.equal(Date.parse(mint.expireTime),cutoff);
 assert.equal(Date.parse(mint.newSessionExpireTime),cutoff-1000);
 providerDelay=4100;
 assert.deepEqual(await (await post()).json(),{error:"guest_trial_expired"});
 assert.equal(providerCalls,2);
 assert.deepEqual(await (await post()).json(),{error:"guest_trial_expired"});
 assert.equal(providerCalls,2);
 now=cutoff-5000;
 trialStartedAt=[trialStartedAt];
 assert.equal((await post()).status,403);
 trialStartedAt=new Date(createdAt).toISOString();
 assert.equal((await post({...v2,owner:other})).status,403);
 assert.equal((await post(v2,AbortSignal.abort())).status,503);
 assert.equal(providerCalls,2);
});

test("calendar reference fields are negotiated without changing older reminder clients",async()=>{
 const f=fixture({allowBlocking:true});
 const v2={...structured,protocol:"structured-v2",announcement_version:"native-v1"};
 const tools=async(body)=>(await (await f.post(body)).json()).setup.tools[0].functionDeclarations;
 const legacyDate=(await tools(v2))[0].parameters.properties.tasks.items.properties.due_date;
 assert.match(legacyDate.description,/YYYY-MM-DD/);
 assert.doesNotMatch(legacyDate.description,/next_occurrence/);
 const calendar={...v2,calendar_version:"relative-v1"};
 const current=await tools(calendar);
 assert.match(current[0].parameters.properties.tasks.items.properties.due_date.description,/next_occurrence/);
 assert.match(current.find(tool=>tool.name==="update_or_cancel_task").parameters.properties.updated_due_date.description,/this_weekday/);
 const setup=JSON.parse(f.out.at(-1).init.body).bidiGenerateContentSetup;
 const prompt=setup.systemInstruction.parts.map(part=>part.text).join(" ");
 assert.match(prompt,/\+2 for the day after tomorrow/);
 assert.match(prompt,/scheduled_local_datetime/);
 assert.match(prompt,/without an explicit calendar recurrence use repeat_rule Once/);
 assert.match(prompt,/until Snooze or Done/);
 assert.deepEqual(await (await f.post({...structured,calendar_version:"relative-v1"})).json(),{error:"invalid_calendar_version"});
});

test("v2 blocking setup is server-authorized, MINIMAL-only, and token-locked",async()=>{
 const v2={...structured,protocol:"structured-v2"};
 const f=fixture({allowBlocking:true});
 const r=await f.post(v2),data=await r.json();
 assert.equal(r.status,200);
 assert.deepEqual(data.setup.tools[0].functionDeclarations.map(x=>x.behavior),["BLOCKING","BLOCKING","BLOCKING"]);
 assert.deepEqual(data.setup.generationConfig.responseModalities,["AUDIO"]);
 assert.equal(data.setup.generationConfig.thinkingConfig.thinkingLevel,"MINIMAL");
 assert.deepEqual(JSON.parse(f.out[0].init.body).bidiGenerateContentSetup,data.setup);
 assert.match(data.setup.systemInstruction.parts[0].text,/schedule_pending means the reminder saved but delivery is not confirmed/);
 for(const level of ["LOW","MEDIUM","HIGH"]){
  const blocked=fixture({allowBlocking:true});
  const bad=await blocked.post({...v2,thinking_level:level});
  assert.equal(bad.status,400);
  assert.deepEqual(await bad.json(),{error:"invalid_thinking_level"});
  assert.deepEqual(blocked.out,[]);
 }
 const legacyHost=fixture();
 assert.equal((await legacyHost.post(v2)).status,400);
 assert.deepEqual(legacyHost.reserved,[]);
 const oldClient=await f.post(structured);
 assert.equal(oldClient.status,200);
 assert.ok((await oldClient.json()).setup.tools[0].functionDeclarations.every(x=>x.behavior==="NON_BLOCKING"));
});

test("native-script fields are negotiated only within structured-v2", async()=>{
 const base={...structured,protocol:"structured-v2"};
 const f=fixture({allowBlocking:true});
 const active=await f.post({...base,announcement_version:"native-v1"});
 assert.equal(active.status,200);
 const data=await active.json();
 const tools=data.setup.tools[0].functionDeclarations;
 const task=tools[0].parameters.properties.tasks.items;
 assert.ok(task.required.includes("announcement_text"));
 assert.equal(task.properties.announcement_text.minLength,1);
 assert.equal(task.properties.announcement_text.maxLength,240);
 assert.match(data.setup.systemInstruction.parts[0].text,/Hindi\/Hinglish announcements use Devanagari/);
 assert.equal(tools[2].parameters.properties.updated_announcement_text.maxLength,240);
 assert.ok(!tools[2].parameters.required.includes("updated_announcement_text"));
 assert.ok(tools[2].parameters.properties.updated_language);
 assert.deepEqual(JSON.parse(f.out[0].init.body).bidiGenerateContentSetup,data.setup);
 for(const request of [structured,base]){
   const old=await f.post(request);
   assert.equal(old.status,200);
   assert.ok(!(await old.json()).setup.tools[0].functionDeclarations[0].parameters.properties.tasks.items.properties.announcement_text);
 }
 assert.equal((await f.post({...structured,announcement_version:"native-v1"})).status,400);
 assert.equal((await f.post({...base,announcement_version:"unknown"})).status,400);
});

test("openReminderV1 enforces quota_exceeded and releases quota on mint failure",async()=>{
 const v2={...structured,protocol:"structured-v2",announcement_version:"native-v1"};
 const settled=[];
 let allowQuota=false, mintCalls=0, failMint=false;
 const handler=createSessionHandler({env:()=>"fixture-key",clock,allowBlocking:true,openReminderV1:true,
  enabled:async()=>true,
  access:{async verifyAccount(_req,{onVerified}){onVerified();return owner;}},
  quota:{begin:async()=>allowQuota,settle:async(_o,r,s)=>{settled.push({r,s});return true;}},
  request:async()=>{mintCalls++;if(failMint)return new Response("err",{status:500});return ok();}});
 const post=()=>handler(new Request("https://example.invalid",{
  method:"POST",headers:{"content-type":"application/json"},body:JSON.stringify(v2)}));
 const denied=await post();
 assert.equal(denied.status,429);
 assert.deepEqual(await denied.json(),{error:"quota_exceeded"});
 assert.equal(mintCalls,0);
 allowQuota=true;
 failMint=true;
 const failed=await post();
 assert.equal(failed.status,502);
 assert.equal(mintCalls,1);
 assert.equal(settled.length,1);
 assert.equal(settled[0].s,false);
});
