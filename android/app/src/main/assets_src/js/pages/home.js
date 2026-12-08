function render(){
 const day=tasks.filter(x=>x.date===days(0)), left=day.filter(x=>!x.done), week=tasks.filter(x=>x.date>=days(0)&&x.date<=days(6)), high=tasks.filter(x=>['high','urgent'].includes(x.priority)&&!x.done);
 $('nav').innerHTML=[['Home','home'],['Tasks','tasks'],['Add','mic'],['Plan','plan'],['Events','events']].map(([k,ic])=>k==='Add'
 ?LCopy`<button class="add" id="addBtn" data-speaking="${$('sheet').dataset.screen==='speak'}" aria-label="Voice assistant"><strong>${I(ic)}</strong><span>Speak</span></button>`
 :`<button data-page="${k}" ${page===k?'aria-current="page"':''}>${I(ic)}<span>${(k==='Profile'?ui2(0):tCopy(k==='Plan'?'Planner':k))}</span></button>`).join('');
 $('brandHome').setAttribute('aria-label','PingMee · '+tCopy('Home'));$('brandCaption').textContent=rcopy('Your Personal Reminder','आपका रिमाइंडर साथी');$('phone').dataset.dark=String(dark);$('phone').dataset.page=page;if($('themeToggle')){$('themeToggle').setAttribute('aria-pressed',String(dark));$('themeToggle').setAttribute('aria-label',dark?rcopy('Switch to light mode','लाइट मोड चालू करें'):rcopy('Switch to dark mode','डार्क मोड चालू करें'));$('themeToggle').innerHTML=dark?'<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="12" r="4"/><path d="M12 2v2m0 16v2M4.93 4.93l1.41 1.41m11.32 11.32 1.41 1.41M2 12h2m16 0h2M4.93 19.07l1.41-1.41m11.32-11.32 1.41-1.41"/></svg>':'<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="M21 12.79A9 9 0 1 1 11.21 3 7 7 0 0 0 21 12.79Z"/></svg>';}$('settingsBtn').setAttribute('aria-label',ui2(0));$('settingsBtn').innerHTML=profileAvatar('top-avatar');if(page==='Profile')$('settingsBtn').setAttribute('aria-current','page');else $('settingsBtn').removeAttribute('aria-current');$('notificationsBtn').setAttribute('aria-label',ui2(1));if(page==='Notifications')$('notificationsBtn').setAttribute('aria-current','page');else $('notificationsBtn').removeAttribute('aria-current');$('notificationsBtn').innerHTML=layoutIcon('bell')+(unreadAlertRows().length?'<span class="notice-dot" aria-hidden="true"></span>':'');
 let body='';
 if(page==='Home')body=refHome(day,left);
 if(page==='Briefing')body=refBriefingPage();
 if(page==='Plan')body=plannerMode==='month'?monthPage():plannerMode==='agenda'?agendaPage():planPage();
 if(page==='Tasks')body=refTasksPage();
 if(page==='Events')body=refEventsPage();
 if(page==='Profile')body=profilePage();
 if(page==='Notifications')body=notificationPage();
 if(page==='Voice'||page==='Language')body=refPreferencePage(page);
 if(page==='Tasks')body+=checklistCards();
 if(page==='Home'||page==='Tasks'||page==='Plan'||page==='Events')body=permissionStrip()+body;
 $('screen').innerHTML=(isPreview?'<div class="preview-note">Browser preview · sample data <button id="previewTour">Welcome</button> <button id="resetPreview">Reset</button></div>':'')+(notice?`<div class="feedback"><p class="message" role="status">${esc(tCopy(notice))}</p>${saveFeedbackAlert?.message===notice?alertSettingsButton(saveFeedbackAlert.alert):''}${lastDone?mCopy('<button class="btn soft" id="undoDirect">Undo</button>'):''}</div>`:'')+body;
 $('phone').style.setProperty('--ref-orb',`url("${referenceArt.orb}")`);
 if(applied!==dark){applied=dark;RemindNative.screen(dark);}
 if(page==='Voice')RemindNative.voices(db.settings.language);
}
let planDay=days(0),weekOffset=0;
function shiftDate(date,by){const d=parseDate(date);d.setDate(d.getDate()+by);return key(d);}
function weekStart(offset){
 const day=days(0), weekday=parseDate(day).getDay();
 const start=Number.isInteger(db.weekStartsOn)&&db.weekStartsOn>=0&&db.weekStartsOn<=6?db.weekStartsOn:1;
 return shiftDate(day,-((weekday-start+7)%7)+offset*7);
}
function weekRange(){
 const a=weekStart(weekOffset),b=shiftDate(a,6);
 return {a,b};
}
function shiftWeek(n){
 weekOffset=Math.max(-52,Math.min(52,weekOffset+n));
 const {a,b}=weekRange();
 planDay=weekOffset===0?days(0):(planDay>=a&&planDay<=b?planDay:a);render();
}

