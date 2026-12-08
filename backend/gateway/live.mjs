import {randomUUID} from 'node:crypto';
export const VOICE_MODELS = {
 talk: ['gemini-4-live','gemini-3.8-live','gemini-3.8-live-extended-thinking','gemini-3.1-flash-live-preview','gemini-2.5-flash-native-audio-preview-12-2025'],
 interpret: ['gemini-4-live-translate','gemini-3.5-live-translate-preview']
};
const languages = new Set(['en','hi','bn','ta','te','mr','ur','es','fr']);
const fail = (status,message) => Object.assign(new Error(message),{status,publicError:true});
export async function googleLive({key,model,kind,target,event}) {
 const {GoogleGenAI, Modality} = await import('@google/genai');
 const ai = new GoogleGenAI({apiKey:key,httpOptions:{apiVersion:'v1beta'}});
 let settled;
 const ready=new Promise(resolve=>{settled=resolve;});
 const session=await ai.live.connect({model,config:{
   responseModalities:[Modality.AUDIO],inputAudioTranscription:{},outputAudioTranscription:{},
   ...(kind==='interpret' ? {translationConfig:{targetLanguageCode:target,echoTargetLanguage:false},speechConfig:{voiceConfig:{prebuiltVoiceConfig:{voiceName:'Kore'}}}} :
     {systemInstruction:'You are RemindAI, a voice assistant. Respond briefly in the user’s language. You can suggest plans but cannot save, edit or send reminders or perform other actions. Do not claim you have done so.'})
 },callbacks:{
  onmessage:m=>{if(m.setupComplete)settled(true);event(m);},
  onerror:()=>{settled(false);event({closed:true});},
  onclose:()=>{settled(false);event({closed:true});}
 }});
 let timeout;
 try{
  if(!await Promise.race([ready,new Promise(resolve=>{timeout=setTimeout(()=>resolve(false),8000);})])){
   session.close();throw fail(502,'Gemini Live did not accept the session.');
  }
  return session;
 }finally{clearTimeout(timeout);}
}
export function createLiveRouter({env,mode,key,connect=googleLive}) {
 const models={talk:env.GEMINI_LIVE_MODEL||VOICE_MODELS.talk[0],interpret:env.GEMINI_LIVE_TRANSLATE_MODEL||VOICE_MODELS.interpret[0]};
 for(const [kind,model] of Object.entries(models))if(!VOICE_MODELS[kind].includes(model))throw Error('Unsupported Live model configuration.');
 const sessions=new Map();let opening=0;let starts=0,day=-1;
 const close=s=>{clearTimeout(s.timer);sessions.delete(s.id);s.queue.length=0;try{s.socket?.close();}catch{}};
 return async(path,body)=>{
  if(path==='/v1/live/start'){
   const {kind,target}=body||{};
   if(!Object.hasOwn(models,kind)||(kind==='interpret'&&!languages.has(target)))throw fail(400,'Invalid voice mode or language.');
   const today=Math.floor(Date.now()/86400000);if(day!==today){day=today;starts=0;}
   if(opening+sessions.size>=2||starts>=30)throw fail(429,'Voice pilot limit reached. Try again later.');
   opening++;starts++;
   const s={id:randomUUID(),queue:[],closed:false,captured:0,last:Date.now()};
   const event=m=>{
    if(s.closed)return;
    const c=m?.serverContent;
    if(m?.goAway||m?.closed){s.closed=true;return;}
    if(!c)return;
    if(c.interrupted)s.queue.splice(0,s.queue.length,{interrupt:true});
    const push=x=>{if(s.queue.length<64)s.queue.push(x);else s.closed=true;};
    for(const [field,type] of [['inputTranscription','input'],['outputTranscription','output']]){
     const t=c[field]?.text;if(typeof t==='string'&&t)push({type,text:t.slice(0,600)});
    }
    for(const p of c.modelTurn?.parts||[]){
     const a=p.inlineData;
     if(a?.mimeType?.startsWith('audio/pcm')&&typeof a.data==='string'&&a.data.length<196608)push({pcm:a.data});
    }
   };
   try{
    if(mode==='real'){
     let timer,expired=false;
     const pending=connect({key,model:models[kind],kind,target,event});
     try{s.socket=await Promise.race([pending,new Promise((_,reject)=>{timer=setTimeout(()=>{expired=true;reject(fail(502,'Could not open Gemini Live.'));},10000);})]);}
     finally{clearTimeout(timer);if(expired)void Promise.resolve(pending).then(socket=>socket.close()).catch(()=>{});}
     if(s.closed){close(s);throw fail(502,'Gemini Live ended before it became ready.');}
    }else{
     s.queue.push({type:'output',text:kind==='talk'?'Demo: Gemini Live offers spoken conversation.':'Demo: नमस्ते → Hello.'});
    }
    sessions.set(s.id,s);
    const watchdog=()=>{if(Date.now()-s.last>15000||Date.now()-born>180000||s.closed)close(s);else{s.timer=setTimeout(watchdog,2000);s.timer.unref();}};
    const born=Date.now();s.timer=setTimeout(watchdog,2000);s.timer.unref();
    return {id:s.id,mode,model:models[kind]};
   }finally{opening--;}
  }
  const s=sessions.get(body?.id);
  if(path==='/v1/live/stop'){if(s)close(s);return {ok:true};}
  if(path!=='/v1/live/chunk')throw fail(404,'Unknown voice endpoint.');
  if(!s)throw fail(404,'Voice session ended.');
  if(s.closed){close(s);return {ended:true,events:[]};}
  const {pcm}=body;
  if(pcm!==undefined){
   if(mode==='mock'||typeof pcm!=='string'||pcm.length>18000||!/^[A-Za-z0-9+/]+={0,2}$/.test(pcm))throw fail(400,'Invalid audio chunk.');
   const bytes=Buffer.from(pcm,'base64');
   if(bytes.length<2||bytes.length%2||bytes.toString('base64')!==pcm)throw fail(400,'Invalid PCM audio.');
   s.captured+=bytes.length;
   if(s.lastStart!==undefined&&s.captured>(Date.now()-s.lastStart+1500)*32){close(s);throw fail(429,'Voice stream too fast.');}
   s.lastStart??=Date.now();
   try{s.socket.sendRealtimeInput({audio:{data:pcm,mimeType:'audio/pcm;rate=16000'}});}catch{close(s);throw fail(502,'Voice stream disconnected.');}
  }
  s.last=Date.now();
  const events=[];let bytes=0;
  while(s.queue.length&&events.length<12){const n=JSON.stringify(s.queue[0]).length;if(bytes+n>360000)break;bytes+=n;events.push(s.queue.shift());}
  return {ended:false,events};
 };
}
