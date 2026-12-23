// PingMee Build 100: server-only FCM worker. No client-provided tokens or task data.
import { serviceHeaders, serviceKey } from '../_shared/account-access.mjs';

const PROJECT = 'pingmee-d2876';
const TOKEN_URL = 'https://oauth2.googleapis.com/token';
const FCM_URL = 'https://fcm.googleapis.com/v1/projects/' + PROJECT + '/messages:send';
const encoder = new TextEncoder();
const reply = (status, body) => Response.json(body, {status, headers: {'Cache-Control':'no-store','X-Content-Type-Options':'nosniff'}});
const discardBody = message => { void message.body?.cancel().catch(() => {}); };
// A single deadline covers the entire stream, including slow partial reads.
// Never await cancellation: an uncooperative producer must not keep the request alive.
async function readBoundedJson(message, maxBytes, timeoutMs){
 if(!message.body)throw Error();
 const declared=message.headers.get("content-length");
 if(declared!==null&&(!/^\d+$/.test(declared)||Number(declared)>maxBytes)){try{void message.body.cancel().catch(()=>{});}catch{}throw Error();}
 const reader=message.body.getReader();let size=0, timer;
 const decoder=new TextDecoder("utf-8",{fatal:true});let text="";
 const deadline=new Promise((_,reject)=>{timer=setTimeout(()=>reject(Error("body_timeout")),timeoutMs);});
 try{
   for(;;){const item=await Promise.race([reader.read(),deadline]);if(item.done)break;
    size+=item.value.byteLength;if(size>maxBytes)throw Error();
    text+=decoder.decode(item.value,{stream:true});}
   return JSON.parse(text+decoder.decode());
 }finally{clearTimeout(timer);try{void reader.cancel().catch(()=>{});}catch{}}
}
// Allow HTTPS custom Supabase origins, never userinfo, paths or query strings.
function safeBase(value){
 try{const u=new URL(value);return u.protocol==="https:"&&!u.username&&!u.password&&u.pathname==="/"&&!u.search&&!u.hash?u.origin:"";}catch{return "";}
}
const b64url = bytes => btoa(String.fromCharCode(...bytes)).replace(/\+/g,'-').replace(/\//g,'_').replace(/=+$/,'');
const encode = obj => b64url(encoder.encode(JSON.stringify(obj)));
const validId = value => typeof value==='string' && /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(value);
const validDeviceToken = value => typeof value==='string' && value.length>=24 && value.length<=4096 && /^[A-Za-z0-9_:.-]+$/.test(value);
function validEvent(event) {
  return event && typeof event==='object' && validId(event.event_id) && validId(event.lease_id) &&
    typeof event.expires_at==='string' && Number.isFinite(Date.parse(event.expires_at)) &&
    event.receipt_version===2 && typeof event.already_accepted==='boolean' &&
    Array.isArray(event.tokens) && event.tokens.length<=10 && event.tokens.every(validDeviceToken);
}
async function equalSecret(a,b) {
  const [x,y] = await Promise.all([a,b].map(s=>crypto.subtle.digest('SHA-256',encoder.encode(s))));
  let diff=0; const aa=new Uint8Array(x), bb=new Uint8Array(y);
  for(let i=0;i<aa.length;i++) diff |= aa[i]^bb[i];
  return diff===0;
}
async function googleToken(raw, request) {
  const sa=JSON.parse(raw);
  if(sa.type!=='service_account'||sa.project_id!==PROJECT||typeof sa.client_email!=='string'||typeof sa.private_key!=='string') throw Error('credentials');
  const pem=sa.private_key.replace(/-----BEGIN PRIVATE KEY-----|-----END PRIVATE KEY-----|\s/g,'');
  const key=await crypto.subtle.importKey('pkcs8',Uint8Array.from(atob(pem),c=>c.charCodeAt(0)),{name:'RSASSA-PKCS1-v1_5',hash:'SHA-256'},false,['sign']);
  const now=Math.floor(Date.now()/1000);
  const unsigned=encode({alg:'RS256',typ:'JWT'})+'.'+encode({iss:sa.client_email,scope:'https://www.googleapis.com/auth/firebase.messaging',aud:TOKEN_URL,iat:now,exp:now+3600});
  const signature=await crypto.subtle.sign('RSASSA-PKCS1-v1_5',key,encoder.encode(unsigned));
  const res=await request(TOKEN_URL,{method:'POST',headers:{'Content-Type':'application/x-www-form-urlencoded'},body:new URLSearchParams({grant_type:'urn:ietf:params:oauth:grant-type:jwt-bearer',assertion:unsigned+'.'+b64url(new Uint8Array(signature))}),redirect:'error',signal:AbortSignal.timeout(10000)});
  if(!res.ok) { discardBody(res); throw Error('oauth'); }
  const data=await readBoundedJson(res,32768,10000);
  if(typeof data.access_token!=='string'||!data.access_token||data.access_token.length>16384||/[\s\u0000-\u001f\u007f-\u009f]/u.test(data.access_token)) throw Error('oauth');
  return data.access_token;
}
async function sendToken(token, accessToken, expiresAt, request) {
  const ttl=Math.min(3600,Math.floor((Date.parse(expiresAt)-Date.now())/1000));
  if(!Number.isFinite(ttl)||ttl<=0) return 'expired';
  try {
    const res=await request(FCM_URL,{method:'POST',headers:{Authorization:'Bearer '+accessToken,'Content-Type':'application/json'},body:JSON.stringify({message:{token,data:{type:'family_sync'},android:{priority:'NORMAL',ttl:ttl+'s',collapse_key:'family_sync'}}}),redirect:'error',signal:AbortSignal.timeout(10000)});
    if(res.ok) { discardBody(res); return 'accepted'; }
    if(res.status===404||res.status===400||res.status===403) {
      const data=await readBoundedJson(res,32768,10000).catch(()=>null);
      const details=data?.error?.details;
      const msg=typeof data?.error?.message==='string'?data.error.message.toLowerCase():'';
      const fcmCode=Array.isArray(details)?details.find(d=>d?.['@type']==='type.googleapis.com/google.firebase.fcm.v1.FcmError')?.errorCode:undefined;
      if((res.status===404&&fcmCode==='UNREGISTERED')||(res.status===403&&fcmCode==='SENDER_ID_MISMATCH')||(res.status===400&&fcmCode==='INVALID_ARGUMENT'&&msg.includes('registration token'))) {
        return 'invalid';
      }
    } else discardBody(res);
    return 'retry';
  }catch{return 'retry';}
}
export function makeHandler(env,request=fetch) {
  return async req=>{
    if(req.method!=='POST') return reply(405,{error:'method'});
    const expected=env('PINGMEE_FCM_WORKER_SECRET')||'';
    const supplied=req.headers.get('x-pingmee-worker-secret')||'';
    const ticket=req.headers.get('x-pingmee-scheduler-ticket')||'';
    const ticketFormat=/^[a-f0-9]{64}$/.test(ticket);
    if(ticket&&supplied) return reply(401,{error:'unauthorized'});
    if(ticket&&!ticketFormat) return reply(401,{error:'unauthorized'});
    const manual=env('PINGMEE_ALLOW_MANUAL_PUSH')==='true'&&expected.length>=32&&supplied.length<=512&&supplied.length>0&&await equalSecret(expected,supplied);
    if(!ticketFormat&&!manual) return reply(401,{error:'unauthorized'});
    const raw=env('FCM_SERVICE_ACCOUNT_JSON');
    const key=serviceKey(env), base=safeBase(env('SUPABASE_URL')||'');
    if(!raw||!key||!base) return reply(503,{error:'configuration_required'});
    async function rpc(name,args){
      const res=await request(base+'/rest/v1/rpc/'+name,{method:'POST',headers:serviceHeaders(key,{'Content-Type':'application/json'}),body:JSON.stringify(args),redirect:'error',signal:AbortSignal.timeout(10000)});
      if(!res.ok) { discardBody(res); throw Error('database_rpc'); }
      return res.status===204?null:readBoundedJson(res,131072,10000);
    }
    try {
      // A scheduler ticket is short-lived, atomically consumed and bound to its DB-assigned purpose.
      let mode='dispatch';
      if(ticketFormat){
        mode=await rpc('pingmee_redeem_push_ticket',{p_ticket:ticket});
        if(mode!=='probe'&&mode!=='dispatch') return reply(401,{error:'unauthorized'});
      }
      // Obtain OAuth credentials before leasing any queue work.
      const token=await googleToken(raw,request);
      // A probe never claims work or sends a push.
      if(mode==='probe') return reply(200,{firebase_oauth:'verified',notification_sent:false});
      const events=await rpc('pingmee_claim_assignment_push_v2',{p_limit:1});
      if(!Array.isArray(events)||events.length>1) throw Error('queue_contract');
      if(!events.length) return reply(200,{processed:0});
      const event=events[0];
      if(!validEvent(event)) throw Error('queue_contract');
      const uniqueTokens=[...new Set(event.tokens)];
      const outcomes=await Promise.all(uniqueTokens.map(async device=>{
        let authorized;
        try{authorized=await rpc('pingmee_authorize_family_push_device_ws02',{p_event:event.event_id,p_lease:event.lease_id,p_token:device});}catch{return 'retry';}
        if(authorized!==true)return authorized===false?'skipped':'retry';
        const outcome=await sendToken(device,token,event.expires_at,request);
        if(outcome==='accepted'||outcome==='invalid') {try{const ok=await rpc('pingmee_record_family_push_device_result_ws02',{p_event:event.event_id,p_lease:event.lease_id,p_token:device,p_outcome:outcome});if(ok!==true)return 'retry';}catch{return 'retry';}}
        return outcome;
      }));
      // A negative preflight can mean a token rotated after claim. Re-lease rather than
      // finalize while the current device set is unknown. SQL rechecks eligibility and caps retries.
      const result=(outcomes.includes('retry')||outcomes.includes('skipped'))?'retry':(outcomes.includes('accepted')||event.already_accepted)?'fcm_accepted':'failed';
      const recorded=await rpc('pingmee_record_family_push_result',{p_event:event.event_id,p_lease:event.lease_id,p_outcome:result});
      if(recorded!==true) return reply(409,{error:'lease_not_recorded'});
      return reply(200,{processed:1,outcome:result});
    }catch{return reply(503,{error:'dispatch_unavailable'});}
  };
}
if(typeof Deno!=='undefined' && import.meta.main) Deno.serve(makeHandler(name=>Deno.env.get(name)));
