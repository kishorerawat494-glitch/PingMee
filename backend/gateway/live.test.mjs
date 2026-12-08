import test from 'node:test';
import assert from 'node:assert/strict';
import {createGateway,FIXTURE_KEY} from './server.mjs';
const token='fixture-gateway-token-not-real';
async function fixture(t,env,connect){
 const s=createGateway({AI_GATEWAY_TOKEN:token,...env},undefined,connect);
 await new Promise(r=>s.listen(0,'127.0.0.1',r));
 t.after(()=>new Promise(r=>s.close(r)));
 return async(step,data,authorized=true)=>{
  const r=await fetch('http://127.0.0.1:'+s.address().port+'/v1/live/'+step,{
    method:'POST',headers:{'content-type':'application/json',...(authorized?{authorization:'Bearer '+token}:{})},body:JSON.stringify(data)
  });
  return [r.status,await r.json()];
 };
}
test('opt-in, authentication, explicit demo and no synthetic mic requests',async t=>{
 const off=await fixture(t,{});
 assert.equal((await off('start',{kind:'talk'}))[0],404);
 const post=await fixture(t,{ENABLE_LIVE_AUDIO:'true'});
 assert.equal((await post('start',{kind:'talk'},false))[0],401);
 assert.equal((await post('start',{kind:'interpret',target:'xx'}))[0],400);
 const [code,handle]=await post('start',{kind:'interpret',target:'hi'});
 assert.equal(code,200);assert.equal(handle.mode,'mock');assert.equal(handle.model,'gemini-4-live-translate');
 assert.equal((await post('chunk',{id:handle.id,pcm:'AAA='}))[0],400);
 assert.match((await post('chunk',{id:handle.id}))[1].events[0].text,/Demo/);
 assert.equal((await post('stop',{id:handle.id}))[0],200);
 assert.equal((await post('chunk',{id:handle.id}))[0],404);
});
test('real transport contract with injected provider, both models, audio, transcripts and close',async t=>{
 const calls=[];let closes=0;
 const post=await fixture(t,{ENABLE_LIVE_AUDIO:'true',AI_MODE:'real',GEMINI_API_KEY:'provider-stub-key'},async config=>{
  calls.push(config);
  return {sendRealtimeInput(r){
   assert.equal(r.audio.mimeType,'audio/pcm;rate=16000');
   assert.equal(r.audio.data,'AAA=');
   config.event({serverContent:{inputTranscription:{text:'Namaste'},outputTranscription:{text:'Hello'},modelTurn:{parts:[{inlineData:{mimeType:'audio/pcm;rate=24000',data:'AAA='}}]}}});
  },close(){closes++;}};
 });
 for(const [kind,model] of [['talk','gemini-4-live'],['interpret','gemini-4-live-translate']]){
  const [code,session]=await post('start',{kind,target:'en'});
  assert.equal(code,200);assert.equal(session.mode,'real');assert.equal(session.model,model);
  assert.equal((await post('chunk',{id:session.id,pcm:'invalid'}))[0],400);
  assert.deepEqual((await post('chunk',{id:session.id,pcm:'AAA='}))[1].events,[{type:'input',text:'Namaste'},{type:'output',text:'Hello'},{pcm:'AAA='}]);
  await post('stop',{id:session.id});
 }
 assert.equal(closes,2);
 assert.equal(calls[1].target,'en');
});
test('reject dummy key in real mode and do not silently accept paid or arbitrary model IDs',()=>{
 assert.throws(()=>createGateway({AI_GATEWAY_TOKEN:token,AI_MODE:'real',GEMINI_API_KEY:FIXTURE_KEY}));
 assert.throws(()=>createGateway({AI_GATEWAY_TOKEN:token,ENABLE_LIVE_AUDIO:'true',GEMINI_LIVE_MODEL:'gemini-4-neon'}));
});
