/* Background Supabase REST sync for Utilities (004_utilities_and_habits.sql) */
function syncUtility(op,payload){
 if(isPreview||!(authState().signedIn||authState().accountKey)||typeof RemindNative.utilitySync!=='function')return;
 try{RemindNative.utilitySync(op,JSON.stringify(payload));}catch{}
}

function utilityCloudId(){
 const b=crypto.getRandomValues(new Uint8Array(16)); b[6]=(b[6]&15)|64; b[8]=(b[8]&63)|128;
 const h=Array.from(b,n=>n.toString(16).padStart(2,'0')).join('');
 return h.slice(0,8)+'-'+h.slice(8,12)+'-'+h.slice(12,16)+'-'+h.slice(16,20)+'-'+h.slice(20);
}
function isUtilityCloudId(id){return /^[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$/.test(String(id||''));}
