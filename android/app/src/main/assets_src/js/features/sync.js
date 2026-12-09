/* Account-isolated local utility storage; legacy keys remain untouched until explicit recovery. */
const UTILITY_LEGACY_KEYS=['pingmee-tools-expenses-v1','pingmee-tools-expense-cats-v1','pingmee-tools-expense-budget-v1','pingmee-tools-notes-v1','pingmee-tools-todos-v1','pingmee-focus-mins-v1'];
function utilityOwner(){
 if(isPreview)return 'preview';
 try{const id=String(RemindNative.utilityOwner?.()||'');return id==='guest'||/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(id)?id:'';}catch{return '';}
}
function utilityKey(base,owner=utilityOwner()){
 if(!owner||!UTILITY_LEGACY_KEYS.includes(base)||owner!==utilityOwner())throw Error('Utility account changed');
 return base+':owner:'+owner;
}
function utilitySameOwner(owner){return !!owner&&owner===utilityOwner();}
function utilitySessionLease(){
 try{return isPreview?'preview':String(RemindNative.utilitySessionLeaseV3?.()||'');}catch{return '';}
}
function utilityGuard(owner,lease=utilitySessionLease()){
 if(utilitySameOwner(owner)&&lease&&lease===utilitySessionLease())return true;
 const el=$('utilityScopeStatus')||$('expenseStatus')||$('legacyNoteStatus')||$('todoStatus')||$('focusState');
 if(el)el.textContent=rcopy('Account changed or unavailable. Reopen this tool.','खाता बदल गया या उपलब्ध नहीं है। टूल दोबारा खोलें।');
 return false;
}
function utilityLegacyNotice(){
 try{if(!UTILITY_LEGACY_KEYS.some(k=>localStorage.getItem(k)!==null))return '';}
 catch{return '';}
 return `<p class="small" role="status">${esc(rcopy('Earlier device-only utility data is preserved separately. It is not assigned to an account automatically. Recovery needs ownership verification.','पुराना डिवाइस डेटा अलग सुरक्षित है। वह किसी खाते में अपने आप नहीं जोड़ा जाएगा।'))}</p>`;
}
function isUtilityCloudId(id){return /^[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$/.test(String(id||''));}
function utilityCloudId(){
 const b=crypto.getRandomValues(new Uint8Array(16));b[6]=(b[6]&15)|64;b[8]=(b[8]&63)|128;
 const h=Array.from(b,n=>n.toString(16).padStart(2,'0')).join('');return h.slice(0,8)+'-'+h.slice(8,12)+'-'+h.slice(12,16)+'-'+h.slice(16,20)+'-'+h.slice(20);
}
function syncUtility(op,payload,owner=utilityOwner(),lease=utilitySessionLease()){
 if(isPreview||!isUtilityCloudId(owner)||!utilitySameOwner(owner)||!lease||lease!==utilitySessionLease()||typeof RemindNative.utilitySyncForOwnerLeaseV3!=='function')return false;
 if(!['insert_expense','edit_expense','delete_expense','insert_note','edit_note','delete_note'].includes(op)||!isUtilityCloudId(payload?.id))return false;
 try{return RemindNative.utilitySyncForOwnerLeaseV3(owner,lease,op,JSON.stringify(payload))===true;}catch{return false;}
}
function utilityRows(base,owner=utilityOwner()){
 const raw=localStorage.getItem(utilityKey(base,owner));
 const rows=raw===null?[]:JSON.parse(raw);
 if(!Array.isArray(rows))throw Error('Invalid utility history');
 const ids=new Set();
 for(const row of rows){
  if(!row||typeof row!=='object'||Array.isArray(row)||!['string','number'].includes(typeof row.id)||String(row.id)===''||ids.has(String(row.id)))throw Error('Invalid utility row');
  ids.add(String(row.id));
  if(row._deleted!==undefined&&typeof row._deleted!=='boolean')throw Error('Invalid deletion state');
  if(!row._deleted&&base==='pingmee-tools-expenses-v1'&&(typeof row.title!=='string'||typeof row.cat!=='string'||!Number.isFinite(Number(row.amount))||Number(row.amount)<=0||typeof row.date!=='string'||(row.currency_code!==undefined&&!/^[A-Z]{3}$/.test(String(row.currency_code)))))throw Error('Invalid expense row');
  if(!row._deleted&&base==='pingmee-tools-notes-v1'&&(typeof row.text!=='string'||typeof row.date!=='string'))throw Error('Invalid note row');
  if(row._utilityOps!==undefined){
   if(!Array.isArray(row._utilityOps)||row._utilityOps.some(m=>!m||!utilityValidOperation(m.op)||!m.payload||m.payload.id!==row.id||!isUtilityCloudId(m.payload.mutation_id)||!m.op.endsWith(base==='pingmee-tools-expenses-v1'?'expense':base==='pingmee-tools-notes-v1'?'note':'__invalid__')))throw Error('Invalid utility journal');
  }
  if(row._cloudOp!==undefined&&!utilityValidOperation(row._cloudOp))throw Error('Invalid legacy utility operation');
 }
 return rows;
}
function utilityWrite(base,rows,owner){localStorage.setItem(utilityKey(base,owner),JSON.stringify(rows));}
function utilityValidOperation(op){return ['insert_expense','edit_expense','delete_expense','insert_note','edit_note','delete_note'].includes(op);}
// Upgrade an old row journal *before* passing it across the bridge. A crash after
// native persistence must replay exactly the same UUID, never generate another.
function utilityUpgradeJournal(base,owner,rows){
 let changed=false;
 const next=rows.map(row=>{
  if(!row._cloudOp||row._utilityOps)return row;
  if(!isUtilityCloudId(row.id))throw Error('Invalid legacy journal record');
  const {_cloudOp,...rest}=row;changed=true;
  return {...rest,_utilityOps:[utilityMutation(_cloudOp,row)]};
 });
 if(changed)utilityWrite(base,next,owner);
 return next;
}
function utilityPendingOps(row){
 if(Array.isArray(row._utilityOps))return row._utilityOps;
 if(!row._cloudOp)return [];
 // Legacy journals have to be upgraded durably before they can be sent.
 throw Error('Legacy utility journal needs upgrade');
}
function utilityMutation(op,row){
 const payload={id:row.id,mutation_id:utilityCloudId()};
 if(op==='insert_note'||op==='edit_note')payload.text=row.text;
 if(op==='insert_expense'||op==='edit_expense'){
  Object.assign(payload,{title:row.title,amount:row.amount,cat:row.cat,date:row.date,currency_code:row.currency_code});
 }
 return {op,payload};
}
function utilityAddRow(base,row,kind,owner){
 try{
  const rows=utilityRows(base,owner);
  if(isUtilityCloudId(owner)&&isUtilityCloudId(row.id))row={...row,_utilityOps:[utilityMutation('insert_'+kind,row)]};
  utilityWrite(base,[row,...rows],owner);
  flushUtilityRows(base,owner);
  return true;
 }catch{return false;}
}
function utilityEditRow(base,id,patch,kind,owner){
 try{
  const rows=utilityUpgradeJournal(base,owner,utilityRows(base,owner)), row=rows.find(x=>!x._deleted&&String(x.id)===String(id));
  if(!row)return false;
  const updated={...row,...patch,id:row.id};
  if(isUtilityCloudId(owner)&&isUtilityCloudId(row.id)){
   updated._utilityOps=[...utilityPendingOps(row),utilityMutation('edit_'+kind,updated)];
   delete updated._cloudOp;
  }
  utilityWrite(base,rows.map(x=>x===row?updated:x),owner);
  flushUtilityRows(base,owner);
  return true;
 }catch{return false;}
}
function utilityDeleteRow(base,id,kind,owner){
 try{
  const rows=utilityUpgradeJournal(base,owner,utilityRows(base,owner)), row=rows.find(x=>!x._deleted&&String(x.id)===String(id));
  if(!row)return false;
  const next=rows.filter(x=>x!==row);
  if(isUtilityCloudId(owner)&&isUtilityCloudId(row.id)){
   next.unshift({id:row.id,_deleted:true,_utilityOps:[...utilityPendingOps(row),utilityMutation('delete_'+kind,row)]});
  }
  utilityWrite(base,next,owner);
  flushUtilityRows(base,owner);
  return true;
 }catch{return false;}
}
// The row and its journal share one durable localStorage write. Clear only the
// operations acknowledged by the encrypted native queue, which owns RPC retry.
function flushUtilityRows(base,owner){
 const lease=utilitySessionLease();
 if(!isUtilityCloudId(owner)||!utilitySameOwner(owner)||!lease)return;
 try{
  const rows=utilityUpgradeJournal(base,owner,utilityRows(base,owner)), next=[];
  let changed=false, attempts=0;
  for(const row of rows){
   const pending=utilityPendingOps(row);
   let accepted=0;
   while(accepted<pending.length&&attempts++<12&&syncUtility(pending[accepted].op,pending[accepted].payload,owner,lease))accepted++;
   if(!accepted){next.push(row);continue;}
   changed=true;
   const {_cloudOp,_utilityOps,...clean}=row;
   if(accepted<pending.length)next.push({...clean,_utilityOps:pending.slice(accepted)});
   else if(!row._deleted)next.push(clean);
  }
  if(changed&&lease===utilitySessionLease()&&utilitySameOwner(owner))utilityWrite(base,next,owner);
 }catch{/* Preserve the journal for the next retry. */}
}
function flushUtilityCloudPending(){
 const owner=utilityOwner();
 flushUtilityRows('pingmee-tools-expenses-v1',owner);
 flushUtilityRows('pingmee-tools-notes-v1',owner);
}
function utilityPendingNotice(base,owner){
 try{
  const status=!isPreview&&isUtilityCloudId(owner)?RemindNative.utilityQueueStatusV3?.(owner):'local';
  if(status==='held')return '<p class="small" role="status">'+esc(rcopy('Saved locally. Cloud sync awaits backend acceptance.','इस फ़ोन पर सुरक्षित है। क्लाउड सिंक अभी उपलब्ध नहीं है।'))+'</p>';
  if(status==='retrying')return '<p class="small" role="status">'+esc(rcopy('Saved on this phone. Cloud sync failed; retry pending.','इस फ़ोन पर सुरक्षित है। क्लाउड सिंक फिर होगा।'))+'</p>';
  if(status==='unavailable')return '<p class="small" role="alert">'+esc(rcopy('Cloud sync status unavailable. Local data is preserved.','क्लाउड की स्थिति उपलब्ध नहीं है।'))+'</p>';
  const waiting=utilityRows(base,owner).some(r=>r._cloudOp||utilityPendingOps(r).length)||(!isPreview&&isUtilityCloudId(owner)&&Number(RemindNative.utilityCloudQueueCount?.(owner))!==0);
  return waiting?'<p class="small" role="status">'+esc(rcopy('Saved on this phone. Cloud queue is pending.','इस फ़ोन पर सहेजा गया। क्लाउड सिंक बाकी है।'))+'</p>':'';
 }catch{return '<p class="small" role="alert">'+esc(rcopy('Utility storage or cloud status is unavailable. Existing data is preserved.','डेटा या क्लाउड की स्थिति उपलब्ध नहीं है। पुराना डेटा सुरक्षित है।'))+'</p>';}
}

const utilityRestoreRequests=new Map();
const utilityRestoreViews=new Map();
function utilityRestoreEpoch(owner){
 try{return !isPreview&&utilitySameOwner(owner)?String(RemindNative.utilitySnapshotEpochV2?.(owner)||''):'';}catch{return '';}
}
function requestUtilityRestore(base,kind,owner,onChanged){
 if(!isUtilityCloudId(owner)||!utilitySameOwner(owner)||isPreview)return;
 utilityRestoreViews.set(base,{kind,owner,onChanged});
 const epoch=utilityRestoreEpoch(owner),lease=utilitySessionLease();
 if(!epoch||!lease)return;
 try{
  const key=utilityKey(base,owner), raw=localStorage.getItem(key);
  const rows=utilityRows(base,owner);
  if(rows.some(r=>r._cloudOp||utilityPendingOps(r).length))return;
  const previous=utilityRestoreRequests.get(base);
  if(previous?.epoch===epoch&&previous.lease===lease&&previous.raw===raw&&previous.owner===owner){
   previous.onChanged=onChanged;
   return;
  }
  if(previous)clearTimeout(previous.timer);
  const request={id:utilityCloudId(),owner,kind,epoch,lease,key,raw,after:'',snapshot:null,rows:new Map(rows.map(row=>[String(row.id),row])),onChanged};
  utilityRestoreRequests.set(base,request);
  request.timer=setTimeout(()=>{if(utilityRestoreRequests.get(base)===request)utilityRestoreRequests.delete(base);},60000);
  if(!RemindNative.readUtilityV2(owner,kind,'',request.id)){
   clearTimeout(request.timer);
   utilityRestoreRequests.delete(base);
  }
 }catch{/* A restore attempt never changes local data until all pages are verified. */}
}
function utilityRestoreRow(kind,row){
 if(typeof row.updated_at!=='string'||!/^\d{4}-\d{2}-\d{2}T/.test(row.updated_at))return null;
 if(kind==='expense'){
  if(typeof row.title!=='string'||typeof row.category!=='string'||!Number.isFinite(Number(row.amount))||!/^\d{4}-\d{2}-\d{2}$/.test(row.spent_on)||!PingMeeMarket.valid(row.currency_code)||Number(row.amount)<=0||Number(row.amount)>9999999)return null;
  return {id:row.id,title:row.title,amount:Number(row.amount),cat:row.category,date:row.spent_on,currency_code:row.currency_code};
 }
 // This quick-note surface edits plain text. Other note types stay in their original surface.
 if(row.note_type!=='note'||typeof row.content!=='string'||row.content.length>500)return null;
 return {id:row.id,text:row.content,date:row.updated_at.slice(0,10)};
}
function receiveUtilityPageV2(id,owner,kind,after,page){
 const base=kind==='expense'?'pingmee-tools-expenses-v1':kind==='note'?'pingmee-tools-notes-v1':'';
 const request=utilityRestoreRequests.get(base);
 if(!request||id!==request.id||owner!==request.owner||after!==request.after)return;
 const finish=()=>{
  clearTimeout(request.timer);
  if(utilityRestoreRequests.get(base)===request)utilityRestoreRequests.delete(base);
 };
 try{
  if(utilitySessionLease()!==request.lease||utilityRestoreEpoch(owner)!==request.epoch||localStorage.getItem(request.key)!==request.raw||!Array.isArray(page?.rows)||page.rows.length>100||typeof page.snapshot_token!=='string'||!(/^[0-9a-f]{64}$/.test(page.snapshot_token))||typeof page.complete!=='boolean'||page.complete!==(page.next_cursor===null)||(request.snapshot!==null&&request.snapshot!==page.snapshot_token)){
   finish();
   return;
  }
  request.snapshot=page.snapshot_token;
  let last=after;
  for(const remote of page.rows){
   if(!isUtilityCloudId(remote?.id)||remote.id<=last||typeof remote.deleted!=='boolean'||typeof remote.updated_at!=='string'||!/^\d{4}-\d{2}-\d{2}T/.test(remote.updated_at)){finish();return;}
   last=remote.id;
   if(remote.deleted){request.rows.delete(remote.id);continue;}
   const row=utilityRestoreRow(kind,remote);
   if(!row){finish();return;}
   const local=request.rows.get(remote.id);
   // Preserve locally displayed labels/dates when the backing value is unchanged.
   if(local&&kind==='note'&&local.text===row.text)row.date=local.date||row.date;
   if(local&&kind==='expense'&&String(local.cat||'').toLowerCase().replace(/[^a-z0-9_-]+/g,'-')===row.cat)row.cat=local.cat;
   request.rows.set(remote.id,row);
  }
  if(page.next_cursor!==null){
   if(last===after||page.next_cursor!==last||page.rows.length!==100){finish();return;}
   request.after=last;
   if(!RemindNative.readUtilityV2(owner,kind,last,id))finish();
   return;
  }
  finish();
  const rows=[...request.rows.values()];
  if(JSON.stringify(rows)===JSON.stringify(JSON.parse(request.raw||'[]')))return;
  utilityWrite(base,rows,owner);
  request.onChanged?.();
 }catch{finish();}
}
if(typeof window!=='undefined'){
 let previousUtilityOwner=utilityOwner(), previousUtilityLease=utilitySessionLease();
 window.pingmeeUtilityOwnerChangedV2=()=>{
  const owner=utilityOwner(), lease=utilitySessionLease();
  if(owner===previousUtilityOwner&&lease===previousUtilityLease)return;
  previousUtilityOwner=owner;previousUtilityLease=lease;
  for(const request of utilityRestoreRequests.values())clearTimeout(request.timer);
  utilityRestoreRequests.clear();
  utilityRestoreViews.clear();
  if(typeof resetUtilityFocus==='function')resetUtilityFocus();
  if(['featureExpenseForm','featureNoteForm','featureTodoForm','focusClock','hubOpenNotes','wsHabitForm','wsLocaleForm','wsTLRows','wsRescheduleRows','fxLeft','utilityHabitsView'].some(id=>$(id)))closeSheet();
 };
 window.pingmeeUtilityPageV2=receiveUtilityPageV2;
 window.pingmeeUtilityQueueChangedV2=owner=>{
  if(!utilitySameOwner(owner))return;
  flushUtilityCloudPending();
  for(const [base,view] of utilityRestoreViews){
   if(view.owner===owner)requestUtilityRestore(base,view.kind,owner,view.onChanged);
  }
 };
}
