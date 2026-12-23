const uuid=/^[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i;
/** Credential format routing only; the corresponding lane still authenticates it. */
export function credentialLane(authorization){
 if(typeof authorization!=="string"||authorization.length>12007)return null;
 if(/^Bearer pmg1_[A-Za-z0-9_-]{32}\.[A-Za-z0-9_-]{43}$/.test(authorization))return "guest";
 return /^Bearer [\w-]+\.[\w-]+\.[\w-]+$/.test(authorization)?"verified":null;
}
/** Resolve the server-only Supabase key, preferring JSON `SUPABASE_SECRET_KEYS.default`. */
export function serviceKey(env){
 const raw=env("SUPABASE_SECRET_KEYS");
 if(raw){
  try{
   const key=JSON.parse(raw)?.default;
   if(typeof key==="string"&&key.startsWith("sb_secret_"))return key;
  }catch{}
 }
 return env("SUPABASE_SERVICE_ROLE_KEY")||"";
}
/** Build Supabase REST/RPC headers; omit Bearer Authorization for `sb_secret_` keys. */
export function serviceHeaders(key, extra={}){
 const headers={apikey:key,...extra};
 if(typeof key==="string"&&key&&!key.startsWith("sb_secret_"))headers.authorization="Bearer "+key;
 return headers;
}
export function accountAccess(env, request=fetch){
 const base=env("SUPABASE_URL")?.replace(/\/$/,""), publicKey=env("SUPABASE_ANON_KEY"), service=serviceKey(env);
 return {
  async verifyAccount(req, { allowAnonymousSpeak = false, onVerified = () => {}, onAnonymous = () => {} } = {}){
   const authorization=req.headers.get("authorization")||"";
   if(credentialLane(authorization)!=="verified")return null;
   if(!base||!publicKey)throw Error("Auth unavailable");
   const response=await request(base+"/auth/v1/user",{headers:{apikey:publicKey,authorization},redirect:"error",signal:AbortSignal.timeout(4000)});
   if([400,401,403,404].includes(response.status)){void response.body?.cancel().catch(()=>{});return null;}
   if(!response.ok){void response.body?.cancel().catch(()=>{});throw Error("Auth unavailable");}
   const user=await response.json();
   if(allowAnonymousSpeak && user?.is_anonymous===true && uuid.test(user.id)){
    onAnonymous(user.created_at);
    return user.id;
   }
   if(!uuid.test(user?.id)||user.is_anonymous===true||typeof user.email_confirmed_at!=="string"||!user.email_confirmed_at)return null;
   onVerified();
   return user.id;
  },
  async reserve(id){
   if(!base||!service||!uuid.test(id))throw Error("Usage unavailable");
   const response=await request(base+"/rest/v1/rpc/pingmee_reserve_gemini",{method:"POST",
    headers:serviceHeaders(service,{"content-type":"application/json"}),
    body:JSON.stringify({account_id:id}),redirect:"error",signal:AbortSignal.timeout(4000)});
   if(!response.ok){void response.body?.cancel().catch(()=>{});throw Error("Usage unavailable");}
   const allowed=await response.json();
   if(typeof allowed!=="boolean")throw Error("Invalid usage result");
   return allowed;
  }
 };
}
