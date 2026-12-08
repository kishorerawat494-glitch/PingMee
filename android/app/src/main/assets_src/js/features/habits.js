/* Task-Driven Habit & Category Time Tracker */
function openHabitsTool(){
 const today=days(0), focusLogged=Number(localStorage.getItem('pingmee-focus-mins-v1')||0);
 const cats={};
 for(const t of tasks){
  const c=t.category||'Personal';
  if(!cats[c])cats[c]={total:0,done:0,mins:0};
  cats[c].total++;
  if(t.done){cats[c].done++;cats[c].mins+=25;}
 }
 if(focusLogged>0){if(!cats.Focus)cats.Focus={total:1,done:1,mins:0};cats.Focus.mins+=focusLogged;}
 const famReceived=(typeof familyRows!=='undefined'&&Array.isArray(familyRows))?familyRows.filter(r=>r.direction==='received'):[];
 for(const f of famReceived){
  if(!cats.Family)cats.Family={total:0,done:0,mins:0};
  cats.Family.total++;
  if(f.status==='done'||f.status==='completed'){cats.Family.done++;cats.Family.mins+=25;}
 }
 const rows=Object.entries(cats);
 const totalDone=tasks.filter(t=>t.done).length;
 const fmtTime=m=>m>=60?`${Math.floor(m/60)}h ${m%60}m`:`${m}m`;
 sheetHtml(rcopy('Habit & Time Tracker','आदत और समय ट्रैकर'),`
  <div class="tool-head-row">
   <span class="tool-badge">${totalDone} ${esc(rcopy('tasks completed','काम पूरे'))}</span>
   <button type="button" class="btn soft tool-back-btn" data-open-tools>${esc(rcopy('All','सभी'))}</button>
  </div>
  <p class="small" style="margin:0 0 12px">${esc(rcopy('Tracked automatically from your assigned tasks & Focus sessions.','आपके असाइन किए गए कामों और फ़ोकस सत्रों से अपने आप ट्रैक होता है।'))}</p>
  <div class="tool-list">
   ${rows.length?rows.map(([cat,s])=>{
    const pct=s.total?Math.round((s.done/s.total)*100):0;
    return `<div class="habit-row">
     <div class="habit-top"><strong>${esc(cat)}</strong><span>${s.done}/${s.total} · ${fmtTime(s.mins)}</span></div>
     <div class="profile-completion-track"><i style="width:${pct}%"></i></div>
    </div>`;
   }).join(''):`<div class="tool-empty"><strong>${esc(rcopy('No habits tracked yet','अभी कोई आदत ट्रैक नहीं हुई है'))}</strong><p style="margin:4px 0 10px">${esc(rcopy('Assign or complete tasks to see category time breakdown.','समय का हिसाब देखने के लिए काम जोड़ें या पूरा करें।'))}</p><button type="button" class="btn art-primary" id="habitAddTask">${layoutIcon('plus')}${esc(tCopy('Add task'))}</button></div>`}
  </div>`);
 if($('habitAddTask'))$('habitAddTask').onclick=()=>openSheet(()=>taskForm({}));
}
