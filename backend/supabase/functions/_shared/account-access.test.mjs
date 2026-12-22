import test from "node:test";
import assert from "node:assert/strict";
import {accountAccess} from "./account-access.mjs";
const id="d239cc60-44d9-49a1-84cb-3bea4d7e812f", env=n=>({SUPABASE_URL:"https://example.test",SUPABASE_ANON_KEY:"public",SUPABASE_SERVICE_ROLE_KEY:"server-only"})[n];
const req=(headers={})=>new Request("https://edge.test",{headers});
const authorization="Bearer header.payload.signature";
test("guest, legacy pilot and project key cannot authenticate",async()=>{
 const a=accountAccess(env,()=>{throw Error("Unexpected request");});
 for(const h of [{},{"x-remind-pilot-token":"old-token"},{authorization:"Bearer sb_publishable_test"},{authorization:"Bearer nope"}]){
   assert.equal(await a.verifyAccount(req(h)),null);
 }
});
test("verified account is derived from Auth response and authenticated quota uses server key only",async()=>{
 const a=accountAccess(env,async(url,init)=>{
  if(url.endsWith("/user")){
    assert.equal(init.headers.apikey,"public");assert.equal(init.headers.authorization,authorization);
    return Response.json({id,email_confirmed_at:"2026-12-06T00:00:00Z"});
  }
  assert.match(url,/\/rpc\/pingmee_reserve_gemini$/);assert.equal(init.headers.apikey,"server-only");
  assert.deepEqual(JSON.parse(init.body),{account_id:id});
  return Response.json(true);
 });
 assert.equal(await a.verifyAccount(req({authorization})),id);assert.equal(await a.reserve(id),true);
});
test("anonymous and unconfirmed users rejected, broken auth or quota fail closed",async()=>{
 for(const record of [{id},{id,is_anonymous:true,email_confirmed_at:"2026-12-06T00:00:00Z"}]){
  assert.equal(await accountAccess(env,async()=>Response.json(record)).verifyAccount(req({authorization})),null);
 }
 const rejected=accountAccess(env,async()=>new Response("",{status:401}));
 assert.equal(await rejected.verifyAccount(req({authorization})),null);
 const down=accountAccess(env,async()=>new Response("",{status:502}));
 await assert.rejects(down.verifyAccount(req({authorization})));await assert.rejects(down.reserve(id));
});

test("reserve omits authorization for sb_secret_ keys and sends both for legacy JWT keys",async()=>{
 for(const [key,expectAuth] of [["sb_secret_shared_key",false],["eyJ.legacy.jwt",true]]){
  let seen;
  const a=accountAccess(n=>({SUPABASE_URL:"https://example.test",SUPABASE_ANON_KEY:"public",SUPABASE_SERVICE_ROLE_KEY:key})[n],async(_url,init)=>{
   seen=init.headers;return Response.json(true);
  });
  assert.equal(await a.reserve(id),true);
  assert.equal(seen.apikey,key);
  if(expectAuth)assert.equal(seen.authorization,"Bearer "+key);
  else assert.equal(seen.authorization,undefined);
 }
});
