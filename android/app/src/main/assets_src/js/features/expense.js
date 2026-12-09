/* Smart Expense Calculator with Auto-Categorization & Custom Categories */
const EXPENSE_STORE_KEY='pingmee-tools-expenses-v1';
const EXPENSE_CATS_KEY='pingmee-tools-expense-cats-v1';
const DEFAULT_EXP_CATS=['Bills','Grocery','Entertainment','Travel','Other'];
function readExpenseHistory(){return utilityRows(EXPENSE_STORE_KEY);}
function loadExpenses(){try{return readExpenseHistory().filter(x=>!x._deleted);}catch{return [];}}
function saveExpenses(items){try{readExpenseHistory();localStorage.setItem(utilityKey(EXPENSE_STORE_KEY),JSON.stringify(items));return true;}catch{return false;}}
function expenseError(){const el=$('expenseStatus');if(el)el.textContent=rcopy('Could not save on this device. Your previous history is unchanged. Free storage and try again.','इस डिवाइस पर सेव नहीं हुआ। पुराना रिकॉर्ड सुरक्षित है। जगह खाली करके फिर कोशिश करें।');}
function loadExpCats(){try{const c=JSON.parse(localStorage.getItem(utilityKey(EXPENSE_CATS_KEY))||'[]');return c.length?c:DEFAULT_EXP_CATS;}catch{return DEFAULT_EXP_CATS;}}
function saveExpCats(cats){try{const key=utilityKey(EXPENSE_CATS_KEY),raw=localStorage.getItem(key);if(raw!==null){const prior=JSON.parse(raw);if(!Array.isArray(prior)||prior.some(c=>typeof c!=='string'))throw Error('Invalid categories');}localStorage.setItem(key,JSON.stringify(cats));return true;}catch{return false;}}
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
let expFilterCat='All', expHistoryLimit=25, expHistoryMonth='all', expSearch='', expenseViewOwner,expenseViewLease;
function loadExpBudget(currency){try{const key=utilityKey(EXPENSE_BUDGET_KEY),specific=localStorage.getItem(key+':'+currency); // Earlier owner-scoped budget UI explicitly used INR.
 const value=Number(specific!==null?specific:currency==='INR'?localStorage.getItem(key):0);return Number.isFinite(value)&&value>0?value:0;}catch{return 0;}}
