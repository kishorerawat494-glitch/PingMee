/* Quick Notes / Voice Memo module */
const NOTES_STORE_KEY='pingmee-tools-notes-v1';
function loadFeatureNotes(){try{return JSON.parse(localStorage.getItem(NOTES_STORE_KEY)||'[]');}catch{return [];}}
function saveFeatureNotes(items){try{localStorage.setItem(NOTES_STORE_KEY,JSON.stringify(items.slice(0,200)));}catch{}}
function openNotesTool(){
 const notes=loadFeatureNotes();
 sheetHtml(rcopy('Quick Notes','त्वरित नोट्स'),`
  <div class="tool-head-row">
   <span class="tool-badge">${notes.length} ${esc(rcopy('saved','सेव'))}</span>
   <button type="button" class="btn soft tool-back-btn" data-open-tools>${esc(rcopy('All tools','सभी टूल्स'))}</button>
  </div>
  <form id="featureNoteForm" class="tool-add-row">
   <input id="featureNoteInput" maxlength="240" dir="auto" placeholder="${esc(rcopy('Jot down a quick note…','कोई नोट लिखें…'))}" autocomplete="off" required>
   <button type="submit" class="btn art-primary">${layoutIcon('plus')}</button>
  </form>
  <div class="tool-list" id="featureNoteList">
   ${notes.length?notes.map((n,idx)=>`<div class="tool-item">
    <div class="exp-copy"><strong dir="auto">${esc(n.text)}</strong><small>${esc(n.date)}</small></div>
    <button type="button" class="tool-del" data-note-del="${idx}" aria-label="${esc(tCopy('Delete'))}">×</button>
   </div>`).join(''):`<p class="tool-empty">${esc(rcopy('No notes yet. Add one above.','अभी कोई नोट नहीं है। ऊपर से जोड़ें।'))}</p>`}
  </div>`);
 $('featureNoteForm').onsubmit=e=>{
  e.preventDefault();
  const text=$('featureNoteInput').value.trim();if(!text)return;
  saveFeatureNotes([{id:Date.now(),text,date:days(0)},...loadFeatureNotes()]);
  syncUtility('insert_note',{text});
  openNotesTool();
 };
 $('featureNoteList').onclick=e=>{
  const del=e.target.closest('[data-note-del]');if(!del)return;
  const list=loadFeatureNotes();list.splice(+del.dataset.noteDel,1);saveFeatureNotes(list);openNotesTool();
 };
}
