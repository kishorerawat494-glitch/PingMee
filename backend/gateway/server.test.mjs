import {test} from 'node:test';
import assert from 'node:assert/strict';
import {createGateway,FIXTURE_KEY} from './server.mjs';
const token='fixture-token-only-012345678901';
const fixture={AI_MODE:'mock',AI_GATEWAY_TOKEN:token,GEMINI_API_KEY:FIXTURE_KEY};
async function withGateway(env,run,provider){
 const server=createGateway(env,provider);
 await new Promise((resolve,reject)=>{server.once('error',reject);server.listen(0,'127.0.0.1',resolve)});
 const base='http://127.0.0.1:'+server.address().port;
 const post=(body,t=token)=>fetch(base+'/v1/ai',{method:'POST',headers:{'content-type':'application/json',authorization:'Bearer '+t},body:JSON.stringify(body)});
 try{await run(post,base);}finally{await new Promise(done=>server.close(done));}
}
test('dummy mode keeps requests local and labels mock plan and translation',async()=>{
 await withGateway(fixture,async(post,base)=>{
  assert.deepEqual(await (await fetch(base+'/health')).json(),{ok:true,mode:'mock',model:'gemini-3.5-flash-lite',routes:{plan:'gemini-4-hydrogen',translate:'gemini-3.5-flash-lite'},liveEnabled:false});
  const plan=await (await post({kind:'plan',text:'Plan my SSC Maths revision'})).json();assert.equal(plan.mode,'mock');assert.equal(plan.model,'gemini-4-hydrogen');assert.equal(plan.steps.length,4);
  const hi=await (await post({kind:'translate',text:'I will call my mother tomorrow at 8 PM.',target:'hi'})).json();
  assert.equal(hi.mode,'mock');assert.equal(hi.model,'gemini-3.5-flash-lite');assert.match(hi.translation,/8 बजे/);
  assert.equal((await post({kind:'translate',text:'arbitrary text',target:'hi'})).status,422);
  assert.equal((await post({kind:'translate',text:'sample',target:'unknown'})).status,400);
  assert.equal((await post({kind:'plan',text:'Plan my SSC Maths revision'},'wrong')).status,401);
 },()=>{throw Error('mock must never call real provider')});
});
test('real legacy text route rejects all model calls; only the approved backend may handle text',async()=>{
 assert.throws(()=>createGateway({...fixture,AI_MODE:'real'}));
 let count=0;
 await withGateway({...fixture,AI_MODE:'real',GEMINI_API_KEY:'FAKE_USED_ONLY_BY_STUB'},async post=>{
  for(const body of [{kind:'plan',text:'Plan my week'},{kind:'translate',text:'Hello',target:'hi'}])assert.equal((await post(body)).status,403);
 },async()=>{count++;throw Error('Must not call legacy model');});
 assert.equal(count,0);
});
test('request limit stops further calls',async()=>{
 await withGateway(fixture,async post=>{
  for(let i=0;i<5;i++)assert.equal((await post({kind:'plan',text:'Plan SSC Maths'})).status,200);
  assert.equal((await post({kind:'plan',text:'Plan SSC Maths'})).status,429);
 });
});
