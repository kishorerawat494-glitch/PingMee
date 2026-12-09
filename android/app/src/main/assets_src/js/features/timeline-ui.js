function openLifeTimelineTool(){
 const owner=utilityOwner(),lease=utilitySessionLease();if(!utilityGuard(owner,lease)||!pull()||(!isPreview&&db.reminderOwnerVerified!==owner))return;const T=PingMeeTimeline,today=days(0);
 sheetHtml(rcopy('Life Timeline','जीवन टाइमलाइन'),`<button type="button" class="btn soft" data-open-tools>All</button><button type="button" id="wsTLPrev" class="btn soft">Previous week</button><button type="button" id="wsTLNow" class="btn soft">Today</button><button type="button" id="wsTLNext" class="btn soft">Next week</button><label>From<input id="wsTLFrom" type="date" value="${days(-30)}"></label><label>To<input id="wsTLTo" type="date" value="${days(90)}"></label><select id="wsTLKind">${['all','reminder','birthday','anniversary','event'].map(x=>`<option>${x}</option>`).join('')}</select><select id="wsTLStatus">${['all','upcoming','completed','past'].map(x=>`<option>${x}</option>`).join('')}</select><p class="small">Completed history includes explicit completions recorded on this device after the history upgrade; older and remote completion dates are not inferred.</p><div id="wsTLRows" class="tool-list"></div>`);
 function draw(){if(!utilityGuard(owner,lease)||!pull()||(!isPreview&&db.reminderOwnerVerified!==owner))return;const from=$('wsTLFrom').value,to=$('wsTLTo').value;if(!T.validRange(from,to)){$('wsTLRows').textContent='Choose a valid date range of up to 366 days.';return;}const rows=T.build(tasks,events,{from,to,kind:$('wsTLKind').value,status:$('wsTLStatus').value,today,nowTime:new Date().toTimeString().slice(0,5),history:isPreview?[]:db.ws08CompletionHistory||[],authoritative:!isPreview});$('wsTLRows').innerHTML=rows.map(x=>`<div class="tool-item"><strong>${esc(x.title)}</strong><small>${esc(new Intl.DateTimeFormat(displayLocale(),{year:'numeric',month:'short',day:'numeric',weekday:'short'}).format(new Date(x.date+'T12:00:00'))+(x.time?' '+timeLabel(x.time):'')+' · '+x.type+' · '+x.status+(x.dueDate?' · scheduled '+x.dueDate:'')+(x.projected?' (scheduled occurrence)':''))}</small></div>`).join('')||'<p>No matching items.</p>';}
 function shift(n){const a=$('wsTLFrom'),b=$('wsTLTo');for(const el of [a,b]){const d=new Date((el.value||today)+'T12:00:00');d.setDate(d.getDate()+n);el.value=PingMeeProductivity.localDay(d);}draw();} $('wsTLPrev').onclick=()=>shift(-7);$('wsTLNext').onclick=()=>shift(7);$('wsTLNow').onclick=()=>{$('wsTLFrom').value=today;$('wsTLTo').value=today;draw();};
 for(const id of ['wsTLFrom','wsTLTo','wsTLKind','wsTLStatus'])$(id).onchange=draw;draw();
}
function openSmartRescheduleTool(message='',initialFilter='all'){
 const owner=utilityOwner(),lease=utilitySessionLease();
 if(!utilityGuard(owner,lease)||!pull()||(!isPreview&&db.reminderOwnerVerified!==owner))return;
 const R=PingMeeReschedule,all=()=>[...tasks,...events.map(e=>({...e,id:'event:'+e.id}))];
 const t=(en,hi)=>rcopy(en,hi);
 const fmt=ms=>{
  const prefs=wsMarketPrefs(), d=new Date(ms);
  return new Intl.DateTimeFormat(prefs.locale,{weekday:'short',month:'short',day:'numeric',hour:'numeric',minute:'2-digit',...clockDisplayOptions()}).format(d);
 };
 const filters=[['all',t('All','सभी')],['missed',t('Missed','छूटे हुए')],['conflict',t('Time conflicts','समय टकराव')]];
 const labels={missed:filters[1][1],conflict:filters[2][1]};
 const wall=ms=>{const d=new Date(ms);return {date:PingMeeProductivity.localDay(d),time:d.toTimeString().slice(0,5)};};
 let filter=initialFilter;
 function heading(title,body,back){
  sheetHtml(esc(title),body);
  const close=$('panel').querySelector('[data-close]');
  if(back&&close){close.removeAttribute('data-close');close.innerHTML=layoutIcon(isRtl()?'next':'back');close.setAttribute('aria-label',t('Back','वापस'));close.onclick=back;}
  $('panel').scrollTop=0;
 }
 function draw(focus){
  const records=all(), now=Date.now();
  const rows=tasks.map(r=>({r,why:R.reasons(r,records,now)})).filter(x=>x.why.length);
  const visible=rows.filter(x=>filter==='all'||x.why.includes(filter));
  heading(t('Smart rescheduling','स्मार्ट रीशेड्यूलिंग'),'<div class="reschedule-flow">'+
   '<div class="res-intro"><span class="res-kicker">'+esc(t('Schedule review','शेड्यूल की समीक्षा'))+'</span><h4>'+esc(t('Make time for what you missed','छूटे रिमाइंडर के लिए समय निकालें'))+'</h4><p>'+esc(t('Review missed reminders and overlaps. Nothing moves until you save.','छूटे और टकराते रिमाइंडर देखें। सेव करने से पहले कोई बदलाव नहीं होगा।'))+'</p></div>'+
   '<p id="resStatus" class="res-status" role="status">'+esc(message)+'</p>'+
   '<div class="res-filters" role="group" aria-label="'+esc(t('Filter reminders','रिमाइंडर छाँटें'))+'">'+filters.map(([key,label])=>'<button type="button" data-res-filter="'+key+'" aria-pressed="'+(key===filter)+'">'+esc(label)+' <span>'+rows.filter(x=>key==='all'||x.why.includes(key)).length+'</span></button>').join('')+'</div>'+
   '<div class="res-list">'+(visible.length?visible.map(({r,why},i)=>'<article class="res-card"><div class="res-card-top"><div><div class="res-badges">'+why.map(k=>'<span data-kind="'+k+'">'+esc(labels[k])+'</span>').join('')+'</div><h4 dir="auto">'+esc(r.title)+'</h4><p>'+esc(fmt(R.start(r)))+'</p></div>'+layoutIcon('clock')+'</div><button type="button" class="btn soft" data-res-review="'+i+'">'+esc(t('Review times','समय देखें'))+'</button></article>').join(''):'<div class="res-empty">'+layoutIcon('plan')+'<h4>'+esc(t('Nothing to reschedule','बदलने के लिए कुछ नहीं'))+'</h4><p>'+esc(t('No reminders match this view.','इस सूची में कोई रिमाइंडर नहीं है।'))+'</p></div>')+'</div></div>',openToolsHub);
  $('panel').querySelectorAll('[data-res-filter]').forEach(b=>b.onclick=()=>{filter=b.dataset.resFilter;message='';draw(true);});
  $('panel').querySelectorAll('[data-res-review]').forEach(b=>b.onclick=()=>review(visible[Number(b.dataset.resReview)]));
  if(focus)$('panel').querySelector('[data-res-filter][aria-pressed=true]')?.focus();
 }
 function review({r,why}){
  const suggested=R.suggest(r,all()), repeat=['daily','weekly','monthly','yearly'].includes(String(r.repeat||'').toLowerCase());
  let mode=suggested.length?'suggested':'custom',selected=suggested[0],custom=wall(suggested[0]||R.start(r));
  const title=t('Review new time','नया समय देखें');
  heading(title,'<form id="resForm" novalidate class="reschedule-flow"><article class="res-card"><div class="res-badges">'+why.map(k=>'<span data-kind="'+k+'">'+esc(labels[k])+'</span>').join('')+'</div><h4 dir="auto">'+esc(r.title)+'</h4><div class="res-compare"><div><small>'+esc(t('Original time','पुराना समय'))+'</small><strong>'+esc(fmt(R.start(r)))+'</strong></div><div><small>'+esc(t('New time','नया समय'))+'</small><strong id="resNewTime">—</strong></div></div></article>'+
   '<fieldset class="res-options"><legend>'+esc(t('Suggested times','सुझाए गए समय'))+'</legend>'+
   (suggested.length?suggested.map((ms,i)=>'<label class="res-choice"><input type="radio" name="resTime" value="'+ms+'" '+(!i?'checked':'')+'><span>'+esc(fmt(ms))+'</span></label>').join(''):'<p>'+esc(t('No open slot found in the next 14 days. You can choose another time below.','अगले 14 दिनों में खाली समय नहीं मिला। नीचे कोई और समय चुनें।'))+'</p>')+
   '<label class="res-choice"><input type="radio" name="resTime" value="custom" '+(!suggested.length?'checked':'')+'><span>'+esc(t('Choose a different time','अलग समय चुनें'))+'</span></label></fieldset>'+
   '<div id="resCustom" class="res-custom" hidden><label>'+esc(t('Date','तारीख़'))+'<input id="resDate" type="date" min="'+days(0)+'" value="'+esc(custom.date)+'"></label><label>'+esc(t('Time','समय'))+'<input id="resTime" type="time" value="'+esc(custom.time)+'"></label></div>'+
   (repeat?'<p class="res-repeat">'+esc(t('This updates future repeats, not only this reminder.','यह आगे के सभी दोहराव का समय बदलेगा।'))+'</p>':'')+
   '<p id="resError" role="status"></p><button type="submit" class="btn art-primary res-save">'+esc(t('Save new time','नया समय सेव करें'))+'</button></form>',()=>draw(true));
  const f=$('resForm');
  function current(){return mode==='custom'?R.start({date:$('resDate').value,time:$('resTime').value}):selected;}
  function sync(){const v=current();$('resCustom').hidden=mode!=='custom';$('resNewTime').textContent=Number.isFinite(v)?fmt(v):'—';$('resError').textContent='';}
  f.oninput=e=>{if(e.target.name==='resTime'){mode=e.target.value==='custom'?'custom':'suggested';if(mode==='suggested')selected=Number(e.target.value);}sync();};
  f.onsubmit=e=>{
   e.preventDefault();const proposed=current(),error=$('resError');
   if(!Number.isFinite(proposed)||proposed<=Date.now()){error.textContent=t('Choose a valid date and a future time.','सही तारीख़ और आगे का समय चुनें।');return;}
   if(!pull()||!utilityGuard(owner,lease)||(!isPreview&&db.reminderOwnerVerified!==owner))return;
   const result=R.accept({record:tasks.find(x=>String(x.id)===String(r.id)),records:all(),proposed,confirmed:true,expectedStart:R.start(r),expectedRevision:R.revision(r),save:p=>ws08SaveReschedule(p,owner,lease)});
   if(!result.ok){error.textContent=result.reason==='stale'?t('This reminder changed. Go back and review it again.','रिमाइंडर बदल गया है। वापस जाकर फिर देखें।'):t('Could not move to this time. Choose another slot and try again.','इस समय पर बदलाव नहीं हुआ। कोई और समय चुनें।');return;}
   openSmartRescheduleTool(t('Reminder moved to ','रिमाइंडर का नया समय: ')+fmt(proposed),filter);
  };
  sync();
 }
 draw();
}

function ws08SaveReschedule(p,owner,lease){if(!utilityGuard(owner,lease)||(!isPreview&&db.reminderOwnerVerified!==owner))return false;const {alarmMode,alarmVoice,alarmSpokenType,ws08AnchorDate,...data}=p;const expected=Number(p.ws08Revision);if(!isPreview&&(!Number.isInteger(expected)||expected<1||!/^([0-9a-f]{64})$/.test(db.ws08ScheduleVersion||'')))return false;return !send('save',{...data,event:false,ws08ExpectedRevision:expected,ws08ExpectedState:p.status,ws08ExpectedOwner:owner,ws08ExpectedBinding:db.ws08SessionBinding,ws08ScheduleVersion:db.ws08ScheduleVersion});}
