import test from "node:test";
import assert from "node:assert/strict";
import {createLiveAdapter,LIVE_MODEL,LIVE_URL} from "./live-adapter.mjs";
const request=(translation=false)=>({
 headers:{"x-goog-api-key":"fixture-key"},
 body:JSON.stringify({systemInstruction:{parts:[{text:"Test system instructions."}]},contents:[{parts:[{text:"A non-personal test request"}]}],
 generationConfig:{responseJsonSchema:{properties:translation?{translation:{type:"string"}}:{status:{type:"string",enum:["ready","clarify","unsupported"]},title:{type:"string"},date:{type:"string"},time:{type:"string"}}}}})
});
function fake(out,options={}){
 let connections=0,instance;
 class Socket extends EventTarget {
  constructor(url){super();this.url=url;this.sent=[];this.closed=false;instance=this;connections++;queueMicrotask(()=>this.dispatchEvent(new Event("open")));}
  message(msg){this.dispatchEvent(new MessageEvent("message",{data:JSON.stringify(msg)}));}
  send(body){
   const data=JSON.parse(body);this.sent.push(data);
   if(data.setup)queueMicrotask(()=>this.message({setupComplete:{}}));
   else if(!options.noReply)queueMicrotask(()=>{
    this.message({serverContent:{modelTurn:{parts:[{inlineData:{mimeType:"audio/pcm",data:"AAAA"}}]}}});
    this.message({toolCall:{functionCalls:[{name:options.wrongName?"unknown":this.sent[0].setup.tools[0].functionDeclarations[0].name,args:out}]}});
   });
  }
  close(){this.closed=true;}
 }
 return {Socket,get connections(){return connections},get instance(){return instance}};
}
test("approved Gemini 4 Live only, one text turn; ignores audio and never executes a tool",async()=>{
 const f=fake({status:"ready",title:"Water the plants",date:"2026-12-07",time:"08:00",extra:"ignore"});
 const answer=await createLiveAdapter({WebSocketCtor:f.Socket})(LIVE_URL,request());
 const out=JSON.parse((await answer.json()).candidates[0].content.parts[0].text);
 assert.deepEqual(out,{status:"ready",title:"Water the plants",notes:null,date:"2026-12-07",time:"08:00",question:null});
 assert.equal(f.connections,1);
 assert.equal(f.instance.sent[0].setup.model,"models/"+LIVE_MODEL);
 assert.equal(f.instance.sent[1].clientContent.turnComplete,true);
 assert.equal(f.instance.sent.length,2);
 assert.equal(f.instance.closed,true);
});
test("translation uses the same approved model and no reminder schema",async()=>{
 const f=fake({translation:"Bonjour.",title:"no task"});
 const answer=await createLiveAdapter({WebSocketCtor:f.Socket})(LIVE_URL,request(true));
 assert.deepEqual(JSON.parse((await answer.json()).candidates[0].content.parts[0].text),{translation:"Bonjour."});
 assert.equal(f.instance.sent[0].setup.tools[0].functionDeclarations[0].name,"return_translation");
});
test("unexpected endpoint, wrong tool and timeout do not fall back",async()=>{
 const f=fake({status:"ready"},{wrongName:true}),fn=createLiveAdapter({WebSocketCtor:f.Socket});
 await assert.rejects(fn("https://outside.invalid",request()),/Unexpected/);
 assert.equal(f.connections,0);
 await assert.rejects(fn(LIVE_URL,request()),/Invalid/);
 assert.equal(f.connections,1);
 const slow=fake({}, {noReply:true});
 await assert.rejects(createLiveAdapter({WebSocketCtor:slow.Socket,timeoutMs:15})(LIVE_URL,request()),{name:"TimeoutError"});
 assert.equal(slow.connections,1);assert.equal(slow.instance.closed,true);
});
