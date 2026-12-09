function manualBatchValidation(rows,existing=[],now=Date.now()){
 if(!Array.isArray(rows)||rows.length<2||rows.length>20)return rcopy('Add between 2 and 20 reminders.','2 से 20 रिमाइंडर जोड़ें।');
 const seen=new Set(existing.filter(r=>!r.done).map(r=>r.date+'T'+r.time+'|'+String(r.title||'').trim().toLowerCase()));
 for(const [i,r] of rows.entries()){
  if(!r||typeof r.title!=='string'||!r.title.trim()||r.title.length>120||!/^\d{4}-\d{2}-\d{2}$/.test(r.date)||!/^\d{2}:\d{2}$/.test(r.time)||!(new Date(r.date+'T'+r.time).getTime()>now))return rcopy('Enter a name and a future time for reminder ','रिमाइंडर का नाम और आने वाला समय चुनें: ')+(i+1);
  const k=r.date+'T'+r.time+'|'+r.title.trim().toLowerCase();
  if(seen.has(k))return rcopy('A reminder already exists with the same name and time.','इस नाम और समय का रिमाइंडर पहले से मौजूद है।');seen.add(k);
 }
 return '';
}
function manualBatch(initial=null) {
 const copy=(en,hi)=>esc(rcopy(en,hi));
 const title=copy('Batch add','एक साथ कई रिमाइंडर');
 const empty=()=>({title:'',date:days(1),time:''});
 const row=(r)=>`<fieldset class="manual-batch-row"><legend></legend>
 <label>${copy('Task name','टास्क का नाम')}<input name="title" required maxlength="120" dir="auto" value="${esc(r.title)}"></label>
 <div class="form-two"><label>${copy('Date','तारीख')}<input name="date" type="date" required value="${esc(r.date)}"></label><label>${copy('Time','समय')}<input name="time" type="time" required value="${esc(r.time)}"></label></div>
 ${(isPreview||db.alarmModeSupported)?`<label class="alarm-mode-toggle"><input name="alarmMode" type="checkbox" ${r.alarmMode!==false?'checked':''}><span>${copy('Alarm mode','अलार्म मोड')}</span></label>`:''}
 <button type="button" class="btn soft" data-batch-remove>${copy('Remove','हटाएँ')}</button></fieldset>`;
 sheetHtml(title,`<form id="manualBatchForm" data-action-binding="${esc(db.actionBinding||'')}"><p class="small">${copy('Add 2–20 reminders, then review them before saving.','2–20 रिमाइंडर जोड़ें, फिर सेव करने से पहले जाँचें।')}</p>
 <div id="manualBatchRows">${(initial||[empty(),empty()]).map(row).join('')}</div>
 <p id="manualBatchStatus" class="message" role="alert"></p><div class="buttons"><button class="btn soft" type="button" id="manualBatchAdd">${copy('Add row','एक और जोड़ें')}</button><button class="btn art-primary" type="submit">${copy('Review','जाँचें')}</button></div></form>`);
 const form=$('manualBatchForm'), list=$('manualBatchRows'), add=$('manualBatchAdd'), status=$('manualBatchStatus');
 function update(){
  const rows=Array.from(list.children);add.disabled=rows.length>=20;
  rows.forEach((el,i)=>{
   el.querySelector('legend').textContent=rcopy('Reminder','रिमाइंडर')+' '+(i+1);
   el.querySelector('[data-batch-remove]').disabled=rows.length<=2;
  });
 }
 add.onclick=()=>{if(list.children.length>=20)return;list.insertAdjacentHTML('beforeend',row(empty()));update();list.lastElementChild.querySelector('input').focus();};
 list.onclick=e=>{const remove=e.target.closest('[data-batch-remove]');if(remove&&list.children.length>2){remove.closest('fieldset').remove();update();add.focus();}};
 form.onsubmit=e=>{
  e.preventDefault();status.textContent='';
  const rows=Array.from(list.children,el=>Object.fromEntries(Array.from(el.querySelectorAll('input'),x=>[x.name,x.type==='checkbox'?x.checked:x.value.trim()])));
  const error=manualBatchValidation(rows,tasks);if(error){status.textContent=tCopy(error);return;}
  sheetHtml(title,`<p class="small">${copy('Check the names and times before saving.','सेव करने से पहले नाम और समय जाँचें।')}</p>
  <ol class="manual-batch-review">${rows.map(r=>`<li><strong dir="auto">${esc(r.title)}</strong><small>${esc(dateLabel(r.date))} · ${esc(timeLabel(r.time))}${typeof r.alarmMode==='boolean'?' · '+(r.alarmMode?copy('Alarm mode','अलार्म मोड'):copy('Standard notification','सामान्य सूचना')):''}</small></li>`).join('')}</ol>
  <p id="manualBatchStatus" class="message" role="alert"></p>
  <div class="buttons"><button class="btn soft" type="button" id="manualBatchEdit">${copy('Edit','बदलें')}</button><button class="btn art-primary" type="button" id="manualBatchSave">${copy('Save all','सभी सेव करें')}</button></div>`);
  $('manualBatchEdit').onclick=()=>manualBatch(rows);
  const save=$('manualBatchSave');
  save.onclick=()=>{
   if(save.disabled)return;save.disabled=true;
   const validation=manualBatchValidation(rows,tasks);const error=validation||send('saveManualBatch',{rows},form.dataset.actionBinding);
   if(error){$('manualBatchStatus').textContent=tCopy(error);save.disabled=false;return;}
   pull();hadSavedReminder=true;lastDone='';
   const alerts=Array.isArray(db.lastSavedAlerts)?db.lastSavedAlerts:[];
   const problem=alerts.find(a=>['failed','blocked','inexact'].includes(a.status));
   notice=problem?saveNotice('Reminders saved.',problem):rcopy('Reminders saved.','रिमाइंडर सेव हो गए।');
   saveFeedbackAlert={message:notice,alert:problem};
   closeSheet();page='Tasks';filter='All';render();
  };
 };
 update();
}


