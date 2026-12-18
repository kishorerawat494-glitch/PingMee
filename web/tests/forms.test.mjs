import { test } from 'node:test';
import assert from 'node:assert/strict';
import { handleForm, supabaseWriter } from '../supabase/functions/pingmee-website-forms/forms.mjs';
const base='https://example.supabase.co/functions/v1/pingmee-website-forms',origin='https://www.pingmeeapp.in';
const contact={name:'Example Name',email:'hello@example.org',message:'Sample message',topic:'support',website:''};
const call=(kind,payload,write,options={})=>handleForm(new Request(base+'?kind='+kind,{
 method:'POST',body:JSON.stringify(payload),headers:{origin,'content-type':'application/json'},...options
}),write);
test('forms validate and deliver only permitted fields to the write-only adapter',async()=>{
 const calls=[],persist=async (...x)=>{calls.push(x);return 'ok';};
 const a=await call('contact',contact,persist);assert.equal(a.status,200);assert.equal(a.headers.get('cache-control'),'no-store');
 assert.equal(a.headers.get('access-control-allow-origin'),origin);assert.deepEqual(await a.json(),{ok:true});
 assert.equal((await call('waitlist',{email:'HELLO@example.org',website:''},persist)).status,200);
 assert.deepEqual(calls,[['contact',{name:contact.name,email:contact.email,topic:contact.topic,message:contact.message}],['waitlist',{email:'hello@example.org'}]]);
});
test('CORS, bad method and invalid form are rejected without storage calls',async()=>{
 const none=()=>assert.fail('Storage must not be called');
 assert.equal((await call('contact',contact,none,{headers:{origin:'https://wrong.example','content-type':'application/json'}})).status,403);
 const r=await handleForm(new Request(base+'?kind=contact',{method:'OPTIONS',headers:{origin}}),none);
 assert.equal(r.status,204);assert.equal(r.headers.get('access-control-allow-origin'),origin);
 assert.match(r.headers.get('access-control-allow-headers'),/authorization/);
 assert.equal((await handleForm(new Request(base+'?kind=contact',{headers:{origin}}),none)).status,405);
 assert.equal((await call('other',contact,none)).status,404);
});
test('honeypot, field validation and oversized request never write',async()=>{
 const none=()=>assert.fail('Storage must not be called');
 for(const payload of [{...contact,email:'invalid'},{...contact,website:'spam'},{...contact,topic:'spoof'},{...contact,name:' '},{...contact,message:'x'.repeat(3001)}])
  assert.equal((await call('contact',payload,none)).status,400);
 assert.equal((await call('contact',{...contact,message:'☃'.repeat(16000)},none)).status,413);
});
test('missing storage, throttling and unknown results never show success',async()=>{
 for(const result of ['limited','invalid','unknown']){
  const r=await call('contact',contact,async()=>result);
  assert.equal(r.status,({limited:429,invalid:400,unknown:503})[result]);
  assert.equal((await r.json()).ok,undefined);
 }
 assert.equal((await call('waitlist',{email:contact.email},async()=>{throw Error('Down')})).status,503);
});
test('RPC adapter is write-only and uses the server key only at the Supabase boundary',async()=>{
 const proxy=supabaseWriter('https://example.supabase.co','unit-test-secret',async (url,req)=>{
  assert.equal(url.pathname,'/rest/v1/rpc/pingmee_website_submit_v1');
  assert.equal(req.headers.apikey,'unit-test-secret');assert.equal(req.headers.Authorization,'Bearer unit-test-secret');
  assert.deepEqual(JSON.parse(req.body),{p_kind:'waitlist',p_payload:{email:contact.email}});
  return Response.json('ok');
 });
 assert.equal((await call('waitlist',{email:contact.email},proxy)).status,200);
 assert.equal((await call('waitlist',{email:contact.email},supabaseWriter('',null))).status,503);
});
