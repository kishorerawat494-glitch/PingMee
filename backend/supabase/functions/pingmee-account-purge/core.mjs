import { readJson } from "../pingmee-gemini-live-v2/core.mjs";

const UUID = /^[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}$/i;
const reply=(status,body)=>new Response(JSON.stringify(body), {status,headers:{"Content-Type":"application/json","Cache-Control":"no-store"}});
export function stripSecretBearer(headers, serviceKey) {
  if (typeof serviceKey !== "string" || !serviceKey.startsWith("sb_secret_")) return headers;
  const next = new Headers(headers);
  if (next.get("authorization") === `Bearer ${serviceKey}`) {
    next.delete("authorization");
  }
  return next;
}
async function constantMatch(expected,input) {
  if (typeof expected!=="string" || expected.length<32 || typeof input!=="string" || input.length>512) return false;
  const enc=new TextEncoder();
  const [a,b]=await Promise.all([expected,input].map(async v=>new Uint8Array(await crypto.subtle.digest("SHA-256",enc.encode(v)))));
  let d=0; for(let i=0;i<a.length;i++) d|=a[i]^b[i]; return d===0;
}
export function purgeHandler({secret,prepare,remove,removeR2,deleteAuth}) {
  return async req=>{
    if(req.method!=="POST")return reply(405,{error:"method_not_allowed"});
    if(!await constantMatch(secret,req.headers.get("x-pingmee-purge-secret")))return reply(403,{error:"forbidden"});
    const input=await readJson(req,16_384,4_000,400).catch(()=>null);
    if(!input)return reply(400,{error:"invalid_request"});
    const {request_id,confirmation,family_transfers={}}=input;
    if(typeof request_id!=="string" || !UUID.test(request_id) || confirmation!=="purge permanently" ||
       !family_transfers || typeof family_transfers!=="object" || Array.isArray(family_transfers) ||
       !Object.entries(family_transfers).every(([k,v])=>UUID.test(k)&&typeof v==="string"&&(v==="dissolve"||UUID.test(v))) ||
       Object.keys(input).some(k=>!["request_id","confirmation","family_transfers"].includes(k)))
      return reply(400,{error:"invalid_request"});
    const lease=crypto.randomUUID();
    const deadline=Date.now()+30_000;
    const ensureBudget=()=>{if(Date.now()>=deadline)throw Error();};
    try {
      let plan=await prepare(request_id,family_transfers,lease);
      for(let batch=0;batch<=4;batch++){
        if(plan?.status==="completed")return reply(200,{status:"completed",request_id});
        if(plan?.status==="busy")return reply(409,{status:"in_review",retry:true,request_id});
        if(plan?.status!=="in_review" || typeof plan.actor!=="string" || !UUID.test(plan.actor) ||
           !Array.isArray(plan.media) || plan.media.length>100)
          throw Error();
        if(!plan.media.length){
          // prepare verified the exact owner's choices and membership snapshot under this lease.
          const dissolved=Object.keys(family_transfers).filter(id=>family_transfers[id]==="dissolve");
          ensureBudget();
          await removeR2(plan.actor,dissolved);
          ensureBudget();
          const refreshed=await prepare(request_id,family_transfers,lease);
          if(refreshed?.status!=="in_review" || refreshed.actor!==plan.actor ||
             !Array.isArray(refreshed.media) || refreshed.media.length) throw Error();
          ensureBudget(); await deleteAuth(plan.actor);
          const done=await prepare(request_id,family_transfers,lease);
          if(done?.status!=="completed") throw Error();
          return reply(200,{status:"completed",request_id});
        }
        if(batch===4)break;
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
