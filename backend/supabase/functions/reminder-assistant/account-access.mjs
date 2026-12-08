const uuid=/^[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i;
export function accountAccess(env, request=fetch){
 const base=env("SUPABASE_URL")?.replace(/\/$/,""), publicKey=env("SUPABASE_ANON_KEY"), service=env("SUPABASE_SERVICE_ROLE_KEY");
 return {
  async verifyAccount(req){
   const authorization=req.headers.get("authorization")||"";
   if(!/^Bearer [\w-]+\.[\w-]+\.[\w-]+$/.test(authorization)||authorization.length>12007)return null;
   if(!base||!publicKey)throw Error("Auth unavailable");
   const response=await request(base+"/auth/v1/user",{headers:{apikey:publicKey,authorization},redirect:"error",signal:AbortSignal.timeout(4000)});
   if([400,401,403,404].includes(response.status))return null;
   if(!response.ok)throw Error("Auth unavailable");
   const user=await response.json();
   return uuid.test(user?.id)&&user.is_anonymous!==true&&typeof user.email_confirmed_at==="string"&&user.email_confirmed_at?user.id:null;
  },
  async reserve(id){
   if(!base||!service||!uuid.test(id))throw Error("Usage unavailable");
   const response=await request(base+"/rest/v1/rpc/pingmee_reserve_gemini",{method:"POST",
    headers:{apikey:service,authorization:"Bearer "+service,"content-type":"application/json"},
    body:JSON.stringify({account_id:id}),redirect:"error",signal:AbortSignal.timeout(4000)});
   if(!response.ok)throw Error("Usage unavailable");
   const allowed=await response.json();
   if(typeof allowed!=="boolean")throw Error("Invalid usage result");
   return allowed;
  }
 };
}
