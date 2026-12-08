/* Private notes and to-do lists, optionally linked to a personal reminder. */
const NOTES_STORE_KEY='pingmee-tools-notes-v1';
function featureNotesKey(){const uid=authState().accountKey;return isUtilityCloudId(uid)?NOTES_STORE_KEY+'-'+uid:NOTES_STORE_KEY;}
function loadFeatureNotes(){try{const rows=JSON.parse(localStorage.getItem(featureNotesKey())||'[]');return Array.isArray(rows)?rows:[];}catch{return [];}}
function saveFeatureNotes(items){try{localStorage.setItem(featureNotesKey(),JSON.stringify(items.slice(0,200)));}catch{}}
function noteItems(n){return Array.isArray(n?.checklist_items)?n.checklist_items:[];}
const noteName=n=>n?.title||n?.text||rcopy('To-do list','कामों की सूची');
function persistFeatureNote(note){
 const list=loadFeatureNotes(),i=list.findIndex(n=>n.id===note.id);
 if(i<0)list.unshift(note);else list[i]=note;
 saveFeatureNotes(list);
 syncUtility('save_quick_note',{id:note.id,title:note.title||null,content:note.text||null,note_type:note.note_type||'note',
  checklist_items:note.checklist_items||null,is_pinned:!!note.is_pinned,reminder_id:note.reminder_id||null});
}
let quickNotesFilter='all', quickNotesQuery='';
function quickNoteCard(n){
 const rows=noteItems(n), isList=n.note_type==='checklist', checked=rows.filter(x=>x.is_done).length;
 const linked=n.reminder_id?(tasks||[]).find(t=>t.cloudId===n.reminder_id):null;
 const type=isList?rcopy('Checklist','चेकलिस्ट'):rcopy('Note','नोट');
 const count=isList?rcopy(checked+' of '+rows.length+' done',checked+' / '+rows.length+' पूरे'):'';
 const title=n.title?.trim()||(isList?rcopy('Untitled checklist','बिना शीर्षक की चेकलिस्ट'):rcopy('Untitled note','बिना शीर्षक का नोट'));
 return `<article class="qn-card" data-note-card="${esc(n.id)}">
 <div class="qn-card-head"><button type="button" class="qn-open" data-note-open="${esc(n.id)}">
 <span class="qn-card-icon" aria-hidden="true">${layoutIcon(isList?'tasks':'edit')}</span>
 <span class="qn-title"><strong dir="auto">${esc(title)}</strong><small>${esc(type)}${count?' · '+esc(count):''}</small></span></button>
 <button type="button" class="qn-pin" data-note-pin="${esc(n.id)}" aria-pressed="${!!n.is_pinned}" aria-label="${esc(n.is_pinned?rcopy('Unpin note','पिन हटाएँ'):rcopy('Pin note','नोट पिन करें'))}">
 <svg viewBox="0 0 24 24" aria-hidden="true" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round"><path d="m16 3 5 5-3 1-2 3 .3 4.5L7 7.2 11.5 7 15 5.5 16 3ZM10.8 13.2l-6.3 6.3"/></svg></button></div>
 ${isList?`<ul class="qn-items">${rows.slice(0,3).map(x=>`<li><label><input type="checkbox" data-note-item="${esc(x.id)}" ${x.is_done?'checked':''}><span dir="auto">${esc(x.text)}</span></label></li>`).join('')}</ul>
 ${rows.length>3?`<button type="button" class="qn-more" data-note-open="${esc(n.id)}">${esc(rcopy('View all '+rows.length+' items','सभी आइटम देखें'))}</button>`:''}`:
 `<p class="qn-text" dir="auto">${esc(n.text||'')}</p>`}
 <footer class="qn-footer">${n.reminder_id?`<span class="qn-linked" title="${esc(linked?.title||'')}">${layoutIcon('bell')}${esc(linked?.title||rcopy('Linked reminder','जुड़ा रिमाइंडर'))}</span>`:''}
 <button type="button" class="qn-link" data-note-remind="${esc(n.id)}">${layoutIcon('clock')}${esc(n.reminder_id?rcopy('Reminder options','रिमाइंडर विकल्प'):rcopy('Remind me','रिमाइंडर लगाएँ'))}</button></footer></article>`;
}
function openNotesTool(){
 const filters=[['all',rcopy('All','सभी')],['note',rcopy('Notes','नोट्स')],['checklist',rcopy('Checklists','चेकलिस्ट')]];
 sheetHtml(rcopy('Quick Notes','त्वरित नोट्स'),`
 <section class="qn-screen">
 <div class="qn-actions"><button type="button" class="btn art-primary" id="newPlainNote">${layoutIcon('edit')}${esc(rcopy('New note','नया नोट'))}</button>
 <button type="button" class="btn soft" id="newTodoNote">${layoutIcon('tasks')}${esc(rcopy('New checklist','नई चेकलिस्ट'))}</button></div>
 <div class="qn-search">${layoutIcon('search')}<input id="featureNoteSearch" type="search" aria-label="${esc(rcopy('Search notes','नोट खोजें'))}" placeholder="${esc(rcopy('Search notes and items','नोट और आइटम खोजें'))}" value="${esc(quickNotesQuery)}"></div>
 <div class="qn-filters" role="group" aria-label="${esc(rcopy('Filter notes','नोट फ़िल्टर करें'))}">${filters.map(([k,t])=>`<button type="button" class="btn soft" data-note-filter="${k}" aria-pressed="${quickNotesFilter===k}">${esc(t)}</button>`).join('')}</div>
 <div id="featureNoteList" class="qn-list"></div>
 <p id="qnStatus" class="qn-sr" role="status"></p></section>`);
 const box=$('featureNoteList');
 const renderNotes=()=>{
  const query=quickNotesQuery.trim().toLocaleLowerCase();
  const rows=loadFeatureNotes().filter(n=>{
    const type=n.note_type==='checklist'?'checklist':'note';
    return (quickNotesFilter==='all'||type===quickNotesFilter)&&[n.title,n.text,...noteItems(n).map(x=>x.text)].filter(Boolean).join(' ').toLocaleLowerCase().includes(query);
  });
  const pinned=rows.filter(n=>n.is_pinned), rest=rows.filter(n=>!n.is_pinned);
  const group=(label,entries)=>entries.length?`<section class="qn-group"><h3>${esc(label)}</h3>${entries.map(quickNoteCard).join('')}</section>`:'';
  if(!rows.length){
   const found=!!query||loadFeatureNotes().length>0;
   box.innerHTML=`<div class="qn-empty">${layoutIcon(found?'search':'edit')}<h3>${esc(found?rcopy('No matches','कुछ नहीं मिला'):rcopy('Start with a note','पहला नोट लिखें'))}</h3><p>${esc(found?rcopy('Try another search or filter.','दूसरा शब्द या फ़िल्टर आज़माएँ।'):rcopy('Write an idea or make a list you can check off.','कोई विचार लिखें या कामों की सूची बनाएँ।'))}</p>
   ${found?'':`<button type="button" class="btn soft" id="qnExample">${esc(rcopy('Start a shopping list','खरीदारी की सूची बनाएँ'))}</button>`}</div>`;
   if($('qnExample'))$('qnExample').onclick=()=>openFeatureNoteEditor('checklist',null,{title:rcopy('Shopping list','खरीदारी की सूची')});
  }else box.innerHTML=group(rcopy('Pinned','पिन किए गए'),pinned)+group(pinned.length?rcopy('Other notes','बाकी नोट्स'):rcopy('Your notes','आपके नोट्स'),rest);
 };
 $('featureNoteSearch').oninput=e=>{quickNotesQuery=e.target.value;renderNotes();};
 for(const chip of $('panel').querySelectorAll('[data-note-filter]'))chip.onclick=()=>{
  quickNotesFilter=chip.dataset.noteFilter;
  for(const x of $('panel').querySelectorAll('[data-note-filter]'))x.setAttribute('aria-pressed',String(x===chip));
  renderNotes();
 };
 $('newPlainNote').onclick=()=>openFeatureNoteEditor('note');
 $('newTodoNote').onclick=()=>openFeatureNoteEditor('checklist');
 box.onclick=e=>{
  const btn=e.target.closest('[data-note-open],[data-note-pin],[data-note-remind]');
  if(!btn)return;
  const n=loadFeatureNotes().find(v=>String(v.id)===(btn.dataset.noteOpen||btn.dataset.notePin||btn.dataset.noteRemind));
  if(!n)return;
  if(btn.dataset.noteOpen)openFeatureNoteEditor(n.note_type||'note',n);
  if(btn.dataset.noteRemind)openFeatureNoteLink(n);
  if(btn.dataset.notePin){
   persistFeatureNote({...n,is_pinned:!n.is_pinned});renderNotes();
   [...box.querySelectorAll('[data-note-pin]')].find(x=>x.dataset.notePin===String(n.id))?.focus({preventScroll:true});
   $('qnStatus').textContent=n.is_pinned?rcopy('Unpinned','पिन हटाया'):rcopy('Pinned','पिन किया');
  }
 };
 box.onchange=e=>{
  const input=e.target;if(!input.dataset.noteItem)return;
  const id=input.closest('[data-note-card]')?.dataset.noteCard;
  const n=loadFeatureNotes().find(v=>String(v.id)===id);if(!n)return;
  persistFeatureNote({...n,checklist_items:noteItems(n).map(x=>String(x.id)===input.dataset.noteItem?{...x,is_done:input.checked}:x)});
  renderNotes();[...box.querySelectorAll('[data-note-item]')].find(x=>x.closest('[data-note-card]')?.dataset.noteCard===id&&x.dataset.noteItem===input.dataset.noteItem)?.focus({preventScroll:true});
 };
 renderNotes();
}
function openFeatureNoteEditor(type,previous,prefill={}){
 const note=previous||prefill,items=noteItems(note);
 sheetHtml(esc(type==='checklist'?rcopy(previous?'Edit checklist':'New checklist',previous?'चेकलिस्ट बदलें':'नई चेकलिस्ट'):rcopy(previous?'Edit note':'New note',previous?'नोट बदलें':'नया नोट')),`
 <form id="quickNoteEditor" class="qn-editor">
 <button type="button" class="qn-back" id="quickNoteBack">← ${esc(rcopy('Quick Notes','त्वरित नोट्स'))}</button>
  <label for="quickNoteTitle">${esc(rcopy('Title (optional)','शीर्षक (वैकल्पिक)'))}</label><input id="quickNoteTitle" maxlength="120" value="${esc(note.title||'')}">
  ${type==='checklist'?'<div id="quickNoteItems"></div><button type="button" class="btn soft" id="quickNoteAddItem">+ Item</button>':`<label for="quickNoteBody">${esc(rcopy('Note','नोट'))}</label><textarea id="quickNoteBody" maxlength="500" required dir="auto" placeholder="${esc(rcopy('Write a note…','नोट लिखें…'))}">${esc(note.text||'')}</textarea>`}
  <label class="qn-editor-pin"><input type="checkbox" id="quickNotePinned" ${note.is_pinned?'checked':''}> ${esc(rcopy('Pin note','नोट पिन करें'))}</label>
  <p id="quickNoteError" class="message" role="alert"></p>
  <div class="buttons"><button type="submit" class="btn art-primary">${esc(rcopy('Save','सेव करें'))}</button>
  ${previous?'<button type="button" id="quickNoteReminder" class="btn soft">Remind me</button><button type="button" id="quickNoteDelete" class="btn soft">Delete</button>':''}</div>
 </form>`);
 $('quickNoteBack').onclick=openNotesTool;
 const addItem=(item={},focus=false)=>{
  const box=$('quickNoteItems');if(box.children.length>=30)return;
  const row=document.createElement('div');row.className='qn-edit-item';row.dataset.quickItemId=isUtilityCloudId(item.id)?item.id:utilityCloudId();
  row.innerHTML=`<input type="checkbox" aria-label="Item done" ${item.is_done?'checked':''}><input class="quick-item-text" aria-label="${esc(rcopy('Checklist item','चेकलिस्ट आइटम'))}" type="text" maxlength="160" value="${esc(item.text||'')}" placeholder="${esc(rcopy('Add an item','आइटम जोड़ें'))}"><button type="button" class="btn soft" aria-label="Remove item">×</button>`;
  row.querySelector('button').onclick=()=>row.remove();box.append(row);if(focus)row.querySelector('.quick-item-text').focus();
 };
 if(type==='checklist'){(items.length?items:[{}]).forEach(addItem);$('quickNoteAddItem').onclick=()=>addItem({},true);}
 const save=()=>{
  const parts=type==='checklist'?[...$('quickNoteItems').children].map(row=>({id:row.dataset.quickItemId,text:row.querySelector('.quick-item-text').value.trim(),is_done:row.querySelector('input[type=checkbox]').checked})).filter(x=>x.text):null;
  const body=type==='note'?$('quickNoteBody').value.trim():'';
  if(type==='note'?!body:!parts?.length){$('quickNoteError').textContent=rcopy('Add something before saving.','सेव करने से पहले कुछ लिखें।');return null;}
  if(previous&&!isUtilityCloudId(previous.id))saveFeatureNotes(loadFeatureNotes().filter(n=>n.id!==previous.id));
  const n={...note,id:isUtilityCloudId(note.id)?note.id:utilityCloudId(),title:$('quickNoteTitle').value.trim(),text:body,note_type:type,
   checklist_items:parts,is_pinned:$('quickNotePinned').checked,date:note.date||days(0)};
  persistFeatureNote(n);return n;
 };
 $('quickNoteEditor').onsubmit=e=>{e.preventDefault();if(save())openNotesTool();};
 if(previous){
  $('quickNoteReminder').onclick=()=>{const saved=save();if(saved)openFeatureNoteLink(saved);};
  $('quickNoteDelete').onclick=()=>{saveFeatureNotes(loadFeatureNotes().filter(n=>n.id!==note.id));if(isUtilityCloudId(note.id))syncUtility('delete_note',{id:note.id});openNotesTool();};
 }
}
function openFeatureNoteLink(note){
 const active=(tasks||[]).filter(t=>!t.done&&isUtilityCloudId(t.cloudId));
 sheetHtml(esc(rcopy('Remind me','रिमाइंडर लगाएँ')),`
 <div class="qn-link-editor"><button type="button" class="qn-back" id="quickNoteLinkBack">← ${esc(rcopy('Quick Notes','त्वरित नोट्स'))}</button>
 <div class="qn-link-context"><strong dir="auto">${esc(noteName(note))}</strong><small>${esc(rcopy('Keep one note and attach it to a reminder.','एक ही नोट रखें और उसे रिमाइंडर से जोड़ें।'))}</small></div>
 <label for="quickNoteTask">${esc(rcopy('Link to existing task','मौजूदा टास्क से जोड़ें'))}</label>
 <select id="quickNoteTask"><option value="">${esc(rcopy('Choose a task','टास्क चुनें'))}</option>
 ${active.map(t=>`<option value="${esc(t.cloudId)}" ${note.reminder_id===t.cloudId?'selected':''}>${esc(t.title+' · '+t.date)}</option>`).join('')}</select>
 <div class="buttons"><button type="button" class="btn" id="quickNoteLink">${esc(rcopy('Link to task','टास्क से जोड़ें'))}</button><button type="button" class="btn soft" id="quickNoteCreateReminder">${esc(rcopy('Create reminder','रिमाइंडर बनाएँ'))}</button>
 ${note.reminder_id?`<button type="button" class="btn soft" id="quickNoteUnlink">${esc(rcopy('Unlink','लिंक हटाएँ'))}</button>`:''}</div></div>`);
 $('quickNoteLinkBack').onclick=openNotesTool;
 const updateLink=()=>{ $('quickNoteLink').disabled=!$('quickNoteTask').value; };
 $('quickNoteTask').onchange=updateLink;updateLink();
 $('quickNoteLink').onclick=()=>{const id=$('quickNoteTask').value;if(id){persistFeatureNote({...note,reminder_id:id});openNotesTool();}};
 $('quickNoteCreateReminder').onclick=()=>taskForm({title:String(noteName(note)).slice(0,120),linkedNoteId:note.id});
 if($('quickNoteUnlink'))$('quickNoteUnlink').onclick=()=>{persistFeatureNote({...note,reminder_id:null});openNotesTool();};
}
function attachSavedQuickNote(noteId,task){
 const note=loadFeatureNotes().find(n=>n.id===noteId);
 if(note&&isUtilityCloudId(task?.cloudId))persistFeatureNote({...note,reminder_id:task.cloudId});
}
function linkedQuickNotesMarkup(cloudId){
 if(!isUtilityCloudId(cloudId))return '';
 const notes=loadFeatureNotes().filter(n=>n.reminder_id===cloudId);
 if(!notes.length)return '';
 return `<section class="tool-list"><h4>${esc(rcopy('Linked notes','जुड़े हुए नोट्स'))}</h4>${notes.map(n=>`<div class="tool-item"><div class="exp-copy"><strong>${esc(noteName(n))}</strong>
 ${n.note_type==='checklist'?noteItems(n).map(x=>`<label><input type="checkbox" data-linked-note="${esc(n.id)}" data-linked-item="${esc(x.id)}" ${x.is_done?'checked':''}> ${esc(x.text)}</label>`).join(''):`<p>${esc(n.text||'')}</p>`}</div></div>`).join('')}</section>`;
}
function bindLinkedQuickNotes(){
 for(const box of $('panel').querySelectorAll('[data-linked-item]'))box.onchange=()=>{
  const n=loadFeatureNotes().find(v=>v.id===box.dataset.linkedNote);
  if(n)persistFeatureNote({...n,checklist_items:noteItems(n).map(i=>i.id===box.dataset.linkedItem?{...i,is_done:box.checked}:i)});
 };
}