const timeOrder=x=>x.date+'T'+x.time;
const dateClock=()=>{const n=new Date();return key(n)+'T'+String(n.getHours()).padStart(2,'0')+':'+String(n.getMinutes()).padStart(2,'0')};
const shortDate=k=>new Intl.DateTimeFormat(displayLocale(),{day:'numeric',month:'short'}).format(new Date(k+'T12:00:00'));
const layoutIcon=n=>I(n).replace('<svg','<svg class="iconsvg"');
function timelineRows(xs){
 const ranges=[['Morning',0,12],['Afternoon',12,17],['Evening',17,24]];
 const groups=ranges.map(([label,start,end])=>[label,xs.filter(x=>Number(x.time.slice(0,2))>=start&&Number(x.time.slice(0,2))<end)]).filter(([,items])=>items.length);
 return groups.length?groups.map(([label,items])=>`<div class="timeline-group"><div class="timeline-label">${tCopy(label)}</div>${rows(items)}</div>`).join(''):mCopy('<p>No tasks for this day.</p>');
}
let mascotCount=0;function mascot(){const n=++mascotCount;return `<span class="orb" aria-hidden="true"><svg viewBox="0 0 120 120"><defs><linearGradient id="shell${n}" x2=".8" y2="1"><stop stop-color="#fff"/><stop offset=".6" stop-color="#e1d6fc"/><stop offset="1" stop-color="#8b6ad6"/></linearGradient><linearGradient id="face${n}" x2="1" y2="1"><stop stop-color="#30205d"/><stop offset="1" stop-color="#100e35"/></linearGradient></defs><ellipse cx="60" cy="97" rx="28" ry="16" fill="url(#shell${n})"/><rect x="13" y="37" width="16" height="34" rx="8" fill="#9872e8"/><rect x="91" y="37" width="16" height="34" rx="8" fill="#9872e8"/><rect x="22" y="18" width="76" height="72" rx="34" fill="url(#shell${n})" stroke="#c9b6ef"/><rect x="30" y="30" width="60" height="47" rx="22" fill="url(#face${n})"/><path d="M39 51q6-10 12 0m18 0q6-10 12 0M53 59q7 8 14 0" stroke="#9fcfff" stroke-width="3.6" fill="none" stroke-linecap="round"/><circle cx="60" cy="96" r="5" fill="#8954ed"/><path d="M52 13h16" stroke="#b08af1" stroke-width="5" stroke-linecap="round"/></svg></span>`}
function homeTaskRows(items,next){
 return sorted(items).map(x=>{
  const warning=alertLabel(x);
  const details=[x.date!==days(0)?shortDate(x.date):'',timeLabel(x.time),x.category!=='Personal'?tCopy(x.category):'',tCopy(warning)].filter(Boolean);
  const emphasis=['high','urgent'].includes(x.priority)&&!x.done;
  return `<div class="home-task ${x.done?'finished':''}">
   <button class="home-task-check" type="button" ${x.done?'disabled':`data-done-task="${esc(x.id)}"`} aria-label="${x.done?'Completed':'Complete '+esc(x.title)}">${layoutIcon('check')}</button>
   <button class="home-task-text has-task-icon" type="button" data-edit-task="${esc(x.id)}" aria-label="${x.done?'Schedule again: ':'Edit '}${esc(x.title)}">${taskIcon(x)}<span class="task-copy"><strong>${esc(x.title)}</strong><span>${esc(details.join(' · '))}</span></span></button>
   ${emphasis?`<span class="home-task-note">${tCopy(x.priority==='urgent'?'Urgent':'Important')}</span>`:next?.id===x.id?LCopy`<span class="home-task-note">Next</span>`:''}
  </div>`;
 }).join('');
}
function homePage(day,left){
 const next=sorted(tasks.filter(x=>!x.done&&timeOrder(x)>=dateClock()))[0];
 const later=sorted(tasks.filter(x=>!x.done&&x.date>days(0)))[0];
 return LCopy`<div class="today-head"><div><p>${fmt(new Date(),{weekday:'long',day:'numeric',month:'long'})}</p><h2>Today</h2></div><button type="button" class="btn home-add" id="manualBtn">${layoutIcon('plus')} <span>Add task</span></button></div>
 ${!db.notifications&&left.length?`<div class="home-alert-banner">${layoutIcon('bell')}<span>${esc(tCopy('Notifications are off'))}</span><button type="button" class="btn soft" data-native="notifications">${esc(tCopy('Enable'))}</button></div>`:''}
 <section class="home-list"><div class="agendahead"><h3>Tasks</h3><div class="home-list-actions">${left.length>1?LCopy`<button class="btn soft" data-day="${days(0)}">Review</button>`:''}${left.length?LCopy`<button type="button" id="briefBtn" class="home-listen" aria-label="Read today’s tasks">${layoutIcon('play')} Listen</button>`:''}</div></div>
 ${day.length?homeTaskRows(day,next):mCopy('<p>No tasks today.</p>')}<span class="sr-home" id="briefStatus" role="status"></span></section>
 ${later?LCopy`<section class="home-list"><div class="agendahead"><h3>Coming up</h3></div>${homeTaskRows([later],null)}</section>`:''}
 <div class="home-shortcut-line"><button data-page="Plan">${layoutIcon('plan')} <span>Plan week</span></button><button id="addEvent">${layoutIcon('events')} <span>New event</span></button></div>`;
}
