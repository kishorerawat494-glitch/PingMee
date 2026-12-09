const assert=require('node:assert/strict');
const fs=require('node:fs');
const path=require('node:path');
const vm=require('node:vm');
const source=fs.readFileSync(path.join(__dirname,'../app/src/main/assets_src/js/features/tools-hub.js'),'utf8');
let page='',nodes,last=[],currentOwner='owner-1',currentLease='lease-1';
const nodeFor=id=>({id});
const ctx={
  utilityOwner:()=>currentOwner,utilitySessionLease:()=>currentLease,
  utilityGuard:(owner,lease)=>owner===currentOwner&&lease===currentLease,
  loadExpenses:()=>[{date:'today',currency_code:'INR'},{date:'yesterday',currency_code:'USD'}],
  wsExpenseTotals:rows=>{assert.deepEqual(Array.from(rows,r=>r.currency_code),['INR']);return '₹50 <test>';},
  loadFeatureNotes:()=>[],utilityLegacyNotice:()=>'',days:()=> 'today',
  layoutIcon:()=>'<svg/>', rcopy:x=>x,tCopy:x=>x,esc:x=>String(x).replaceAll('<','&lt;').replaceAll('>','&gt;'),
  sheetHtml:(_title,body)=>{page=body;nodes=new Map(Array.from(body.matchAll(/id="([^"]+)"/g),match=>[match[1],nodeFor(match[1])]));},
  $:id=>nodes.get(id)||null
};
const links={hubSmart:'openSmartRescheduleTool',hubTimeline:'openLifeTimelineTool',hubOpenCalc:'openCalculatorTool',hubOpenExpense:'openExpenseTool',hubOpenHabits:'openHabitsTool',hubOpenTimer:'openTimerTool',hubOpenNotes:'openNotesTool'};
Object.values(links).forEach(f=>ctx[f]=()=>last.push(f));
vm.createContext(ctx);vm.runInContext(source+'\nopenToolsHub();',ctx);
assert(!nodes.has('hubLocale'));assert(page.includes('₹50 &lt;test&gt;'));
for(const [id,fn] of Object.entries(links)){assert.equal(typeof nodes.get(id).onclick,'function',id);nodes.get(id).onclick();assert.equal(last.at(-1),fn);}
currentLease='lease-2';
for(const id of Object.keys(links))nodes.get(id).onclick();
assert.equal(last.length,7,'stale callbacks do not open tools after reauthentication');
console.log('PASS: all seven Utilities buttons; escaped daily totals; stale session actions blocked.');