function reminderHealthModel(state,list,preview=false){
 const value=v=>typeof v==='boolean'?v:null;
 const counts={blocked:0,failed:0,inexact:0,missed:0};
 for(const t of list){if(t.done)continue;if(t.status==='missed')counts.missed++;else if(Object.hasOwn(counts,t.alarmSchedule))counts[t.alarmSchedule]++;}
 return {notifications:preview?null:value(state.appNotifications),standard:preview?null:value(state.notifications),exact:preview?null:value(state.exact),fullScreen:preview?null:value(state.alarmFullScreen),battery:preview?null:value(state.batterySaver),counts};
}
function openReminderHealth(){
 const h=reminderHealthModel(db,tasks,isPreview),copy=(en,hi)=>esc(rcopy(en,hi));
 const line=(name,ok,action='',invert=false)=>`<div class="tool-item" data-health-status="${ok===null?'unknown':ok?'on':'off'}"><div class="exp-copy"><strong>${name}</strong><small>${ok===null?copy('Not available','उपलब्ध नहीं'):ok!==invert?copy('Enabled','चालू'):copy('Disabled','बंद')}</small></div>${action&&ok!==null&&ok===false?`<button type="button" class="btn soft tool-back-btn" data-native="${action}">${copy('Settings','सेटिंग्स')}</button>`:''}</div>`;
 sheetHtml(copy('Reminder health','रिमाइंडर स्थिति'),`<div class="ws-health"><p class="small">${copy('Check Android permissions and last recorded scheduling results. These checks do not guarantee alarm delivery.','Android अनुमतियाँ और दर्ज शेड्यूल स्थिति देखें। ये अलार्म डिलीवरी की गारंटी नहीं हैं।')}</p>
 <div class="tool-list">${line(copy('App notifications','ऐप नोटिफिकेशन'),h.notifications,'notifications')}${line(copy('Standard alerts allowed','सामान्य अलर्ट की अनुमति'),h.standard,'notifications')}${line(copy('Exact alarms','समय पर अलार्म'),h.exact,'alarms')}${line(copy('Full-screen alarm permission','फुल-स्क्रीन अलार्म अनुमति'),h.fullScreen,'alarm-full-screen')}${line(copy('Battery saver active','बैटरी सेवर सक्रिय'),h.battery)}</div>
 <section class="pcard"><h4>${copy('Recorded reminder issues','दर्ज रिमाइंडर समस्याएँ')}</h4>${[['blocked','Blocked','ब्लॉक'],['failed','Failed','विफल'],['inexact','Approximate timing','अनुमानित समय'],['missed','Missed','छूटे']].map(([k,en,hi])=>`<div class="tool-item"><span class="exp-copy">${copy(en,hi)}</span><strong>${h.counts[k]}</strong></div>`).join('')}</section>
 <p class="small">${copy('Open detailed diagnostics for separate reminder and alarm channel status, volume and recent activity. Battery saver does not report all device restrictions.','अलग रिमाइंडर और अलार्म चैनल, आवाज़ और पिछली गतिविधि के लिए विस्तृत जाँच खोलें। बैटरी सेवर सभी डिवाइस प्रतिबंध नहीं बताता।')}</p><div class="ws-health-actions">${isPreview?'':`<button type="button" class="btn soft" data-native="alarm-diagnostics">${copy('Detailed alarm diagnostics','अलार्म की विस्तृत जाँच')}</button>`}<button type="button" class="btn soft" id="refreshReminderHealth">${copy('Refresh','रीफ्रेश')}</button></div><p id="wsHealthRefreshStatus" class="small" role="status"></p></div>`);
 $('refreshReminderHealth').onclick=()=>{if(pull())openReminderHealth();else $('wsHealthRefreshStatus').textContent=rcopy('Could not refresh device status. Try again.','डिवाइस की स्थिति रीफ्रेश नहीं हो सकी। फिर कोशिश करें।');};
}
