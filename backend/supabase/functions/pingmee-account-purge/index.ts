import { createClient } from "npm:@supabase/supabase-js@2.109.0";
import { purgeHandler } from "./core.mjs";
const admin = createClient(Deno.env.get("SUPABASE_URL")!,Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!,{
  auth:{persistSession:false,autoRefreshToken:false},
  global:{fetch:(url,init)=>fetch(url,{...init,signal:AbortSignal.timeout(5000)})},
});
Deno.serve(purgeHandler({
  secret:Deno.env.get("PINGMEE_ACCOUNT_PURGE_OPERATOR_SECRET"),
  prepare:async(id:string,transfers:Record<string,string>,lease:string)=>{
    const {data,error}=await admin.rpc("pingmee_prepare_account_purge",{p_request:id,p_transfers:transfers,p_lease:lease});
    if(error)throw error;
    return data;
  },
  remove:async(bucket:string,paths:string[])=>{
    const {error}=await admin.storage.from(bucket).remove(paths);
    if(error)throw error;
  },
  deleteAuth:async(actor:string)=>{
    const {error}=await admin.auth.admin.deleteUser(actor,false);
    if(error)throw error;
  },
}));
