/* Focus Mode (Deep-Focus Ring + Category Tagging) */
let focusSecs=25*60, focusMins=25, focusCat='Work', focusTimerId=0, focusRunning=false;
const FOCUS_MINS_KEY='pingmee-focus-mins-v1';
const FOCUS_CATS=['Work','Study','Coding','Reading','Calm'];
function fmtFocus(s){const m=Math.floor(s/60),sec=s%60;return String(m).padStart(2,'0')+':'+String(sec).padStart(2,'0');}
function focusRingOffset(){
 const total=focusMins*60, pct=total?focusSecs/total:1;
 return (377*(1-pct)).toFixed(1);
}
function openTimerTool(){
 sheetHtml(rcopy('Focus Mode','फ़ोकस मोड'),`
  <div class="tool-head-row">
   <span class="tool-badge">${focusRunning?esc(rcopy('Shield Active','डिस्टर्बेंस बंद')):`${esc(focusCat)} · ${focusMins}m`}</span>
   <button type="button" class="btn soft tool-back-btn" data-open-tools ${focusRunning?'disabled':''}>${esc(rcopy('All','सभी'))}</button>
  </div>
  <div class="focus-cats">
   ${FOCUS_CATS.map(c=>`<button type="button" class="exp-break-chip" data-focus-cat="${esc(c)}" aria-pressed="${focusCat===c}" ${focusRunning?'disabled':''}>${esc(c)}</button>`).join('')}
  </div>
  <div class="focus-ring-wrap ${focusRunning?'is-live':''}">
   <svg class="focus-ring-svg" viewBox="0 0 140 140" aria-hidden="true">
    <circle class="focus-ring-bg" cx="70" cy="70" r="60"/>
    <circle class="focus-ring-fg" id="focusRingFg" cx="70" cy="70" r="60" stroke-dasharray="377" stroke-dashoffset="${focusRingOffset()}"/>
   </svg>
   <div class="focus-ring-center">
    <strong id="focusClock">${fmtFocus(focusSecs)}</strong>
    <span id="focusState">${esc(focusRunning?rcopy('In flow…','ध्यान केंद्रित…'):rcopy('Ready','तैयार'))}</span>
   </div>
  </div>
  <div class="focus-presets">
   ${[15,25,45,60].map(m=>`<button type="button" class="focus-chip" data-focus-min="${m}" aria-pressed="${focusMins===m}" ${focusRunning?'disabled':''}>${m}m</button>`).join('')}
  </div>
  <div class="buttons" style="display:grid;grid-template-columns:1fr 1fr;gap:8px">
   <button type="button" class="btn art-primary" id="focusToggle">${esc(focusRunning?rcopy('Pause','रोकें'):rcopy('Start Focus','फ़ोकस शुरू'))}</button>
   <button type="button" class="btn soft" id="focusReset">${esc(rcopy('Reset','रीसेट'))}</button>
  </div>`);
 for(const b of $('panel').querySelectorAll('[data-focus-cat]'))b.onclick=()=>{focusCat=b.dataset.focusCat;openTimerTool();};
 for(const b of $('panel').querySelectorAll('[data-focus-min]'))b.onclick=()=>{focusMins=+b.dataset.focusMin;focusSecs=focusMins*60;openTimerTool();};
 $('focusToggle').onclick=()=>{
  if(focusRunning){clearInterval(focusTimerId);focusTimerId=0;focusRunning=false;openTimerTool();return;}
  focusRunning=true;
  focusTimerId=setInterval(()=>{
   if(focusSecs>0)focusSecs--;
   if($('focusClock'))$('focusClock').textContent=fmtFocus(focusSecs);
   if($('focusRingFg'))$('focusRingFg').setAttribute('stroke-dashoffset',focusRingOffset());
   if(focusSecs===0){
    clearInterval(focusTimerId);focusTimerId=0;focusRunning=false;
    try{localStorage.setItem(FOCUS_MINS_KEY,String(Number(localStorage.getItem(FOCUS_MINS_KEY)||0)+focusMins));}catch{}
    syncUtility('insert_focus',{category:focusCat,duration_mins:focusMins});
    if($('focusState'))$('focusState').textContent=rcopy('Complete!','पूरा हुआ!');
    if($('focusToggle'))$('focusToggle').textContent=rcopy('Start Focus','फ़ोकस शुरू');
   }
  },1000);
  openTimerTool();
 };
 $('focusReset').onclick=()=>{clearInterval(focusTimerId);focusTimerId=0;focusRunning=false;focusSecs=focusMins*60;openTimerTool();};
}
