import {parseCatalog,fallbackCatalog,type Catalog} from './catalog';
import type {PublicConfig} from './config';
export async function loadCatalog(config:PublicConfig|null,transport:typeof fetch=fetch):Promise<Catalog>{
 if(!config)return fallbackCatalog;
 try{
  const res=await transport(config.origin+'/rest/v1/rpc/pingmee_get_billing_catalog_v1',{
   method:'POST',headers:{apikey:config.key,Accept:'application/json','Content-Type':'application/json',...(config.legacy?{Authorization:'Bearer '+config.key}:{})},
   body:'{}',signal:AbortSignal.timeout(5000),
  });
  if(!res.ok)return fallbackCatalog;
  return parseCatalog(await res.json())??fallbackCatalog;
 }catch{return fallbackCatalog;}
}
