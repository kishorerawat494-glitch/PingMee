/* WS08 recurring habits UI. Requires productivity-state.js before this file. */
function openHabitsTool(selectedDate){
 const owner=utilityOwner(),lease=utilitySessionLease(),P=PingMeeProductivity,S=P.store(localStorage,utilityOwner),today=P.localDay(new Date());
 if(!utilityGuard(owner,lease))return;
 let habits;try{habits=S.read(owner,'habits',[]);}catch{sheetHtml('Habit tracker','<p>Habit history unavailable.</p>');return;}
 const date=selectedDate&&selectedDate<=today&&PingMeeTimeline.validDate(selectedDate)?selectedDate:today;
 sheetHtml(rcopy('Habit tracker','आदत ट्रैकर'),`<div class="tool-head-row"><button type="button" class="btn soft" data-open-tools>All</button><button type="button" class="btn soft" id="wsHabitEstimates">Task time estimates</button></div><form id="wsHabitForm"><label>Habit name<input id="wsHabitTitle" required maxlength="80" placeholder="Habit name"></label><div>${['Sun','Mon','Tue','Wed','Thu','Fri','Sat'].map((d,i)=>`<label><input type="checkbox" value="${i}" checked name="wsDay">${d}</label>`).join('')}</div><button class="btn art-primary">Add habit</button></form><label>Completion date<input id="wsHabitDate" type="date" value="${date}" max="${today}"></label><p id="wsHabitStatus" role="status"></p><div class="tool-list">${habits.map(h=>{const s=P.stats(h,today),due=P.scheduled(h,date);return `<div class="habit-row"><strong>${esc(h.title)}</strong><div>${s.current} current streak · ${s.best} best · ${s.done}/${s.total}</div>${h.archivedOn?'<small>Archived — history retained</small>':''}<label><input type="checkbox" data-habit="${esc(h.id)}" ${h.completed.includes(date)?'checked':''} ${due?'':'disabled'}>Completed on selected date</label>${!h.archivedOn?`<button type="button" class="btn soft" data-habit-archive="${esc(h.id)}">Archive</button>`:''}</div>`}).join('')||'<p>No habits yet.</p>'}</div>`);
 $('wsHabitEstimates').onclick=()=>{if(utilityGuard(owner,lease))openHabitEstimates();};$('wsHabitDate').onchange=e=>{if(utilityGuard(owner,lease))openHabitsTool(e.target.value);};
 function mutate(fn){if(!utilityGuard(owner,lease))return;try{S.write(owner,'habits',fn(S.read(owner,'habits',[])));openHabitsTool(date);}catch{$('wsHabitStatus').textContent='Unable to save habit state.';}}
 $('wsHabitForm').onsubmit=e=>{e.preventDefault();const title=$('wsHabitTitle').value.trim(),days=[...$('wsHabitForm').querySelectorAll('input[name=wsDay]:checked')].map(x=>+x.value);if(!title||!days.length){$('wsHabitStatus').textContent='Enter a habit and select days.';return;}mutate(rows=>[...rows,{id:utilityCloudId(),title,start:today,days,completed:[]}]);};
 for(const el of $('panel').querySelectorAll('[data-habit]'))el.onchange=()=>mutate(rows=>rows.map(h=>h.id===el.dataset.habit?P.mark(h,date,el.checked,today):h));
 for(const el of $('panel').querySelectorAll('[data-habit-archive]'))el.onclick=()=>{if(utilityGuard(owner,lease)&&confirm('Archive this habit? Its completion history will be retained.'))mutate(rows=>rows.map(h=>h.id===el.dataset.habit?{...h,archivedOn:today}:h));};
}

/* Task-Driven Habit & Category Time Tracker */
function openHabitEstimates(){
 const owner=utilityOwner(),lease=utilitySessionLease();if(!utilityGuard(owner,lease)||!pull()||(!isPreview&&db.reminderOwnerVerified!==owner))return;
 let focusLogged=0;try{focusLogged=Math.max(0,Number(localStorage.getItem(utilityKey('pingmee-focus-mins-v1'))||0))||0;}catch{}
 try{focusLogged+=ws08ReadFocus(utilityOwner()).history.reduce((n,x)=>n+x.durationMs/60000,0);}catch{}
 const cats=Object.create(null);
 for(const t of tasks){
  const c=t.category||'Personal';
  if(!cats[c])cats[c]={total:0,done:0,mins:0};
  cats[c].total++;
  if(t.done){cats[c].done++;cats[c].mins+=25;}
 }
 if(focusLogged>0){if(!cats.Focus)cats.Focus={total:1,done:1,mins:0};cats.Focus.mins+=focusLogged;}
 const famReceived=(typeof familyRowsOwner!=='undefined'&&utilitySameOwner(familyRowsOwner)&&Array.isArray(familyRows))?familyRows.filter(r=>r.direction==='received'):[];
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
  <p class="small" style="margin:0 0 12px">${esc(rcopy('Task time is estimated at 25 minutes per completed task; Focus time is recorded.','हर पूरे काम का समय 25 मिनट अनुमानित है; फ़ोकस समय रिकॉर्ड होता है।'))}</p>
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
