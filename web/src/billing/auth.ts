import {createClient,type Session} from '@supabase/supabase-js';
import type {PublicConfig} from './config';
type AccountChange=(signedIn:boolean,failed?:boolean)=>void;

// The JWT claim is used only as a local deduplication key, never as authorization.
function signInKey(session:Session){
 const part=session.access_token.split('.')[1];
 try{
  const id=JSON.parse(atob(part.replaceAll('-','+').replaceAll('_','/'))).session_id;
  if(typeof id==='string'&&/^[a-f0-9-]{36}$/i.test(id))return 'pingmee.web-sign-in.'+id;
 }catch{}
 return null;
}
export function startWebAuth(config:PublicConfig,locale:()=>string,onAccount:AccountChange){
 const client=createClient(config.origin,config.key,{auth:{flowType:'pkce',detectSessionInUrl:true,persistSession:true}});
 let active:Session|null=null;
 const attempted=new Set<string>();
 const record=(session:Session)=>{
  const key=signInKey(session);
  if(!key||attempted.has(key))return;
  try{if(localStorage.getItem(key)==='1')return;}catch{}
  attempted.add(key);
  // Run outside the Auth callback; RPC can otherwise contend with the Auth lock.
  setTimeout(()=>{
   void client.rpc('pingmee_record_sign_in_v1',{p_platform:'web',p_locale:locale(),p_client_version:null}).then(({error})=>{
    if(error){attempted.delete(key);return;}
    try{localStorage.setItem(key,'1');}catch{}
   },()=>attempted.delete(key));
  },0);
 };
 const {data:{subscription}}=client.auth.onAuthStateChange((event,session)=>{
  active=session&&!session.user.is_anonymous?session:null;
  onAccount(Boolean(active));
  if(active&&(event==='SIGNED_IN'||event==='INITIAL_SESSION'))record(active);
 });
 return {
  async toggle(){
   if(active){
    const {error}=await client.auth.signOut({scope:'local'});if(error)throw error;
   }else{
    const redirectTo=new URL('/pricing/',location.origin).href;
    const {error}=await client.auth.signInWithOAuth({provider:'google',options:{redirectTo}});
    if(error)throw error;
   }
  },
  dispose(){subscription.unsubscribe();}
 };
}
