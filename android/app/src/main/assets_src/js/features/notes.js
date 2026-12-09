/* Quick Notes / Voice Memo module */
const NOTES_STORE_KEY='pingmee-tools-notes-v1';
function readFeatureNotes(){return utilityRows(NOTES_STORE_KEY);}
function loadFeatureNotes(){try{return readFeatureNotes().filter(x=>!x._deleted);}catch{return [];}}
function saveFeatureNotes(items){try{readFeatureNotes();localStorage.setItem(utilityKey(NOTES_STORE_KEY),JSON.stringify(items));return true;}catch{return false;}}
function legacyNoteError(){const el=$('legacyNoteStatus');if(el)el.textContent=rcopy('Could not save on this device. Previous notes are unchanged. Free storage and try again.','नोट सेव नहीं हुआ। पुराने नोट सुरक्षित हैं। जगह खाली करके फिर कोशिश करें।');}
function openNotesTool(editId='',restore=true){
 if(typeof editId!=='string')editId='';
 const owner=utilityOwner(),lease=utilitySessionLease();flushUtilityRows(NOTES_STORE_KEY,owner);
 const notes=loadFeatureNotes();
 const editing=editId?notes.find(note=>String(note.id)===editId):null;
 sheetHtml(rcopy('Quick Notes','त्वरित नोट्स'),`
  <div class="tool-head-row">
   <span class="tool-badge">${notes.length} ${esc(rcopy('saved','सेव'))}</span>
   <button type="button" class="btn soft tool-back-btn" data-open-tools>${esc(rcopy('All tools','सभी टूल्स'))}</button>
  </div>
  <form id="featureNoteForm" class="tool-add-row">
   <input id="featureNoteInput" maxlength="240" dir="auto" aria-label="${esc(rcopy('Note','नोट'))}" placeholder="${esc(rcopy('Jot down a quick note…','कोई नोट लिखें…'))}" value="${esc(editing?.text||'')}" autocomplete="off" required>
   <button type="submit" class="btn art-primary" aria-label="${esc(tCopy(editing?'Save':'Add'))}">${editing?esc(tCopy('Save')):layoutIcon('plus')}</button>
  </form>
  ${editing?`<button type="button" class="btn soft" id="cancelNoteEdit">${esc(tCopy('Cancel'))}</button>`:''}
  <p id="legacyNoteStatus" class="message" role="alert"></p>${utilityLegacyNotice()}${utilityPendingNotice(NOTES_STORE_KEY,owner)}
  <div class="tool-list" id="featureNoteList">
   ${notes.length?notes.map(n=>`<div class="tool-item">
    <div class="exp-copy"><strong dir="auto">${esc(n.text)}</strong><small>${esc(n.date)}</small></div>
    <button type="button" class="btn soft tool-back-btn" data-note-edit="${esc(n.id)}">${esc(tCopy('Edit'))}</button>
    <button type="button" class="tool-del" data-note-del="${esc(n.id)}" aria-label="${esc(tCopy('Delete'))}">×</button>
   </div>`).join(''):`<p class="tool-empty">${esc(rcopy('No notes yet. Add one above.','अभी कोई नोट नहीं है। ऊपर से जोड़ें।'))}</p>`}
  </div>`);
 const form=$('featureNoteForm');
 if(editing)$('cancelNoteEdit').onclick=()=>{if(utilityGuard(owner,lease))openNotesTool('',false);};
 form.onsubmit=e=>{
  e.preventDefault();if(!utilityGuard(owner,lease))return;
  const text=$('featureNoteInput').value.trim();if(!text)return;
  if(editing){
   if(!utilityEditRow(NOTES_STORE_KEY,editId,{text},'note',owner)){legacyNoteError();return;}
   openNotesTool('',false);
   return;
  }
  let id;try{id=utilityCloudId();}catch{legacyNoteError();return;}
  if(!utilityAddRow(NOTES_STORE_KEY,{id,text,date:days(0)},'note',owner)){legacyNoteError();return;}
  openNotesTool('',false);
 };
 $('featureNoteList').onclick=e=>{
  const edit=e.target.closest('[data-note-edit]'),del=e.target.closest('[data-note-del]');
  if((!edit&&!del)||!utilityGuard(owner,lease))return;
  if(edit){
   openNotesTool(String(edit.dataset.noteEdit),false);
   $('featureNoteInput').focus();
   return;
  }
  const id=String(del.dataset.noteDel);
  if(!utilityDeleteRow(NOTES_STORE_KEY,id,'note',owner)){legacyNoteError();return;}
  openNotesTool(id===editId?'':editId,false);
 };
 if(restore)requestUtilityRestore(NOTES_STORE_KEY,'note',owner,()=>{
  if($('featureNoteForm')!==form||!utilityGuard(owner,lease)||$('featureNoteInput').value||document.activeElement?.closest('#panel'))return;
  openNotesTool('',false);
 });
}
