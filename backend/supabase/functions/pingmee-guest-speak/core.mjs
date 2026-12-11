import { fail, json, makeSetup, mintLiveEphemeralToken, parseSession, readJson, SessionError } from "../pingmee-gemini-live/core.mjs";
import { guestTokens, validId } from "./guest-token.mjs";
import { credentialLane } from "../reminder-assistant/account-access.mjs";

function createQuota(env,request){
  async function rpc(name,params){
    const base=env("SUPABASE_URL")?.replace(/\/$/,"");
    const key=env("SUPABASE_SERVICE_ROLE_KEY");
    if(!base||!key)throw new Error("Missing database configuration");
    const response=await request(base+"/rest/v1/rpc/pingmee_guest_"+name,{
      method:"POST",redirect:"error",signal:AbortSignal.timeout(4000),
      headers:{apikey:key,authorization:"Bearer "+key,"content-type":"application/json"},
      body:JSON.stringify(params)
    });
    if(!response.ok)throw new Error("Guest ledger unavailable");
    return readJson(response,1024,2000,503);
  }
  // Kept in the private closure above: guest callers never choose an RPC or its UID.
  return {
    bootstrapBegin:id=>rpc("bootstrap_begin",{p_guest:id}),
    bootstrapFinish:id=>rpc("bootstrap_finish",{p_guest:id}),
    mint:id=>rpc("mint",{p_guest:id}),
    reserve:(id,operation,count)=>rpc("reserve",{p_guest:id,p_operation:operation,p_count:count}),
    settle:(id,operation,count)=>rpc("settle",{p_guest:id,p_operation:operation,p_count:count})
  };
}

/** Production adapter: verifier performs provider-specific app/device and challenge checks. */
export function makeAttestationVerifier(env,request=fetch){
  return async (installation,proof)=>{
    if(env("PINGMEE_GUEST_ENVIRONMENT")==="development"&&env("PINGMEE_GUEST_DEV_UNATTESTED")==="true")return true;
    const uri=env("PINGMEE_GUEST_ATTESTATION_URL"), key=env("PINGMEE_GUEST_ATTESTATION_SECRET");
    if(!uri||!key||key.length<32)fail(503,"attestation_unavailable");
    const url=new URL(uri);
    if(url.protocol!=="https:"||url.username||url.password||url.hash||url.search)fail(503,"attestation_unavailable");
    if(!proof)return false;
    const resp=await request(url.toString(),{method:"POST",redirect:"error",signal:AbortSignal.timeout(6000),headers:{
      authorization:"Bearer "+key,"content-type":"application/json"
    },body:JSON.stringify({installation_id:installation,attestation:proof})});
    if(resp.status===400||resp.status===403)return false;
    if(!resp.ok)fail(503,"attestation_unavailable");
    const verified=await readJson(resp,1024,2000,503);
    return verified.verified===true&&verified.installation_id===installation;
  };
}

const limits={
  bootstrap:new Set(["action","installation_id","attestation"]),
  mint:new Set(["action","timezone","current_datetime","locale","voiceStyle","style"]),
  reserve:new Set(["action","operation_id","count"]),
  settle:new Set(["action","operation_id","count"])
};
const integer=(value,min,max)=>Number.isInteger(value)&&value>=min&&value<=max;
function dbResult(result,wanted){
  if(result?.status==="rate_limited")fail(429,"rate_limited");
  if(result?.status==="exhausted")fail(429,"guest_quota_exceeded");
  if(result?.status==="conflict")fail(409,"operation_conflict");
  if(result?.status==="not_found")fail(404,"operation_not_found");
  if(result?.status==="unknown_guest")fail(401,"guest_session_required");
  if(result?.status!==wanted)fail(503,"guest_ledger_unavailable");
  return result;
}

export function createGuestHandler({env,request=fetch,clock=()=>new Date(),attest=makeAttestationVerifier(env,request),quota=createQuota(env,request)}){
  let keys;
  return async req=>{
    try {
      if(req.method!=="POST")return new Response(null,{status:405,headers:{allow:"POST","cache-control":"no-store"}});
      if(!/^application\/json(?:\s*;|$)/i.test(req.headers.get("content-type")??""))fail(415,"invalid_content_type");
      const body=await readJson(req,20_480,3500,400);
      const allowed=typeof body.action==="string"&&Object.hasOwn(limits,body.action)?limits[body.action]:null;
      if(!allowed||Object.keys(body).some(k=>!allowed.has(k)))fail(400,"invalid_request");
      if(!keys)keys=guestTokens(env);
      const token=await keys, now=clock();
      if(body.action==="bootstrap"){
        if(!validId(body.installation_id)||body.attestation!==undefined&&(typeof body.attestation!=="string"||!/^[\x21-\x7e]{1,16384}$/.test(body.attestation)))
          fail(400,"invalid_bootstrap");
        const installation=body.installation_id.toLowerCase(), guest=await token.installationId(installation);
        dbResult(await quota.bootstrapBegin(guest),"ok"); // meter unauthenticated proof traffic too
        if(!await attest(installation,body.attestation))fail(403,"attestation_failed");
        dbResult(await quota.bootstrapFinish(guest),"ok");
        return json({guest_id:guest,guest_token:await token.issue(guest,now)});
      }
      const credential=req.headers.get("authorization");
      if(credentialLane(credential)!=="guest")fail(401,"guest_session_required");
      const guest=await token.verify(credential,now);
      if(!guest)fail(401,"guest_session_required");
      const caller={caller_type:"guest",id:guest};
      if(body.action==="mint"){
        const {action,...locale}=body;
        const selection=parseSession({...locale,owner:caller.id,mode:"reminder",protocol:"structured-v2",
          thinking_level:"MINIMAL",announcement_version:"native-v1"},now,true);
        const key=env("GEMINI_API_KEY")?.trim();
        if(!key)fail(503,"gemini_not_configured");
        const {model,setup}=makeSetup({...selection,guest:caller.caller_type==="guest"});
        dbResult(await quota.mint(caller.id),"ok");
        // Deliberately no refunds: timeout/lost upstream responses cannot mint twice at one cost.
        return json({token:await mintLiveEphemeralToken(request,key,now,setup),model,setup});
      }
      if(!validId(body.operation_id)||!integer(body.count,body.action==="reserve"?1:0,5))fail(400,"invalid_operation");
      const operation=body.operation_id.toLowerCase();
      if(body.action==="reserve"){
        const result=dbResult(await quota.reserve(caller.id,operation,body.count),"ok");
        if(!integer(result.granted,0,body.count))fail(503,"guest_ledger_unavailable");
        return json({granted:result.granted});
      }
      dbResult(await quota.settle(caller.id,operation,body.count),"ok");
      return json({ok:true});
    }catch(error){
      return error instanceof SessionError?json({error:error.message},error.status):json({error:"service_unavailable"},503);
    }
  };
}
