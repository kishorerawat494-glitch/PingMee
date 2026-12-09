function eventDate(e){
 if(e.repeat!=='Yearly')return e.date;
 const [,month,day]=e.date.split('-').map(Number), now=new Date();
 const yearly=y=>key(new Date(y,month-1,Math.min(day,new Date(y,month,0).getDate()),12));
 // A future first occurrence should not appear in an earlier year.
 if(e.date>=days(0))return e.date;
 const current=yearly(now.getFullYear());return current<days(0)?yearly(now.getFullYear()+1):current;
}
function countdown(k){const delta=localDay(k)-localDay(days(0));return delta===0?tCopy('Today'):delta===1?tCopy('Tomorrow'):delta<0?tCopy('Past'):relativeDay(delta)}
function eventsPage(){
 const byDate=events.map((e,i)=>({e,i,date:eventDate(e)})).sort((a,b)=>a.date.localeCompare(b.date)||a.e.time.localeCompare(b.e.time));
 const isPast=x=>x.date<days(0);
 const shown=eventFilter==='Past'?byDate.filter(isPast).reverse():byDate.filter(x=>!isPast(x)&&(eventFilter==='All'||x.e.type===eventFilter));
 return LCopy`<div class="page-head"><div>${heading(tCopy('Events'),'')}</div><button class="btn" id="addEvent">+ Add event</button></div>
 <div class="filterbar event-filters" aria-label="Event filters">${['All','Birthday','Anniversary','Other','Past'].map(f=>`<button data-event-filter="${f}" aria-pressed="${eventFilter===f}">${tCopy(f==='Birthday'?'Birthdays':f==='Anniversary'?'Anniversaries':f)}</button>`).join('')}</div>
 <div class="event-list">${shown.length?shown.map(({e,i,date})=>`<button class="event-row" data-event-index="${i}" aria-label="Edit ${esc(e.title)}"><span class="event-date-mark" aria-hidden="true"><strong>${fmt(parseDate(date),{day:'numeric'})}</strong><small>${fmt(parseDate(date),{month:'short'})}</small></span><span class="event-copy"><strong>${esc(e.title)}</strong><small>${e.repeat==='Yearly'?tCopy('Yearly')+' · ':''}${timeLabel(e.time)}${!db.notifications?' · '+tCopy('Alerts off'):''}</small></span><span class="event-count" aria-hidden="true">${isRtl()?'‹':'›'}</span></button>`).join(''):`<div class="event-empty">${eventKpiIcon('all')}<p>${tCopy(eventFilter==='Past'?'No past events.':'No upcoming events.')}</p></div>`}</div>`;
}
function eventForm(e={},idx=-1){
 const voiceDraft=e.voiceDraft===true;
 const options=(values,k)=>values.map(v=>`<option value="${esc(v)}" ${v===k?'selected':''}>${esc(tCopy(v))}</option>`).join('');
 sheetHtml(tCopy(idx<0?'Add event':'Edit event'),LCopy`<form id="eventForm" data-action-binding="${esc(db.actionBinding||'')}" data-id="${esc(e.id||'')}">${voiceDraft?`<p class="small event-review-caption" id="eventDraftHelp">${esc(languageCode==='hi'?'सेव करने से पहले नाम, तारीख और रिमाइंडर का समय जाँचें।':'Check the name, date and reminder time before saving.')}</p>`:''}<div class="event-fields"><label for="eventTitle">Name</label><input id="eventTitle" name="title" dir="auto" maxlength="100" value="${esc(e.title||'')}" required>
 <label for="eventType">Occasion</label><select id="eventType" name="type">${options(['Birthday','Anniversary','Other'],e.type)}</select>
 <div class="event-date-time"><div><label for="eventDate">Event date</label><input id="eventDate" name="date" type="date" value="${esc(voiceDraft?(e.date||''):(e.date||days(1)))}" required>
 </div><div><label for="eventTime">Reminder time</label><input id="eventTime" name="time" type="time" value="${esc(voiceDraft?(e.time||''):(e.time||'09:00'))}" required>
 </div></div></div><details class="event-advanced" ${e.id?'open':''}><summary>${esc(tCopy('Repeat'))} · ${esc(tCopy('Remind me'))}</summary><label for="eventRepeat">Repeat</label><select id="eventRepeat" name="repeat">${options(['Yearly','Once'],e.repeat||(voiceDraft?'Once':undefined))}</select>
 <label for="eventAdvance">Remind me</label><select id="eventAdvance" name="advance">${options(['On the day','1 day before','3 days before','1 week before'],e.advance||'On the day')}</select>
 </details><label for="eventNotes">Notes</label><textarea id="eventNotes" name="notes" dir="auto" maxlength="1000">${esc(e.notes||'')}</textarea><p class="small" id="eventPreview" role="status"></p><div class="buttons"><button type="submit" class="btn">Save event</button>${e.id?LCopy`<button class="btn soft" type="button" data-delete-item="${esc(e.id)}">Delete</button>`:''}</div></form>`);
 const form=$('eventForm');form.addEventListener('change',()=>eventTiming(form));eventTiming(form);
}
function eventAlertPreview(data,now=new Date()){
 if(!/^\d{4}-\d{2}-\d{2}$/.test(data.date)||!/^\d{2}:\d{2}$/.test(data.time))return null;
 const [year,month,day]=data.date.split('-').map(Number);
 const [hour,minute]=data.time.split(':').map(Number);
 const offset={'On the day':0,'1 day before':1,'3 days before':3,'1 week before':7}[data.advance];
 if(!Number.isInteger(offset)||year<1900||year>9998||month<1||month>12||day<1||day>new Date(year,month,0).getDate()||hour>23||minute>59)return null;
 const annual=data.repeat==='Yearly', start=annual?Math.max(year,now.getFullYear()-1):year;
 for(let y=start;y<=start+(annual?4:0);y++){
  const dayInYear=Math.min(day,new Date(y,month,0).getDate());
  const due=new Date(y,month-1,dayInYear,hour,minute);
  due.setDate(due.getDate()-offset);
  if(!annual||due>now)return due;
 }
 return null;
}
function eventTiming(form){
 const data=Object.fromEntries(new FormData(form)),due=eventAlertPreview(data);
 $('eventPreview').textContent=!data.date||!data.time?'':!due?tCopy('Choose a valid date and time.'):due<=new Date()?tCopy('That alert time has passed.'):tCopy('Alert')+': '+fmt(due,{year:'numeric',month:'short',day:'numeric',hour:'numeric',minute:'2-digit',...(typeof db.clock24==='boolean'?{hour12:!db.clock24}:{})});
 return due;
}
function commitEvent(form){
 const data=Object.fromEntries(new FormData(form)),due=eventTiming(form);
 data.title=data.title.trim();
 if(!data.title){$('eventPreview').textContent=tCopy('Enter an event name.');$('eventTitle').focus();return;}
 if(!due||due<=new Date())return;
 const advanceDays={'On the day':0,'1 day before':1,'3 days before':3,'1 week before':7}[data.advance];
 const error=send('save',{id:form.dataset.id,...data,repeat:data.repeat==='Yearly'?'yearly':'none',event:true,advanceDays},form.dataset.actionBinding);
 if(error){$('eventPreview').textContent=tCopy(error);return;}
 pull();hadSavedReminder=true;lastDone='';notice=saveNotice('Event saved.');saveFeedbackAlert={message:notice,alert:savedAlert()};page='Events';eventFilter='All';render();closeSheet();$('screen').scrollTop=0;
}

