/* Quick Todo List module */
const TODO_STORE_KEY='pingmee-tools-todos-v1';
function loadFeatureTodos(){try{return JSON.parse(localStorage.getItem(TODO_STORE_KEY)||'[]');}catch{return [];}}
function saveFeatureTodos(items){try{localStorage.setItem(TODO_STORE_KEY,JSON.stringify(items.slice(0,200)));}catch{}}
function openTodoTool(){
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
  <div class="tool-list" id="featureTodoList">
   ${items.length?items.map((it,idx)=>`<div class="tool-item ${it.done?'is-done':''}">
    <button type="button" class="tool-check" data-todo-toggle="${idx}" aria-label="${esc(rcopy('Toggle done','पूरा चिह्नित करें'))}">${it.done?layoutIcon('check'):''}</button>
    <span class="tool-item-title" dir="auto">${esc(it.title)}</span>
    <button type="button" class="tool-del" data-todo-del="${idx}" aria-label="${esc(tCopy('Delete'))}">×</button>
   </div>`).join(''):`<p class="tool-empty">${esc(rcopy('No todos yet. Add one above.','अभी कोई काम नहीं है। ऊपर से जोड़ें।'))}</p>`}
  </div>`);
 $('featureTodoForm').onsubmit=e=>{
  e.preventDefault();
  const title=$('featureTodoInput').value.trim();if(!title)return;
  const next=[{id:Date.now(),title,done:false},...loadFeatureTodos()];
  saveFeatureTodos(next);openTodoTool();
 };
 $('featureTodoList').onclick=e=>{
  const tog=e.target.closest('[data-todo-toggle]');
  if(tog){const list=loadFeatureTodos(),i=+tog.dataset.todoToggle;if(list[i]){list[i].done=!list[i].done;saveFeatureTodos(list);openTodoTool();}return;}
  const del=e.target.closest('[data-todo-del]');
  if(del){const list=loadFeatureTodos();list.splice(+del.dataset.todoDel,1);saveFeatureTodos(list);openTodoTool();}
 };
}