function saveExpBudget(v,currency){try{if(!PingMeeMarket.valid(currency)||!Number.isFinite(v)||v<0)return false;const key=utilityKey(EXPENSE_BUDGET_KEY)+':'+currency,raw=localStorage.getItem(key);if(raw!==null&&(!raw.trim()||!Number.isFinite(Number(raw))||Number(raw)<0))return false;localStorage.setItem(key,String(v));return true;}catch{return false;}}
function openExpenseTool(prefillAmount='',editId='',restore=true){
 const owner=utilityOwner(),lease=utilitySessionLease();if(!utilityGuard(owner,lease))return;flushUtilityRows(EXPENSE_STORE_KEY,owner);
 if(expenseViewOwner!==owner||expenseViewLease!==lease){
  if(expenseViewOwner!==undefined)prefillAmount='';
  expenseViewOwner=owner;expenseViewLease=lease;
  expFilterCat='All';expHistoryLimit=25;expHistoryMonth='all';expSearch='';
  editId='';
 }
 const M=PingMeeMarket,prefs=wsMarketPrefs(),currency=prefs.currency,rows=loadExpenses(),cats=loadExpCats(),month=days(0).slice(0,7),budget=currency?loadExpBudget(currency):0;
 const editing=editId?rows.find(row=>String(row.id)===editId):null;
 const editCurrency=editing?M.rowCurrency(editing):null;
 const formCats=editing?.cat&&!cats.includes(editing.cat)?[...cats,editing.cat]:cats;
 const monthRows=rows.filter(x=>String(x.date||'').startsWith(month));
 const monthTotal=M.totals(monthRows.filter(r=>M.rowCurrency(r)===currency)).find(x=>x.currency===currency)?.amount||0;
 const todayRows=rows.filter(x=>x.date===days(0));
 const byCat=Object.create(null);
 for(const r of monthRows)(byCat[r.cat]||=[]).push(r);
 const historyMonths=[...new Set(rows.map(r=>String(r.date||'').slice(0,7)).filter(m=>/^\d{4}-\d{2}$/.test(m)))].sort().reverse();
 const historyCats=[...new Set(rows.map(r=>r.cat).filter(Boolean))].sort();
 const shown=rows.filter(r=>(expFilterCat==='All'||r.cat===expFilterCat)&&(expHistoryMonth==='all'||String(r.date||'').startsWith(expHistoryMonth))&&[r.title,r.cat,r.date].join(' ').toLocaleLowerCase().includes(expSearch.toLocaleLowerCase())).sort((a,b)=>String(b.date||'').localeCompare(String(a.date||'')));
 const money=(n,c=currency)=>M.money(Number(n),c,prefs.locale),totals=rs=>wsExpenseTotals(rs,prefs.locale);
 const actualPct=budget>0?Math.round(monthTotal/budget*100):0;
 const bPct=budget>0?Math.min(100,Math.round((monthTotal/budget)*100)):0;
 sheetHtml(rcopy('Expense Calculator','खर्च कैलकुलेटर'),`
  <div class="tool-head-row">
   <span class="tool-badge">${esc(rcopy('Auto-categorized','ऑटो-कैटेगरी'))}</span>
   <button type="button" class="btn soft tool-back-btn" data-open-tools>${esc(rcopy('All','सभी'))}</button>
  </div>
  <div class="expense-summary">
   <div><small>${esc(tCopy('Today'))}</small><strong>${esc(totals(todayRows))}</strong></div>
   <div><small>${esc(rcopy('This month','इस महीने'))}</small><strong>${esc(totals(monthRows))}</strong></div>
  </div>
  <div class="exp-budget-row">
   ${budget>0?`<div class="exp-budget-top"><span>${esc(rcopy('Budget','बजट'))}: ${esc(money(budget))} (${actualPct}%)</span><button type="button" class="btn soft tool-back-btn" id="setExpBudget">${esc(rcopy('Edit','बदलें'))}</button></div><div class="profile-completion-track"><i style="width:${bPct}%;${bPct>=90?'background:#b42318':''}"></i></div>`:`<button type="button" class="btn soft tool-back-btn" id="setExpBudget">${esc(rcopy('+ Set monthly budget','+ मासिक बजट सेट करें'))}</button>`}
  </div>
  <section class="ws-exp-analytics" aria-label="${esc(rcopy('Monthly spending by category','कैटेगरी के अनुसार मासिक खर्च'))}"><h3>${esc(rcopy('Monthly spending by category','कैटेगरी के अनुसार मासिक खर्च'))}</h3><p class="small">${esc(currency?currency+' · '+rcopy('budget currency only','केवल बजट की मुद्रा'):'Choose a budget currency in Locale & currency')}</p>${monthTotal>0?`<button type="button" class="btn soft" data-exp-filter="All" aria-pressed="${expFilterCat==='All'}">${esc(rcopy('All categories','सभी कैटेगरी'))}</button>${Object.entries(byCat).map(([c,rs])=>[c,M.totals(rs).find(x=>x.currency===currency)?.amount||0]).filter(([,v])=>v>0).sort((a,b)=>b[1]-a[1]).map(([c,v])=>{const share=Math.min(100,Math.max(0,v/monthTotal*100));return `<button type="button" class="ws-exp-bar" data-exp-filter="${esc(c)}" aria-pressed="${expFilterCat===c}"><span><b>${esc(c)}</b><span>${esc(money(v))} · ${Math.round(share)}%</span></span><span class="ws-exp-track" aria-hidden="true"><i style="width:${share}%"></i></span></button>`;}).join('')}`:`<p class="small">No spending recorded in the selected budget currency.</p>`}</section>
  <form id="featureExpenseForm" class="expense-form">
   <div class="expense-inputs">
    <input id="expTitle" maxlength="80" dir="auto" aria-label="${esc(rcopy('Expense title','खर्च का नाम'))}" placeholder="${esc(rcopy('e.g. Electricity bill 1200','जैसे: बिजली बिल 1200'))}" value="${esc(editing?.title||'')}" required>
    <input id="expAmount" type="number" step="any" min="0" max="9999999" aria-label="${esc(rcopy('Amount','रकम'))}" placeholder="Amount" value="${esc(editing?.amount??prefillAmount)}" required>
   </div>
   <div class="expense-submit-row">
    <select id="expCurrency" aria-label="Transaction currency" ${editing&&editCurrency?'disabled':''}><option value="">Choose currency</option>${M.codes.map(c=>`<option ${c===(editing?editCurrency:currency)?'selected':''}>${c}</option>`).join('')}</select><select id="expCat" aria-label="${esc(rcopy('Category','कैटेगरी'))}">${formCats.map(c=>`<option value="${esc(c)}" ${c===editing?.cat?'selected':''}>${esc(c)}</option>`).join('')}</select>
    <button type="button" class="btn soft" id="addExpCat" title="${esc(rcopy('New category','नई कैटेगरी'))}">+ Cat</button>
    <button type="submit" class="btn art-primary">${editing?esc(tCopy('Save')):layoutIcon('plus')+esc(tCopy('Add'))}</button>
   </div>
   ${editing?`<button type="button" class="btn soft" id="cancelExpenseEdit">${esc(tCopy('Cancel'))}</button>`:''}
  </form>
  <p id="expenseStatus" class="message" role="alert"></p>${utilityLegacyNotice()}${utilityPendingNotice(EXPENSE_STORE_KEY,owner)}
  <div class="expense-history-controls">
   <h3>${esc(rcopy('Expense history','खर्च का रिकॉर्ड'))} · ${shown.length}</h3>
   <label for="expenseSearch">${esc(rcopy('Search','खोजें'))}</label><input id="expenseSearch" type="search" value="${esc(expSearch)}" placeholder="${esc(rcopy('Search title or category','शीर्षक या कैटेगरी खोजें'))}">
   <div class="expense-inputs"><select id="expenseMonth" aria-label="${esc(rcopy('History month','महीना'))}"><option value="all">${esc(rcopy('All months','सभी महीने'))}</option>${historyMonths.map(m=>`<option value="${esc(m)}" ${m===expHistoryMonth?'selected':''}>${esc(m)}</option>`).join('')}</select>
   <select id="expenseCategoryFilter" aria-label="${esc(rcopy('History category','कैटेगरी'))}"><option value="All">${esc(rcopy('All categories','सभी कैटेगरी'))}</option>${historyCats.map(c=>`<option value="${esc(c)}" ${c===expFilterCat?'selected':''}>${esc(c)}</option>`).join('')}</select></div>
  </div>
  <div class="tool-list" id="featureExpenseList">
   ${shown.length?shown.slice(0,expHistoryLimit).map(r=>`<div class="tool-item">
    <span class="exp-cat-pill">${esc(r.cat)}</span>
    <div class="exp-copy"><strong dir="auto">${esc(r.title)}</strong><small>${esc(r.date)}</small></div>
    <span class="exp-amt">${esc(money(r.amount,M.rowCurrency(r)||'UNKNOWN'))}</span>
    <button type="button" class="btn soft tool-back-btn" data-exp-edit="${esc(r.id)}">${esc(tCopy('Edit'))}</button>
    <button type="button" class="tool-del" data-exp-id="${esc(r.id)}" aria-label="${esc(tCopy('Delete'))}">×</button>
   </div>`).join(''):`<div class="tool-empty"><strong>${esc(rcopy('No expenses logged yet','अभी कोई खर्च दर्ज नहीं है'))}</strong><p style="margin:4px 0 0">${esc(rcopy('Type “Electricity bill 1200” above — amount & category auto-fill.','ऊपर “Electricity bill 1200” लिखें — रकम और कैटेगरी अपने आप भर जाएगी।'))}</p></div>`}
  </div>
  ${shown.length>expHistoryLimit?`<button type="button" class="btn soft" id="expenseMore">${esc(rcopy('Show more','और देखें'))} (${shown.length-expHistoryLimit})</button>`:''}`);
 const form=$('featureExpenseForm');
 const refreshHistory=()=>{
  if(!utilityGuard(owner,lease))return;
  const amount=$('expAmount').value,title=$('expTitle').value,cat=$('expCat').value,txCurrency=$('expCurrency').value,manual=$('expAmount').dataset.manual;
  openExpenseTool(amount,editing?editId:'',false);
  $('expAmount').value=amount;$('expTitle').value=title;$('expCat').value=cat;$('expCurrency').value=txCurrency;
  if(manual)$('expAmount').dataset.manual=manual;
 };
 if(editing)$('cancelExpenseEdit').onclick=()=>{if(utilityGuard(owner,lease))openExpenseTool('','',false);};
 $('expenseSearch').onchange=e=>{if(!utilityGuard(owner,lease))return;expSearch=e.target.value.trim();expHistoryLimit=25;refreshHistory();$('expenseSearch').focus();};
 $('expenseMonth').onchange=e=>{if(!utilityGuard(owner,lease))return;expHistoryMonth=e.target.value;expHistoryLimit=25;refreshHistory();};
 $('expenseCategoryFilter').onchange=e=>{if(!utilityGuard(owner,lease))return;expFilterCat=e.target.value;expHistoryLimit=25;refreshHistory();};
 if($('expenseMore'))$('expenseMore').onclick=()=>{if(!utilityGuard(owner,lease))return;expHistoryLimit+=25;refreshHistory();};
 $('expTitle').oninput=e=>{if(!utilityGuard(owner,lease))return;
  const val=e.target.value, d=detectExpenseCategory(val,cats);
  if(d&&!editing)$('expCat').value=d;
  const m=val.match(/(?:^|\s)(\d+(?:\.\d{1,3})?)\s*$/);
  if(m&&!editing&&!$('expAmount').dataset.manual)$('expAmount').value=m[1];
 };
 $('expAmount').oninput=()=>{if(!utilityGuard(owner,lease))return;$('expAmount').dataset.manual='1';};
 $('setExpBudget').onclick=()=>{
  if(!utilityGuard(owner,lease))return;
  if(!currency){$('expenseStatus').textContent='Choose a default currency in Locale settings first.';return;}const answer=prompt('Monthly budget ('+currency+'):',budget||'');if(answer===null)return;const v=Number(answer);
  if(Number.isFinite(v)&&v>0&&v<=9999999&&M.round(v,currency)>0){if(!saveExpBudget(M.round(v,currency),currency)){expenseError();return;}refreshHistory();}
 };
 for(const b of $('panel').querySelectorAll('[data-exp-filter]'))b.onclick=()=>{if(!utilityGuard(owner,lease))return;expFilterCat=b.dataset.expFilter;expHistoryLimit=25;refreshHistory();};
 $('addExpCat').onclick=()=>{
  if(!utilityGuard(owner,lease))return;
  const name=prompt(rcopy('New category name (e.g. Gym, Rent):','नई कैटेगरी का नाम:'));
  const clean=String(name||'').trim().slice(0,24);
  if(!clean||cats.includes(clean))return;
  if(cats.length>=20){$('expenseStatus').textContent=rcopy('Maximum 20 categories.','अधिकतम 20 कैटेगरी।');return;}if(!saveExpCats([...cats,clean])){expenseError();return;}refreshHistory();
 };
 form.onsubmit=e=>{
  e.preventDefault();if(!utilityGuard(owner,lease))return;
  const rawTitle=$('expTitle').value.trim(), enteredAmount=Number($('expAmount').value), tail=rawTitle.match(/\s+(\d+(?:\.\d{1,3})?)\s*$/);
  const title=!editing&&tail&&!$('expAmount').dataset.manual&&Number(tail[1])===enteredAmount?rawTitle.slice(0,tail.index).trim():rawTitle;
  const amount=Number($('expAmount').value),cat=$('expCat').value,txCurrency=editing&&editCurrency?editCurrency:$('expCurrency').value;
  if(!title||!Number.isFinite(amount)||amount<=0||amount>9999999||!formCats.includes(cat)||!M.valid(txCurrency)||M.round(amount,txCurrency)<=0){$('expenseStatus').textContent='Enter a valid amount and currency.';return;}
  if(editing&&!editCurrency){if(amount!==Number(editing.amount)||M.round(amount,txCurrency)!==amount){$('expenseStatus').textContent='Classify the original amount without changing or rounding it first.';return;}if(!confirm('Confirm that the original transaction was in '+txCurrency+'. No currency conversion will be performed.'))return;}
  if(!utilityGuard(owner,lease))return;
  const patch={title,amount:M.round(amount,txCurrency),cat,currency_code:txCurrency};
  if(editing&&editing.currency!==undefined)patch.currency=txCurrency;
  if(editing&&!editCurrency)patch.ws08OriginalCurrency={currency:editing.currency??null,currency_code:editing.currency_code??null,amount:editing.amount};
  if(editing){
   if(!(editCurrency?utilityEditRow(EXPENSE_STORE_KEY,editId,patch,'expense',owner):ws08ClassifyExpense(EXPENSE_STORE_KEY,editId,patch,owner))){if(!editCurrency)$('expenseStatus').textContent='Currency classification could not be saved. Resolve any pending legacy sync first.';else expenseError();return;}
   openExpenseTool('','',false);
   return;
  }
  let id;try{id=utilityCloudId();}catch{expenseError();return;}
  const item={id,...patch,date:days(0)};
  if(!utilityAddRow(EXPENSE_STORE_KEY,item,'expense',owner)){expenseError();return;}
  openExpenseTool('','',false);
 };
 $('featureExpenseList').onclick=e=>{
  const edit=e.target.closest('[data-exp-edit]'),del=e.target.closest('[data-exp-id]');
  if((!edit&&!del)||!utilityGuard(owner,lease))return;
  if(edit){
   openExpenseTool('',String(edit.dataset.expEdit),false);
   $('expTitle').focus();
   return;
  }
  const id=String(del.dataset.expId);
  if(!utilityDeleteRow(EXPENSE_STORE_KEY,id,'expense',owner)){expenseError();return;}
  if(id===editId)openExpenseTool('','',false);else refreshHistory();
 };
 if(restore)requestUtilityRestore(EXPENSE_STORE_KEY,'expense',owner,()=>{
  if($('featureExpenseForm')!==form||!utilityGuard(owner,lease)||document.activeElement?.closest('#panel'))return;
  refreshHistory();
 });
}
