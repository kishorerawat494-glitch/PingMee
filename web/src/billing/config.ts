export function readPublicConfig(vars:Record<string,string|undefined>){
 const key=(vars.VITE_SUPABASE_PUBLISHABLE_KEY||vars.VITE_SUPABASE_ANON_KEY||'').trim();
 if(!key||key.length>4096)return null;
 // Never accept an sb_secret key or a legacy JWT with service permissions.
 let legacy=false;
 if(!/^sb_publishable_[a-zA-Z0-9_-]+$/.test(key)){
  const jwt=key.split('.');
  if(jwt.length!==3||!jwt.every(part=>/^[A-Za-z0-9_-]+$/.test(part)))return null;
  try{
   if(JSON.parse(atob(jwt[1].replaceAll('-','+').replaceAll('_','/'))).role!=='anon')return null;
   legacy=true;
  }catch{return null;}
 }
 try{
  const url=new URL(vars.VITE_SUPABASE_URL??'');
  const loopback=['localhost','127.0.0.1','[::1]'].includes(url.hostname);
  if(!/^[a-z0-9.:-]+$/i.test(url.hostname)&&!loopback)return null;
  if(!(url.protocol==='https:'||(loopback&&url.protocol==='http:'))||url.username||url.password||url.pathname!=='/'||url.search||url.hash)return null;
  return {origin:url.origin,key,legacy,signIn:vars.VITE_PINGMEE_WEB_SIGN_IN==='true'};
 }catch{return null;}
}
export type PublicConfig=NonNullable<ReturnType<typeof readPublicConfig>>;
