const UUID = /^[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}$/i;
const reply=(status,body)=>new Response(JSON.stringify(body), {status,headers:{"Content-Type":"application/json","Cache-Control":"no-store"}});
async function constantMatch(expected,input) {
  if (typeof expected!=="string" || expected.length<32 || typeof input!=="string" || input.length>512) return false;
  const enc=new TextEncoder();
  const [a,b]=await Promise.all([expected,input].map(async v=>new Uint8Array(await crypto.subtle.digest("SHA-256",enc.encode(v)))));
  let d=0; for(let i=0;i<a.length;i++) d|=a[i]^b[i]; return d===0;
}
export function purgeHandler({secret,prepare,remove,deleteAuth}) {
  return async req=>{
    if(req.method!=="POST")return reply(405,{error:"method_not_allowed"});
    if(!await constantMatch(secret,req.headers.get("x-pingmee-purge-secret")))return reply(403,{error:"forbidden"});
    let input;
    try {
      const reader=req.body?.getReader(); if(!reader) throw Error();
      let size=0;const decoder=new TextDecoder("utf-8",{fatal:true});let raw="";
      while(true){const x=await reader.read();if(x.done)break;size+=x.value.length;if(size>16384){await reader.cancel();throw Error();}raw+=decoder.decode(x.value,{stream:true});}
      input=JSON.parse(raw+decoder.decode());
    }catch{return reply(400,{error:"invalid_request"});}
    const {request_id,confirmation,family_transfers={}}=input??{};
    if(!UUID.test(request_id??"") || confirmation!=="purge permanently" ||
       !family_transfers || typeof family_transfers!=="object" || Array.isArray(family_transfers) ||
       !Object.entries(family_transfers).every(([k,v])=>UUID.test(k)&&typeof v==="string"&&UUID.test(v)) ||
       Object.keys(input).some(k=>!["request_id","confirmation","family_transfers"].includes(k)))
      return reply(400,{error:"invalid_request"});
    const lease=crypto.randomUUID();
    const deadline=Date.now()+30_000;
    const ensureBudget=()=>{if(Date.now()>=deadline)throw Error();};
    try {
      let plan=await prepare(request_id,family_transfers,lease);
      if(plan?.status==="completed")return reply(200,{status:"completed",request_id});
      if(plan?.status==="busy")return reply(409,{status:"in_review",retry:true,request_id});
      for(let batch=0;batch<4;batch++){
        if(plan?.status!=="in_review" || !UUID.test(plan.actor??"") || !Array.isArray(plan.media) || plan.media.length>100)
          throw Error();
        if(!plan.media.length){
          ensureBudget(); await deleteAuth(plan.actor);
          const done=await prepare(request_id,family_transfers,lease);
          if(done?.status!=="completed") throw Error();
          return reply(200,{status:"completed",request_id});
        }
        const byBucket=new Map();
        for(const {bucket,path} of plan.media){
          if(typeof bucket!=="string"||typeof path!=="string"||!bucket||!path)throw Error();
          if(!byBucket.has(bucket))byBucket.set(bucket,[]);
          byBucket.get(bucket).push(path);
        }
        for(const [bucket,paths] of byBucket){ensureBudget();await remove(bucket,paths);}
        ensureBudget();
        plan=await prepare(request_id,family_transfers,lease);
      }
      return reply(202,{status:"in_review",retry:true,request_id});
    } catch {
      // No aim to guess completion or forward backend exceptions/PII.
      return reply(503,{error:"purge_not_confirmed",request_id});
    }
  };
}
