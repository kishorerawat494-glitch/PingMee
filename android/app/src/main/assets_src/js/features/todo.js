/* Quick Todo List module */
const TODO_STORE_KEY='pingmee-tools-todos-v1';
function readFeatureTodos(){const rows=utilityRows(TODO_STORE_KEY);if(rows.some(r=>typeof r.title!=='string'||typeof r.done!=='boolean'))throw Error('Invalid todo history');return rows;}
function loadFeatureTodos(){try{return readFeatureTodos();}catch{return [];}}
function saveFeatureTodos(items){try{readFeatureTodos();if(!Array.isArray(items)||items.some(r=>!r||typeof r.title!=='string'||typeof r.done!=='boolean'))return false;localStorage.setItem(utilityKey(TODO_STORE_KEY),JSON.stringify(items));return true;}catch{return false;}}
function todoError(){const el=$('todoStatus');if(el)el.textContent=rcopy('Could not save. Previous todos are unchanged.','सेव नहीं हुआ। पुराने काम सुरक्षित हैं।');}
function openTodoTool(){
 const owner=utilityOwner(),lease=utilitySessionLease();
 const items=loadFeatureTodos();
 const pending=items.filter(x=>!x.done).length;
 sheetHtml(rcopy('Todo List','टू-डू लिस्ट'),`
  <div class="tool-head-row">
   <span class="tool-badge">${pending} ${esc(rcopy('pending','बाकी'))}</span>
   <button type="button" class="btn soft tool-back-btn" data-open-tools>${esc(rcopy('All tools','सभी टूल्स'))}</button>
  </div>
  <form id="featureTodoForm" class="tool-add-row">
   <input id="featureTodoInput" maxlength="120" dir="auto" placeholder="${esc(rcopy('Add a quick todo…','नया काम जोड़ें…'))}" autocomplete="off" required>
   <button type="submit" class="btn art-primary">${layoutIcon('plus')}</button>
  </form>
  <p id="todoStatus" role="alert" class="message"></p>${utilityLegacyNotice()}
  <div class="tool-list" id="featureTodoList">
   ${items.length?items.map((it,idx)=>`<div class="tool-item ${it.done?'is-done':''}">
    <button type="button" class="tool-check" data-todo-toggle="${esc(it.id)}" aria-label="${esc(rcopy('Toggle done','पूरा चिह्नित करें'))}">${it.done?layoutIcon('check'):''}</button>
    <span class="tool-item-title" dir="auto">${esc(it.title)}</span>
    <button type="button" class="tool-del" data-todo-del="${esc(it.id)}" aria-label="${esc(tCopy('Delete'))}">×</button>
   </div>`).join(''):`<p class="tool-empty">${esc(rcopy('No todos yet. Add one above.','अभी कोई काम नहीं है। ऊपर से जोड़ें।'))}</p>`}
  </div>`);
 $('featureTodoForm').onsubmit=e=>{
  e.preventDefault();if(!utilityGuard(owner,lease))return;
  const title=$('featureTodoInput').value.trim();if(!title)return;
  let next;try{next=[{id:utilityCloudId(),title,done:false},...readFeatureTodos()];}catch{todoError();return;}
  if(!saveFeatureTodos(next)){todoError();return;}openTodoTool();
 };
 $('featureTodoList').onclick=e=>{
  if(!utilityGuard(owner,lease))return;
  const tog=e.target.closest('[data-todo-toggle]');
  if(tog){const list=loadFeatureTodos(),i=list.findIndex(it=>String(it.id)===tog.dataset.todoToggle);if(list[i]){list[i].done=!list[i].done;if(!saveFeatureTodos(list)){todoError();return;}openTodoTool();}return;}
  const del=e.target.closest('[data-todo-del]');
  if(del){const list=loadFeatureTodos();const idx=list.findIndex(it=>String(it.id)===del.dataset.todoDel);if(!Number.isInteger(idx)||idx<0||idx>=list.length)return;list.splice(idx,1);if(!saveFeatureTodos(list)){todoError();return;}openTodoTool();}
 };
}
