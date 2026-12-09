/* Compact Calculator + Bidirectional Currency & Unit Converter */
let calcExpr='0', calcResult='', calcTab='math', convVal='100', convPair='KM_MI';
let fxFrom='INR', fxTo='USD', fxLeft='100', fxRight='';
// No unapproved network request or legacy quote cache. The central network owner must
// implement ws08ApprovedFxQuote() as a native, allowlisted, non-blocking cached quote read.
const FX_LIST=['INR','USD','EUR','GBP','AED','JPY','CAD','AUD','SGD'];
let FX_QUOTE=null,ws07QuoteExpired=false;
function fxValidQuote(q,now=Date.now()){return !!q&&typeof q.source==='string'&&q.source.length>0&&q.source.length<=100&&q.base==='USD'&&Number.isFinite(q.updated)&&q.updated>0&&q.updated<=now&&now-q.updated<=48*3600000&&q.rates?.USD===1;}
function fxStatus(){if(fxFrom===fxTo)return rcopy('Same currency — no conversion','एक ही मुद्रा — रूपांतरण नहीं');if(fxValidQuote(FX_QUOTE)&&Number.isFinite(FX_QUOTE.rates[fxFrom])&&FX_QUOTE.rates[fxFrom]>0&&Number.isFinite(FX_QUOTE.rates[fxTo])&&FX_QUOTE.rates[fxTo]>0)return rcopy('Cached indicative rates','सहेजी गई अनुमानित दरें')+' · '+new Date(FX_QUOTE.updated).toLocaleString()+' · '+FX_QUOTE.source;return ws07QuoteExpired||(FX_QUOTE&&!fxValidQuote(FX_QUOTE))?rcopy('Rates expired. No conversion performed.','दरें पुरानी हैं। रूपांतरण नहीं हुआ।'):rcopy('Approved rates unavailable. No conversion performed.','मान्य दरें उपलब्ध नहीं हैं। रूपांतरण नहीं हुआ।');}
function fxDraw(){if($('fxStatus'))$('fxStatus').textContent=fxStatus();}
function syncFxSilent(){
 FX_QUOTE=null;ws07QuoteExpired=false;
 try{if(typeof RemindNative!=='undefined'&&typeof RemindNative.ws08ApprovedFxQuote==='function'){
  const q=JSON.parse(RemindNative.ws08ApprovedFxQuote()||'null');ws07QuoteExpired=!!q&&Number.isFinite(q.updated)&&q.updated>0&&Date.now()-q.updated>48*3600000;
  if(fxValidQuote(q)){const rates={};for(const k of FX_LIST)if(Number.isFinite(q.rates[k])&&q.rates[k]>0)rates[k]=q.rates[k];FX_QUOTE={source:q.source,base:q.base,updated:q.updated,rates};}
 }}catch{}
 if($('fxRight')&&document.activeElement!==$('fxRight'))$('fxRight').value=fxConvert(fxLeft,fxFrom,fxTo);
 fxDraw();
}
function fxConvert(val,from,to){
 const n=Number(val);if(!Number.isFinite(n)||val==='')return '';
 if(!FX_LIST.includes(from)||!FX_LIST.includes(to))return '';
 if(from===to)return String(n);
 if(!fxValidQuote(FX_QUOTE))return '';
 const rFrom=FX_QUOTE.rates[from],rTo=FX_QUOTE.rates[to];if(!Number.isFinite(rFrom)||rFrom<=0||!Number.isFinite(rTo)||rTo<=0)return '';
 const result=n/rFrom*rTo;return Number.isFinite(result)?result.toFixed(new Intl.NumberFormat('en',{style:'currency',currency:to}).resolvedOptions().maximumFractionDigits):'';
}
const CONV_RATES={KM_MI:['km → mi',0.621371,'mi'],MI_KM:['mi → km',1.60934,'km'],KG_LB:['kg → lb',2.20462,'lb'],LB_KG:['lb → kg',0.453592,'kg'],C_F:['°C → °F',null,'°F'],F_C:['°F → °C',null,'°C']};
function evalCalcSafe(raw){
 const tokens=String(raw).replace(/×/g,'*').replace(/÷/g,'/').match(/\d+(?:\.\d+)?|[+\-*/%()]/g);
 if(!tokens||!tokens.length)return '';
 const out=[],ops=[],prec={'+':1,'-':1,'*':2,'/':2,'%':2};
 for(const tk of tokens){
  if(/^\d/.test(tk))out.push(Number(tk));
  else if(tk in prec){while(ops.length&&ops[ops.length-1] in prec&&prec[ops[ops.length-1]]>=prec[tk])out.push(ops.pop());ops.push(tk);}
 }
 while(ops.length)out.push(ops.pop());
 const st=[];
 for(const item of out){
  if(typeof item==='number'){st.push(item);continue;}
  const b=st.pop(),a=st.pop();if(a===undefined||b===undefined)return '';
  if(item==='+')st.push(a+b);else if(item==='-')st.push(a-b);
  else if(item==='*')st.push(a*b);else if(item==='/'){if(b===0)return 'Error';st.push(a/b);}
  else if(item==='%')st.push(a*(b/100));
 }
 if(st.length!==1||!Number.isFinite(st[0]))return '';
 return String(Math.round(st[0]*1e6)/1e6);
}
let unitCat='length', unitFrom='km', unitTo='mi', unitLeft='10', unitRight='';
const UNIT_CATS={
 length:{label:'Length',units:{km:1000,m:1,cm:0.01,mi:1609.344,ft:0.3048,in:0.0254}},
 weight:{label:'Weight',units:{kg:1,g:0.001,lb:0.453592,oz:0.0283495}},
 temp:{label:'Temp',units:{'°C':1,'°F':1,K:1}},
 volume:{label:'Volume',units:{L:1,mL:0.001,gal:3.78541}},
 speed:{label:'Speed',units:{'km/h':1,mph:1.60934,'m/s':3.6}},
 data:{label:'Data',units:{MB:1,GB:1024,TB:1048576}}
};
function unitConvert(val,from,to,cat){
 const n=Number(val);if(!Number.isFinite(n)||val==='')return '';
 if(cat==='temp'){
  let c=from==='°C'?n:from==='°F'?(n-32)*5/9:n-273.15;
  let out=to==='°C'?c:to==='°F'?(c*9/5)+32:c+273.15;
  return String(Math.round(out*100)/100);
 }
 const u=UNIT_CATS[cat].units;
 return String(Math.round(((n*u[from])/u[to])*10000)/10000);
}
function openCalculatorTool(){
 const keys=['C','⌫','%','÷','7','8','9','×','4','5','6','-','1','2','3','+','00','0','.','='];
 const uKeys=Object.keys(UNIT_CATS[unitCat].units);
 if(!uKeys.includes(unitFrom))unitFrom=uKeys[0];
 if(!uKeys.includes(unitTo))unitTo=uKeys[1]||uKeys[0];
 if(calcTab==='units')unitRight=unitConvert(unitLeft,unitFrom,unitTo,unitCat);
 if(calcTab==='currency'){fxRight=fxConvert(fxLeft,fxFrom,fxTo);syncFxSilent();}
 sheetHtml(rcopy('Calculator','कैलकुलेटर'),`
  <div class="tool-head-row">
   <div class="tool-seg" role="group" aria-label="${esc(rcopy('Calculator mode','कैलकुलेटर मोड'))}">
    <button type="button" data-calc-tab="math" aria-pressed="${calcTab==='math'}">${esc(rcopy('Math','गणित'))}</button>
    <button type="button" data-calc-tab="currency" aria-pressed="${calcTab==='currency'}">${esc(rcopy('Currency','मुद्रा'))}</button>
    <button type="button" data-calc-tab="units" aria-pressed="${calcTab==='units'}">${esc(rcopy('Units','इकाई'))}</button>
   </div>
   <button type="button" class="btn soft tool-back-btn" data-open-tools>${esc(rcopy('All','सभी'))}</button>
  </div>
  ${calcTab==='math'?`
   <div class="calc-display is-compact">
    <div class="calc-expr" id="calcExpr">${esc(calcExpr)}</div>
    <div class="calc-res" id="calcRes">${esc(calcResult)}</div>
   </div>
   <div class="calc-grid is-compact" id="calcGrid">
    ${keys.map(k=>`<button type="button" class="calc-key ${/[+\-×÷%=]/.test(k)?'is-op':''} ${k==='='?'is-eq':''}" data-calc-key="${esc(k)}">${esc(k)}</button>`).join('')}
   </div>
   ${calcResult&&calcResult!=='Error'&&Number(calcResult)>0?`<button type="button" class="btn soft tool-handoff-btn" id="calcToExpense">${esc(rcopy('Log as Expense →','खर्च में जोड़ें →'))}</button>`:''}`
  :calcTab==='currency'?`
   <div class="conv-box">
    <div class="fx-row">
     <select id="fxFrom" aria-label="${esc(rcopy('From currency','मूल मुद्रा'))}">${FX_LIST.map(c=>`<option value="${c}" ${c===fxFrom?'selected':''}>${c}</option>`).join('')}</select>
     <button type="button" class="btn soft fx-swap" id="fxSwap" aria-label="Swap currencies">⇄</button>
     <select id="fxTo" aria-label="${esc(rcopy('To currency','लक्ष्य मुद्रा'))}">${FX_LIST.map(c=>`<option value="${c}" ${c===fxTo?'selected':''}>${c}</option>`).join('')}</select>
    </div>
    <div class="fx-inputs">
     <input id="fxLeft" aria-label="${esc(rcopy('From amount','मूल रकम'))}" type="number" step="any" value="${esc(fxLeft)}" placeholder="0">
     <input id="fxRight" aria-label="${esc(rcopy('Converted amount','परिवर्तित रकम'))}" type="number" step="any" value="${esc(fxRight)}" placeholder="0">
    </div><p id="fxStatus" role="status">${esc(fxStatus())}</p>
   </div>`
  :`<div class="conv-box">
    <div class="unit-cats">${Object.entries(UNIT_CATS).map(([k,v])=>`<button type="button" class="exp-break-chip" data-unit-cat="${k}" aria-pressed="${unitCat===k}">${esc(v.label)}</button>`).join('')}</div>
    <div class="fx-row">
     <select id="unitFrom" aria-label="${esc(rcopy('From unit','मूल इकाई'))}">${uKeys.map(u=>`<option value="${u}" ${u===unitFrom?'selected':''}>${u}</option>`).join('')}</select>
     <button type="button" class="btn soft fx-swap" id="unitSwap" aria-label="Swap units">⇄</button>
     <select id="unitTo" aria-label="${esc(rcopy('To unit','लक्ष्य इकाई'))}">${uKeys.map(u=>`<option value="${u}" ${u===unitTo?'selected':''}>${u}</option>`).join('')}</select>
    </div>
    <div class="fx-inputs">
     <input id="unitLeft" aria-label="${esc(rcopy('From value','मूल मान'))}" type="number" step="any" value="${esc(unitLeft)}" placeholder="0">
     <input id="unitRight" aria-label="${esc(rcopy('Converted value','परिवर्तित मान'))}" type="number" step="any" value="${esc(unitRight)}" placeholder="0">
    </div>
   </div>`}`);
 for(const b of $('panel').querySelectorAll('[data-calc-tab]'))b.onclick=()=>{calcTab=b.dataset.calcTab;openCalculatorTool();};
 for(const b of $('panel').querySelectorAll('[data-unit-cat]'))b.onclick=()=>{unitCat=b.dataset.unitCat;openCalculatorTool();};
 if($('calcGrid'))$('calcGrid').onclick=e=>{
  const b=e.target.closest('[data-calc-key]');if(!b)return;
  const k=b.dataset.calcKey;
  if(k==='C'){calcExpr='0';calcResult='';openCalculatorTool();return;}
  if(k==='⌫'){calcExpr=calcExpr.length>1?calcExpr.slice(0,-1):'0';calcResult=evalCalcSafe(calcExpr);openCalculatorTool();return;}
  if(k==='='){const r=evalCalcSafe(calcExpr);if(r&&r!=='Error'){calcExpr=r;calcResult='';}else calcResult=r;openCalculatorTool();return;}
  calcExpr=(calcExpr==='0'&&/\d/.test(k))?k:(calcExpr==='0'&&k==='00')?'0':calcExpr+k;
  calcResult=evalCalcSafe(calcExpr);
  if($('calcExpr'))$('calcExpr').textContent=calcExpr;
  if($('calcRes'))$('calcRes').textContent=calcResult;
 };
 if($('calcToExpense'))$('calcToExpense').onclick=()=>openExpenseTool(calcResult);
 if($('fxSwap'))$('fxSwap').onclick=()=>{[fxFrom,fxTo]=[fxTo,fxFrom];openCalculatorTool();};
 if($('fxFrom'))$('fxFrom').onchange=e=>{fxFrom=e.target.value;fxRight=fxConvert(fxLeft,fxFrom,fxTo);$('fxRight').value=fxRight;fxDraw();};
 if($('fxTo'))$('fxTo').onchange=e=>{fxTo=e.target.value;fxRight=fxConvert(fxLeft,fxFrom,fxTo);$('fxRight').value=fxRight;fxDraw();};
 if($('fxLeft'))$('fxLeft').oninput=e=>{fxLeft=e.target.value;fxRight=fxConvert(fxLeft,fxFrom,fxTo);$('fxRight').value=fxRight;fxDraw();};
 if($('fxRight'))$('fxRight').oninput=e=>{fxRight=e.target.value;fxLeft=fxConvert(fxRight,fxTo,fxFrom);$('fxLeft').value=fxLeft;fxDraw();};
 if($('unitSwap'))$('unitSwap').onclick=()=>{[unitFrom,unitTo]=[unitTo,unitFrom];openCalculatorTool();};
 if($('unitFrom'))$('unitFrom').onchange=e=>{unitFrom=e.target.value;unitRight=unitConvert(unitLeft,unitFrom,unitTo,unitCat);$('unitRight').value=unitRight;};
 if($('unitTo'))$('unitTo').onchange=e=>{unitTo=e.target.value;unitRight=unitConvert(unitLeft,unitFrom,unitTo,unitCat);$('unitRight').value=unitRight;};
 if($('unitLeft'))$('unitLeft').oninput=e=>{unitLeft=e.target.value;unitRight=unitConvert(unitLeft,unitFrom,unitTo,unitCat);$('unitRight').value=unitRight;};
 if($('unitRight'))$('unitRight').oninput=e=>{unitRight=e.target.value;unitLeft=unitConvert(unitRight,unitTo,unitFrom,unitCat);$('unitLeft').value=unitLeft;};
}
