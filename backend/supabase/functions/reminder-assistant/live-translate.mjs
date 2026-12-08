import {LIVE_URL} from "./live-adapter.mjs";
export const TRANSLATE_MODEL="gemini-4-live-translate";
export const INPUT_BYTES=224000;
const OUTPUT_BYTES=720000;
export const TARGETS=new Set(["en","hi","fr","es","de","pt","ar","ru","id","zh","ja"]);
function decode(s,limit){
 if(typeof s!=="string"||s.length>Math.ceil(limit/3)*4||!/^[0-9A-Za-z+/]+={0,2}$/.test(s))return null;
 try{const raw=atob(s);if(raw.length>limit||raw.length%2)return null;return raw;}catch{return null;}
}
export function validAudio(audio){return (decode(audio,INPUT_BYTES)?.length??0)>=6400;}
export function createVoiceTranslator({WebSocketCtor=globalThis.WebSocket,timeoutMs=18500}={}){
 return async ({key,target,audio})=>{
  const input=decode(audio,INPUT_BYTES);
  if(!input||input.length<6400||!TARGETS.has(target)||!key)throw Error("Invalid audio request");
  const url=new URL(LIVE_URL);url.searchParams.set("key",key);
  return await new Promise((resolve,reject)=>{
   const ws=new WebSocketCtor(url.toString());let done=false,sent=false,frames=0,size=0,captions="";
   let queue=Promise.resolve();const output=[];
   const timer=setTimeout(()=>end(null,new DOMException("Timeout","TimeoutError")),timeoutMs);
   function end(value,error){if(done)return;done=true;clearTimeout(timer);try{ws.close();}catch{}if(error)reject(error);else resolve(value);}
   ws.addEventListener("open",()=>{try{
    ws.send(JSON.stringify({setup:{model:"models/"+TRANSLATE_MODEL,outputAudioTranscription:{},generationConfig:{
     responseModalities:["AUDIO"],speechConfig:{voiceConfig:{prebuiltVoiceConfig:{voiceName:"Kore"}}},
     translationConfig:{targetLanguageCode:target,echoTargetLanguage:true}
    }}}));
   }catch{end(null,Error("Translation unavailable"));}});
   ws.addEventListener("message",event=>{
    if(done)return;if(++frames>240){end(null,Error("Translation exceeded limit"));return;}
    queue=queue.then(async()=>{
     if(done)return;
     const data=event.data;
     if((typeof data==="string"?data.length:data?.size??data?.byteLength??0)>180000)throw Error("Frame too large");
     const message=JSON.parse(typeof data==="string"?data:data instanceof ArrayBuffer?new TextDecoder().decode(data):await data.text());
     if(done)return;
     if(Object.hasOwn(message,"setupComplete")&&!sent){
      sent=true;
      for(let i=0;i<input.length;i+=3200)ws.send(JSON.stringify({realtimeInput:{audio:{data:btoa(input.slice(i,i+3200)),mimeType:"audio/pcm;rate=16000"}}}));
      ws.send(JSON.stringify({realtimeInput:{audioStreamEnd:true}}));return;
     }
     if(!sent)return;
     const c=message.serverContent;
     if(typeof c?.outputTranscription?.text==="string")captions=(captions+c.outputTranscription.text).slice(0,1600);
     for(const p of c?.modelTurn?.parts??[]){
      const blob=p.inlineData;
      if(!blob)continue;
      if(!/^audio\/pcm(?:;\s*rate=24000)?$/i.test(blob.mimeType??""))throw Error("Unexpected audio type");
      const raw=decode(blob.data,OUTPUT_BYTES-size);
      if(!raw)throw Error("Invalid output audio");
      output.push(raw);size+=raw.length;
     }
     if(c?.turnComplete){
      if(!size)throw Error("No translated audio");
      end({audio:btoa(output.join("")),sample_rate:24000,caption:captions});
     }
    }).catch(()=>end(null,Error("Translation unavailable")));
   });
   ws.addEventListener("close",()=>end(null,Error("Translation connection closed")));
   ws.addEventListener("error",()=>end(null,Error("Translation connection failed")));
  });
 };
}
