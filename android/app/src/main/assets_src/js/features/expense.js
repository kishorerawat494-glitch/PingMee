/* Smart Expense Calculator with Auto-Categorization & Custom Categories */
const EXPENSE_STORE_KEY='pingmee-tools-expenses-v1';
const EXPENSE_CATS_KEY='pingmee-tools-expense-cats-v1';
const DEFAULT_EXP_CATS=['Bills','Grocery','Entertainment','Travel','Other'];
function expenseStoreKey(key){const uid=authState().accountKey;return isUtilityCloudId(uid)?key+'-'+uid:key;}
function loadExpenses(){try{return JSON.parse(localStorage.getItem(expenseStoreKey(EXPENSE_STORE_KEY))||'[]');}catch{return [];}}
function saveExpenses(items){try{localStorage.setItem(expenseStoreKey(EXPENSE_STORE_KEY),JSON.stringify(items.slice(0,300)));}catch{}}
function loadExpCats(){try{const c=JSON.parse(localStorage.getItem(expenseStoreKey(EXPENSE_CATS_KEY))||'[]');return c.length?c:DEFAULT_EXP_CATS;}catch{return DEFAULT_EXP_CATS;}}
function saveExpCats(cats){try{localStorage.setItem(expenseStoreKey(EXPENSE_CATS_KEY),JSON.stringify(cats.slice(0,20)));}catch{}}
function detectExpenseCategory(text,cats){
 const q=String(text||'').toLowerCase();
 if(/electric|bijli|bill|recharge|wifi|broadband|rent|gas|water|emi|dth/.test(q)&&cats.includes('Bills'))return 'Bills';
 if(/milk|doodh|sabzi|veg|fruit|grocery|ration|atta|rice|bread|kirana/.test(q)&&cats.includes('Grocery'))return 'Grocery';
 if(/movie|netflix|cinema|prime|spotify|game|concert|outing/.test(q)&&cats.includes('Entertainment'))return 'Entertainment';
 if(/uber|ola|metro|bus|train|petrol|diesel|fuel|cab|auto|flight/.test(q)&&cats.includes('Travel'))return 'Travel';
 const custom=cats.find(c=>!DEFAULT_EXP_CATS.includes(c)&&q.includes(c.toLowerCase()));
 return custom||'';
}
const EXPENSE_BUDGET_KEY='pingmee-tools-expense-budget-v1';
let expFilterCat='All';
function loadExpBudget(){return Number(localStorage.getItem(expenseStoreKey(EXPENSE_BUDGET_KEY))||0);}
function saveExpBudget(v){try{localStorage.setItem(expenseStoreKey(EXPENSE_BUDGET_KEY),String(v));}catch{}}
function openExpenseTool(prefillAmount=''){
 const rows=loadExpenses(), cats=loadExpCats(), month=days(0).slice(0,7), budget=loadExpBudget();
 const monthRows=rows.filter(x=>String(x.date||'').startsWith(month));
 const monthTotal=monthRows.reduce((s,x)=>s+Number(x.amount||0),0);
 const todayTotal=rows.filter(x=>x.date===days(0)).reduce((s,x)=>s+Number(x.amount||0),0);
 const byCat={};
 for(const r of monthRows)byCat[r.cat]=(byCat[r.cat]||0)+Number(r.amount||0);
 const shown=expFilterCat==='All'?rows:rows.filter(r=>r.cat===expFilterCat);
 const bPct=budget>0?Math.min(100,Math.round((monthTotal/budget)*100)):0;
 sheetHtml(rcopy('Expense Calculator','खर्च कैलकुलेटर'),`
  <div class="tool-head-row">
   <span class="tool-badge">${esc(rcopy('Auto-categorized','ऑटो-कैटेगरी'))}</span>
   <button type="button" class="btn soft tool-back-btn" data-open-tools>${esc(rcopy('All','सभी'))}</button>
  </div>
  <div class="expense-summary">
   <div><small>${esc(tCopy('Today'))}</small><strong>₹${todayTotal.toFixed(0)}</strong></div>
   <div><small>${esc(rcopy('This month','इस महीने'))}</small><strong>₹${monthTotal.toFixed(0)}</strong></div>
  </div>
  <div class="exp-budget-row">
   ${budget>0?`<div class="exp-budget-top"><span>${esc(rcopy('Budget','बजट'))}: ₹${budget.toFixed(0)} (${bPct}%)</span><button type="button" class="btn soft tool-back-btn" id="setExpBudget">${esc(rcopy('Edit','बदलें'))}</button></div><div class="profile-completion-track"><i style="width:${bPct}%;${bPct>=90?'background:#b42318':''}"></i></div>`:`<button type="button" class="btn soft tool-back-btn" id="setExpBudget">${esc(rcopy('+ Set monthly budget','+ मासिक बजट सेट करें'))}</button>`}
  </div>
  ${Object.keys(byCat).length?`<div class="exp-breakdown"><button type="button" class="exp-break-chip" data-exp-filter="All" aria-pressed="${expFilterCat==='All'}">All</button>${Object.entries(byCat).map(([c,v])=>`<button type="button" class="exp-break-chip" data-exp-filter="${esc(c)}" aria-pressed="${expFilterCat===c}"><b>${esc(c)}</b> ₹${v.toFixed(0)}</button>`).join('')}</div>`:''}
  <form id="featureExpenseForm" class="expense-form">
   <div class="expense-inputs">
    <input id="expTitle" maxlength="80" dir="auto" placeholder="${esc(rcopy('e.g. Electricity bill 1200','जैसे: बिजली बिल 1200'))}" required>
    <input id="expAmount" type="number" step="0.01" min="1" max="9999999" placeholder="₹" value="${esc(prefillAmount)}" required>
   </div>
   <div class="expense-submit-row">
    <select id="expCat">${cats.map(c=>`<option value="${esc(c)}">${esc(c)}</option>`).join('')}</select>
    <button type="button" class="btn soft" id="addExpCat" title="${esc(rcopy('New category','नई कैटेगरी'))}">+ Cat</button>
    <button type="submit" class="btn art-primary">${layoutIcon('plus')}${esc(tCopy('Add'))}</button>
   </div>
  </form>
  <div class="tool-list" id="featureExpenseList">
   ${shown.length?shown.slice(0,25).map(r=>`<div class="tool-item">
    <span class="exp-cat-pill">${esc(r.cat)}</span>
    <div class="exp-copy"><strong dir="auto">${esc(r.title)}</strong><small>${esc(r.date)}</small></div>
    <span class="exp-amt">₹${Number(r.amount).toFixed(0)}</span>
    <button type="button" class="tool-del" data-exp-id="${esc(r.id)}" aria-label="${esc(tCopy('Delete'))}">×</button>
   </div>`).join(''):`<div class="tool-empty"><strong>${esc(rcopy('No expenses logged yet','अभी कोई खर्च दर्ज नहीं है'))}</strong><p style="margin:4px 0 0">${esc(rcopy('Type “Electricity bill 1200” above — amount & category auto-fill.','ऊपर “Electricity bill 1200” लिखें — रकम और कैटेगरी अपने आप भर जाएगी।'))}</p></div>`}
  </div>`);
 $('expTitle').oninput=e=>{
  const val=e.target.value, d=detectExpenseCategory(val,cats);
  if(d)$('expCat').value=d;
  const m=val.match(/(?:^|\s)(\d+(?:\.\d{1,2})?)\s*$/);
  if(m&&!$('expAmount').dataset.manual)$('expAmount').value=m[1];
 };
 $('expAmount').oninput=()=>{$('expAmount').dataset.manual='1';};
 $('setExpBudget').onclick=()=>{
  const v=Number(prompt(rcopy('Monthly budget (₹):','मासिक बजट (₹):'),budget||'15000'));
  if(Number.isFinite(v)&&v>0){saveExpBudget(v);openExpenseTool($('expAmount').value);}
 };
 for(const b of $('panel').querySelectorAll('[data-exp-filter]'))b.onclick=()=>{expFilterCat=b.dataset.expFilter;openExpenseTool($('expAmount').value);};
 $('addExpCat').onclick=()=>{
  const name=prompt(rcopy('New category name (e.g. Gym, Rent):','नई कैटेगरी का नाम:'));
  const clean=String(name||'').trim().slice(0,24);
  if(!clean||cats.includes(clean))return;
  saveExpCats([...cats,clean]);openExpenseTool($('expAmount').value);
 };
 $('featureExpenseForm').onsubmit=e=>{
  e.preventDefault();
  const rawTitle=$('expTitle').value.trim(), title=rawTitle.replace(/\s+\d+(?:\.\d{1,2})?\s*$/,'').trim()||rawTitle;
  const amount=Number($('expAmount').value), cat=$('expCat').value;
  if(!title||!Number.isFinite(amount)||amount<=0)return;
  const item={id:utilityCloudId(),title,amount,cat,date:days(0)};
  saveExpenses([item,...loadExpenses()]);
  syncUtility('insert_expense',item);
  openExpenseTool();
 };
 $('featureExpenseList').onclick=e=>{
  const del=e.target.closest('[data-exp-id]');if(!del)return;
  const id=String(del.dataset.expId);
  saveExpenses(loadExpenses().filter(x=>String(x.id)!==id));if(isUtilityCloudId(id))syncUtility('delete_expense',{id});openExpenseTool();
 };
}
