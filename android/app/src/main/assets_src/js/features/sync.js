/* Background Supabase REST sync for Utilities (004_utilities_and_habits.sql) */
function syncUtility(op,payload){
 if(isPreview||!authState().signedIn||typeof RemindNative.utilitySync!=='function')return;
 try{RemindNative.utilitySync(op,JSON.stringify(payload));}catch{}
}
