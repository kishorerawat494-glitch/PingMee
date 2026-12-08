import test from "node:test";
import assert from "node:assert/strict";
import {createVoiceTranslator,validAudio,TRANSLATE_MODEL} from "./live-translate.mjs";
import {createHandler} from "./core.mjs";
const audio=btoa("x".repeat(6400)),pin="a".repeat(64);
test("Gemini 4 Translate uses a preset voice, bounded PCM, and exactly one selected target",async()=>{
 let captured;
 class Socket extends EventTarget{
  constructor(){super();this.sent=[];captured=this;queueMicrotask(()=>this.dispatchEvent(new Event("open")));}
  msg(data){this.dispatchEvent(new MessageEvent("message",{data:JSON.stringify(data)}));}
  send(data){
   const msg=JSON.parse(data);this.sent.push(msg);
   if(msg.setup)queueMicrotask(()=>this.msg({setupComplete:{}}));
   if(msg.realtimeInput?.audioStreamEnd)queueMicrotask(()=>{
    this.msg({serverContent:{outputTranscription:{text:"Bonjour."},modelTurn:{parts:[{inlineData:{data:btoa("xx"),mimeType:"audio/pcm;rate=24000"}}]}}});
    this.msg({serverContent:{turnComplete:true}});
   });
  }
  close(){this.closed=true;}
 }
 assert.equal(validAudio(audio),true);assert.equal(validAudio(btoa("xx")),false);
 const call=createVoiceTranslator({WebSocketCtor:Socket});
 const result=await call({key:"test-key",target:"fr",audio});
 assert.deepEqual(result,{audio:btoa("xx"),sample_rate:24000,caption:"Bonjour."});
 assert.equal(captured.sent[0].setup.model,"models/"+TRANSLATE_MODEL);
 assert.equal(TRANSLATE_MODEL,"gemini-4-live-translate");
 assert.equal(captured.sent[0].setup.generationConfig.translationConfig.targetLanguageCode,"fr");
 assert.equal(captured.sent[0].setup.generationConfig.speechConfig.voiceConfig.prebuiltVoiceConfig.voiceName,"Kore");
 assert.equal(captured.sent.filter(m=>m.realtimeInput?.audio).length,2);
 assert.ok(captured.sent.filter(m=>m.realtimeInput?.audio).every(m=>m.realtimeInput.audio.mimeType==="audio/pcm;rate=16000"));
 assert.equal(captured.closed,true);
});
test("voice upload requires the signed-in account, voice path, and valid language before provider",async()=>{
 let calls=0;
 const h=createHandler({env:()=>"sample-key",access:{verifyAccount:async r=>r.headers.get("authorization")===pin?"account":null,reserve:async()=>true},translateVoice:async()=>{calls++;return {audio:btoa("xx"),sample_rate:24000,caption:"Bonjour."};}});
 const body={action:"translate_audio",target:"fr",audio};
 const request=(body,token=pin,suffix="?audio=1")=>new Request("https://test.invalid/"+suffix,{method:"POST",headers:{"content-type":"application/json",authorization:token},body:JSON.stringify(body)});
 assert.equal((await h(request(body,""))).status,401);
 assert.equal((await h(request({...body,target:"invalid"}))).status,400);
 assert.equal((await h(request(body,pin,""))).status,413);
 assert.equal(calls,0);
 assert.deepEqual(await (await h(request(body))).json(),{status:"voice_translated",target:"fr",audio:btoa("xx"),sample_rate:24000,caption:"Bonjour."});
 assert.equal(calls,1);
});
