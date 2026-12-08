function renderDeck(){
 const d=deck;if(!d)return;
 $('panel').classList.add('deck-panel');
 const i=d.history.length,n=d.list.length,x=d.list[i];
 const done=d.history.filter(v=>v==='done').length, skip=i-done;
 const progress=Array.from({length:n},(_,j)=>`<i class="${d.history[j]||(j===i?'current':'')}"></i>`).join('');
 const undo=LCopy`<button class="btn soft" id="undoCard" ${i?'':'disabled'}>Undo</button>`;
 if(!x){
  sheetHtml(tCopy('Review tasks'),LCopy`<p class="small">${dateLabel(d.day)}</p><div class="deckprogress" aria-hidden="true">${progress}</div>
   <div class="summary"><strong>${tCopy(n?'Review complete':'No pending tasks')}</strong><p>${n?`${tCopy('Done')}: ${done} · ${tCopy('Pending')}: ${skip}`:'No pending tasks for this day.'}</p></div>
   <div class="buttons"><button class="btn" id="saveCloseDeck">Close</button>${skip?mCopy('<button class="btn soft" id="reviewSkipped">Review pending</button>'):''}${i?undo:''}</div>`);return;
 }
 sheetHtml(tCopy('Review tasks'),LCopy`<div class="agendahead"><p class="small">${dateLabel(d.day)}</p><p class="small" role="status">${languageCode==='en'?'Task '+(i+1)+' of '+n:tCopy('Task')+' '+(i+1)+'/'+n}</p></div>
 <div class="deckprogress" aria-hidden="true">${progress}</div>
 <div class="deckstage ${i+1<n?'stack':''}"><article class="swipe-card" id="swipeCard" tabindex="0" aria-describedby="swipeHint">
 <span class="stamp" aria-hidden="true"></span>${['high','urgent'].includes(x.priority)?mCopy('<span class="badge">Important</span>'):''}${taskIcon(x)}<h3>${esc(x.title)}</h3><p>${timeLabel(x.time)} · ${dateLabel(x.date)}</p></article></div>
 <div class="deck-actions"><button class="btn soft" data-swipe="skip">← Skip</button><button class="btn done-button" data-swipe="done">Done →</button></div>
 <div class="deck-footer"><p id="swipeHint" class="hint">Skipping leaves the task pending.</p>${undo}</div>`);
 const card=$('swipeCard');
 card.addEventListener('pointerdown',e=>{
  if(!e.isPrimary||e.button!==0||swipeBusy)return;
  gesture={id:e.pointerId,x:e.clientX,y:e.clientY};card.setPointerCapture(e.pointerId);card.classList.add('grabbing');
 });
 const reset=()=>{gesture=null;card.classList.remove('grabbing');card.style.removeProperty('--x');card.style.removeProperty('--rot');delete card.dataset.direction;};
 card.addEventListener('pointermove',e=>{
  if(!gesture||e.pointerId!==gesture.id)return;
  const x=e.clientX-gesture.x,y=e.clientY-gesture.y;if(Math.abs(y)>Math.abs(x)*1.15)return;
  card.style.setProperty('--x',Math.max(-330,Math.min(330,x))+'px');card.style.setProperty('--rot',Math.max(-12,Math.min(12,x/17))+'deg');
  if(Math.abs(x)>28){const done=(x>0)!==isRtl();card.dataset.direction=done?'done':'skip';card.querySelector('.stamp').textContent=tCopy(done?'Done':'← Skip');}else delete card.dataset.direction;
 });
 card.addEventListener('pointerup',e=>{
  if(!gesture||e.pointerId!==gesture.id)return;
  const x=e.clientX-gesture.x,y=e.clientY-gesture.y;reset();
  const threshold=Math.max(64,Math.min(105,card.clientWidth*.24));
  if(Math.abs(x)>=threshold&&Math.abs(x)>Math.abs(y)*1.15)finishCard((x>0)!==isRtl()?'done':'skip');
 });
 card.addEventListener('pointercancel',reset);card.addEventListener('lostpointercapture',reset);
 card.focus({preventScroll:true});
}
function finishCard(action){
 if(!deck||swipeBusy||!['done','skip'].includes(action))return;
 const d=deck,x=d.list[d.history.length];if(!x)return;
 if(action==='done'){
  const error=send('done',{id:x.id});
  if(error){$('swipeHint').textContent=tCopy(error);return;}
 }
 x.done=action==='done';d.history.push(action);swipeBusy=true;
 const card=$('swipeCard');if(card){
  card.dataset.direction=action;card.querySelector('.stamp').textContent=tCopy(action==='done'?'Done':'← Skip');
  card.classList.add('leaving');const right=(action==='done')!==isRtl();card.style.setProperty('--x',right?'120%':'-120%');card.style.setProperty('--rot',right?'12deg':'-12deg');
 }
 const after=()=>{if(deck!==d)return;swipeBusy=false;pull();render();renderDeck()};
 if(window.matchMedia&&window.matchMedia('(prefers-reduced-motion: reduce)').matches)after();else setTimeout(after,185);
}
function undoCard(){
 if(!deck||swipeBusy||!deck.history.length)return;
 const i=deck.history.length-1,item=deck.list[i];
 if(deck.history[i]==='done'){
   const error=send('undoDone',{id:item.id});
   if(error){const hint=$('swipeHint')||$('panel').querySelector('.summary p');if(hint)hint.textContent=tCopy(error);return;}
   item.done=false;
 }
 deck.history.pop();pull();render();renderDeck();
}
const localDay=s=>{const [y,m,d]=s.split('-').map(Number);return Date.UTC(y,m-1,d)/86400000};
function taskForm(t={}){
  const now=new Date(), suggestion=new Date(now);
  suggestion.setMinutes(Math.floor(now.getMinutes()/30)*30+30,0,0);
  const k=t.date||(t.time===undefined?key(suggestion):days(0));
  const suggestedTime=k===key(suggestion)?String(suggestion.getHours()).padStart(2,'0')+':'+String(suggestion.getMinutes()).padStart(2,'0'):'09:00';
  const clock=t.time===undefined?suggestedTime:t.time;
  const more=true;
  sheetHtml(tCopy(t.done?'Schedule again':t.id?'Edit reminder':'New reminder'),LCopy`<form id="reviewForm" data-id="${esc(t.id||'')}" data-note-id="${esc(t.linkedNoteId||'')}">${t.id?'':artHero(rcopy('Add reminder','रिमाइंडर जोड़ें'),rcopy('Choose a name, date and time.','नाम, तारीख और समय चुनें।'),'','left','h3')}<label for="title">Task name</label><input id="title" name="title" dir="auto" maxlength="120" required value="${esc(t.title||'')}"><div class="form-two"><div><label for="date">Date</label><input type="date" id="date" name="date" required value="${esc(k)}"></div><div><label for="time">Time</label><input type="time" id="time" name="time" required value="${esc(clock||'')}"></div></div>
  <details class="task-options" ${more?'open':''}><summary>Repeat, priority and category</summary><label for="reminderNotes">Notes</label><textarea id="reminderNotes" name="notes" dir="auto" maxlength="1000">${esc(t.notes||'')}</textarea><div class="form-two"><div><label for="priority">Priority</label><select id="priority" name="priority">${['medium','low','high','urgent'].map(x=>`<option value="${x}" ${choice(x,t.priority||'medium')}>${tCopy(x)}</option>`).join('')}</select></div><div><label for="repeat">Repeat</label><select id="repeat" name="repeat">${['none','daily','weekly','monthly','yearly'].map(x=>`<option value="${x}" ${choice(x,t.repeat||'none')}>${tCopy(x)}</option>`).join('')}</select></div></div>
  <label for="category">Category</label><select id="category" name="category">${['Personal','Work','Health','Study','Bills','Other'].map(x=>`<option value="${x}" ${choice(x,t.category||'Personal')}>${tCopy(x)}</option>`).join('')}</select>
  ${!isPreview&&db.alarmModeSupported?`<label class="alarm-mode-toggle"><input id="alarmMode" name="alarmMode" type="checkbox" ${(t.alarmMode??!t.id)?'checked':''}><span><strong>${esc(rcopy('Alarm mode','अलार्म मोड'))}</strong><small>${esc(rcopy('Sound and vibration. Alerts repeat about every 5 minutes until Done or Snooze. Android may delay them.','आवाज़ और कंपन। Done या Snooze तक अलर्ट लगभग हर 5 मिनट में दोहरता है। Android इसे देर से भेज सकता है।'))}</small></span></label>
  <div class="alarm-voice-options"><label for="alarmVoice">${esc(rcopy('Alarm sound','अलार्म की आवाज़','Звук будильника'))}</label><select id="alarmVoice" name="alarmVoice"><option value="ring" ${t.alarmVoice?'':'selected'}>${esc(rcopy('Ringtone','रिंगटोन','Мелодия'))}</option><option value="voice" ${t.alarmVoice?'selected':''}>${esc(rcopy('Voice only (3 announcements)','सिर्फ आवाज़ (3 बार)','Только голос (3 раза)'))}</option></select>
  <label class="alarm-mode-toggle alarm-spoken-type"><input id="alarmSpokenType" name="alarmSpokenType" type="checkbox" ${t.alarmSpokenType?'checked':''}><span><strong>${esc(rcopy('Say reminder type when locked','लॉक स्क्रीन पर रिमाइंडर का प्रकार बोलें','Называть тип напоминания при блокировке'))}</strong><small>${esc(rcopy('For example, “It’s time to take your medicine.” Anyone nearby may hear it.','जैसे, “दवाई लेने का वक्त हो गया है।” पास वाले भी सुन सकते हैं।','Например, «Пора принять лекарство». Люди рядом могут услышать.'))}</small></span></label>
  ${!db.alarmVoiceAvailable?`<p class="small">${esc(rcopy('No voice for this language yet. Voice only will vibrate without ringing.','इस भाषा की आवाज़ अभी उपलब्ध नहीं है। सिर्फ आवाज़ चुनने पर बिना रिंगटोन के कंपन होगा।','Для этого языка голос пока недоступен. Будет только вибрация, без мелодии.'))}</p>`:''}</div>
  ${!db.alarmFullScreen?`<p class="small">${esc(rcopy('Without full-screen access, the alarm shows as a notification on the lock screen.','फुल-स्क्रीन की अनुमति के बिना अलार्म लॉक स्क्रीन पर नोटिफ़िकेशन की तरह दिखेगा।'))}</p><button class="btn soft" type="button" data-native="alarm-full-screen">${esc(rcopy('Allow full-screen alarms','फुल-स्क्रीन अलार्म की अनुमति दें'))}</button>`:''}`:''}
  </details>${linkedQuickNotesMarkup(t.cloudId)}<p id="validation" class="message" role="alert"></p>
  <div class="buttons"><button class="btn" type="submit">Save reminder</button>${t.id?LCopy`<button class="btn soft" type="button" data-delete-item="${esc(t.id)}">Delete</button>`:''}</div></form>`);
  bindLinkedQuickNotes();
}
function commitTask(form){
  const data=Object.fromEntries(new FormData(form));
  data.title=data.title.trim();
  if(!data.title){$('validation').textContent=tCopy('Enter a task name.');$('title').focus();return;}
  if(!data.date||!data.time||new Date(data.date+'T'+data.time)<=new Date()){$('validation').textContent=tCopy('Choose a future date and time.');return;}
  if(form.elements.alarmSpokenType)data.alarmSpokenType=form.elements.alarmSpokenType.checked;
  if(form.elements.alarmMode)data.alarmMode=form.elements.alarmMode.checked;
  else delete data.alarmMode;
  const error=send('save',{id:form.dataset.id,...data,event:false});
  if(error){$('validation').textContent=tCopy(error);return;}
  pull();if(form.dataset.noteId){const id=String(db.lastSavedAlerts?.[0]?.id||'');attachSavedQuickNote(form.dataset.noteId,tasks.find(t=>String(t.id)===id));}hadSavedReminder=true;lastDone='';notice=saveNotice('Reminder saved.');saveFeedbackAlert={message:notice,alert:savedAlert()};
  const fromPlan=page==='Plan';closeSheet();filter='All';if(fromPlan){planDay=data.date;const delta=localDay(data.date)-localDay(weekStart(0));weekOffset=Math.max(-52,Math.min(52,Math.floor(delta/7)));}else page='Tasks';render();
}
let plannerRevision=0, pendingPeriod=null;
