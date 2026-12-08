
import test from "node:test";
import assert from "node:assert/strict";
import {createHandler} from "./core.mjs";
const pin = "a".repeat(64), day = "2026-12-06", modelResult = {status:"ready",title:"Send quotation to Rohit",notes:"Include GST",date:day,time:"18:00",question:null};
const req=(body={action:"parse_reminder",time_zone:"Asia/Kolkata",turns:["Shaam 6 baje Rohit ko quotation bhejna, GST bhi add karna"]},opts={})=>new Request("https://edge.example",{method:opts.method||"POST",headers:{"content-type":"application/json",authorization:opts.token??pin},body:opts.method==="GET"?undefined:JSON.stringify(body)});
function setup({allowed=true, quota=true,key="test-provider-key",result=modelResult,mode,now="2026-12-06T07:00:00Z"}={}){
 let count=0,last;
 const h=createHandler({env:()=>key,access:{verifyAccount:async req=>allowed&&req.headers.get("authorization")===pin?"account":null,reserve:async()=>quota},
 clock:()=>new Date(now),fetchModel:async(url,options)=>{
  count++;last={url,options};
  if(mode==="timeout")throw new DOMException("timeout","TimeoutError");
  if(mode==="quota")return new Response("",{status:429});
  if(mode==="provider-fail")return new Response("private upstream detail",{status:403});
  return Response.json({candidates:[{content:{parts:[{text:mode==="invalid"?"{{":JSON.stringify(result)}]},finishReason:mode==="truncated"?"MAX_TOKENS":"STOP"}]});
 }});
 return {h,get count(){return count},get last(){return last}};
}
test("no provider access without verified account",async()=>{
 const a=setup({allowed:false});assert.equal((await a.h(req())).status,401);assert.equal(a.count,0);
 const b=setup();assert.equal((await b.h(req(undefined,{token:"b".repeat(64)}))).status,401);assert.equal(b.count,0);
});
test("status reveals no key, missing Gemini secret fails closed",async()=>{
 const a=setup({key:""});const r=await a.h(req({action:"status"}));assert.equal((await r.json()).gemini_configured,false);
 const x=await a.h(req());assert.equal(x.status,503);assert.equal((await x.json()).error,"gemini_not_configured");assert.equal(a.count,0);
});
test("valid draft is structured and clean, no write and only one model call",async()=>{
 const a=setup();const x=await a.h(req());assert.equal(x.status,200);
 assert.deepEqual(await x.json(),{status:"ready",draft:{title:modelResult.title,notes:"Include GST",date:day,time:"18:00",time_zone:"Asia/Kolkata"}});
 assert.equal(a.count,1);assert.match(a.last.url,/^wss:\/\/generativelanguage.googleapis.com\/ws\//);
 const p=JSON.parse(a.last.options.body);assert.equal(p.generationConfig.responseMimeType,"application/json");assert.equal(p.tools,undefined);
 const input=JSON.parse(p.contents[0].parts[0].text);assert.equal(input.local_now,"2026-12-06T12:30");
 assert.ok(!a.last.options.body.includes("test-provider-key"));
});
test("clarification with history, no partial reminder returned",async()=>{
 const a=setup({result:{...modelResult,status:"clarify",question:"सुबह या शाम?"}});
 const turns=["Rahul ko call karna","5 baje"];
 const r=await a.h(req({action:"parse_reminder",time_zone:"Asia/Kolkata",turns}));
 assert.deepEqual(await r.json(),{status:"clarify",reason:"missing_details",question:"सुबह या शाम?"});
 assert.deepEqual(JSON.parse(JSON.parse(a.last.options.body).contents[0].parts[0].text).turns,turns);
});
test("past, DST gap and DST fold require clarification",async()=>{
 const a=setup({result:{...modelResult,time:"11:00"}});assert.equal((await (await a.h(req({action:"parse_reminder",time_zone:"Asia/Kolkata",turns:["test"]}))).json()).reason,"time_in_past");
 for(const [date,time] of [["2026-03-08","02:30"],["2026-11-01","01:30"]]){
 const b=setup({result:{...modelResult,date,time},now:"2026-01-01T00:00:00Z"});
 assert.equal((await (await b.h(req({action:"parse_reminder",time_zone:"America/New_York",turns:["test"]}))).json()).reason,"ambiguous_local_time");}
});
test("invalid date, malformed JSON, truncated output, no secret details",async()=>{
 for(const opts of [{result:{...modelResult,date:"2026-02-31"}},{mode:"invalid"},{mode:"truncated"},{mode:"provider-fail"}]){
 const a=setup(opts),r=await a.h(req());assert.equal(r.status,502);assert.doesNotMatch(await r.text(),/private upstream detail|test-provider-key/);}
});
test("input limits, wrong content type, timezone, and unsupported actions make no model call",async()=>{
 const a=setup();assert.equal((await a.h(req({action:"create_task"}))).status,400);
 assert.equal((await a.h(req({action:"parse_reminder",time_zone:"foo/bar",turns:["test"]}))).status,400);
 assert.equal((await a.h(req({action:"parse_reminder",time_zone:"Asia/Kolkata",turns:["x".repeat(8300)]}))).status,413);
 assert.equal((await a.h(req(undefined,{method:"GET"}))).status,405);
 const r=await a.h(new Request("https://edge.example",{method:"POST",headers:{authorization:pin},body:"abc"}));assert.equal(r.status,415);
 assert.equal(a.count,0);
});
test("unused features and quota/timeout handled explicitly with no alternative model",async()=>{
 const a=setup({result:{status:"unsupported"}});assert.deepEqual(await (await a.h(req())).json(),{status:"unsupported"});
 const b=setup({mode:"quota"});const r=await b.h(req());assert.equal(r.status,429);assert.equal(r.headers.get("retry-after"),"30");assert.equal(b.count,1);
 const c=setup({mode:"timeout"});assert.equal((await c.h(req())).status,504);
});

test("model cannot pick an unspoken AM/PM, and calendar language overrides an incorrect model day",async()=>{
 const a=setup({result:{...modelResult,date:day,time:"17:00"}});
 for(const turns of [["Kal 5 baje Rahul ko call karna"],["कल ५ बजे सीमा को फ़ोन करना"]]){
   const r=await a.h(req({action:"parse_reminder",time_zone:"Asia/Kolkata",turns}));
   assert.deepEqual(await r.json(),{status:"clarify",reason:"ambiguous_period",question:"सुबह या शाम?"});
 }
 for(const spec of [{turns:["Kal shaam 6 baje Rohit ko quotation bhej dena"],time:"18:00"},{turns:["कल शाम ७ बजे सीमा को फ़ोन करना"],time:"19:00"},{turns:["Kal 5 baje Rahul ko call karna","shaam"],time:"17:00"}]){
   const r=await a.h(req({action:"parse_reminder",time_zone:"Asia/Kolkata",turns:spec.turns}));
   const draft=(await r.json()).draft;assert.equal(draft.date,"2026-12-07");assert.equal(draft.time,spec.time);
 }
});

test("text translation is account-gated, language-validated and does not return a reminder",async()=>{
 const a=setup({result:{translation:"Je récupère le colis demain."}});
 const body={action:"translate_text",target:"fr",text:"I will pick up the parcel tomorrow."};
 assert.equal((await a.h(req(body,{token:""}))).status,401);
 assert.equal((await a.h(req({...body,target:"__proto__"}))).status,400);
 assert.equal((await a.h(req({...body,text:"x".repeat(651)}))).status,400);
 assert.equal(a.count,0);
 const r=await a.h(req(body));assert.deepEqual(await r.json(),{status:"translated",text:"Je récupère le colis demain.",target:"fr"});
 assert.equal(a.count,1);const sent=JSON.parse(a.last.options.body);assert.deepEqual(JSON.parse(sent.contents[0].parts[0].text),{target:"French",text:body.text});
 assert.equal(sent.tools,undefined);
 const bad=setup({result:{translation:""}});assert.equal((await bad.h(req(body))).status,502);
});

test("quota fails before any model request", async()=>{const a=setup({quota:false});assert.equal((await a.h(req())).status,429);assert.equal(a.count,0);});
