function plannerButton(label,run){
  const box=$('chat');if(!box)return;
  const b=document.createElement('button');b.type='button';b.className='btn secondary small';b.textContent=label;b.onclick=run;box.appendChild(b);box.scrollTop=box.scrollHeight;
}
function planForm(p){
  modal(tCopy('Review your plan'),LCopy`<div class="notice">Checklists don’t set alerts. Add a reminder to a step if needed.</div>
  <form id="checklistForm" class="form" data-action-binding="${esc(db.actionBinding||'')}"><div class="field"><label>Plan name<input name="title" value="${esc(p.title)}" maxlength="120" required></label></div>
  ${p.steps.map((step,i)=>LCopy`<div class="field"><label>Step ${i+1}<input data-step value="${esc(step.slice(0,120))}" maxlength="120" required></label></div>`).join('')}
  <p class="form-error" role="alert"></p><div class="modal-actions"><button class="btn" type="submit">${I('check')} Save checklist</button></div></form>`);
  $('checklistForm').onsubmit=e=>{
    e.preventDefault();const form=e.target;
    const error=send('saveChecklist',{title:form.elements.title.value,steps:[...form.querySelectorAll('[data-step]')].map(x=>x.value)},form.dataset.actionBinding);
    if(error){form.querySelector('.form-error').textContent=tCopy(error);return;}
    closeSheet();pull();openPage('Tasks');notify(tCopy('Checklist saved.'));
  };
}
function checklistCards(){
  const lists=db.checklists||[];
  if(!lists.length)return '';
  return `<div class="planner-checklists">${lists.slice().reverse().map(list=>LCopy`<section class="card">
   <div class="section-head"><div><div class="eyebrow">Checklist · ${list.steps.filter(x=>x.done).length}/${list.steps.length}</div><h2>${esc(list.title)}</h2></div><button class="icon-btn" data-action="delete-checklist" data-list="${esc(list.id)}" aria-label="Delete checklist">${I('trash')}</button></div>
   ${list.steps.map((step,i)=>LCopy`<div class="check-step"><button class="check ${step.done?'done':''}" data-action="toggle-checklist" data-list="${esc(list.id)}" data-index="${i}" aria-label="${step.done?'Mark pending':'Mark done'}: ${esc(step.text)}">${step.done?I('check'):''}</button><div class="${step.done?'finished':''}">${esc(step.text)}</div><button class="link" data-action="remind-step" data-list="${esc(list.id)}" data-index="${i}" aria-label="Set reminder: ${esc(step.text)}">Remind</button></div>`).join('')}
  </section>`).join('')}</div>`;
}
function finishReminder(p,chosen,rev,spoken=false){
 if(rev!==plannerRevision||!voiceContextValid())return;
 const time=chosen||p.time;
 if(!p.date||!time||!p.title){taskForm({title:p.title||'',date:p.date||undefined,time:time||''});return;}
 reviewSpokenReminder(p,p.date,time,spoken);
}
function choosePeriod(p,time,rev,spoken){
 if(rev!==plannerRevision)return;
 if(p.direct)reviewSpokenReminder(p,p.date,time,spoken);
 else taskForm({title:p.title||'',date:p.date||undefined,time});
}
function priorCommand(input,spoken=false){
 const q=String(input).trim().slice(0,2000);if(!q)return;
 if(pendingPeriod&&pendingPeriod.rev===plannerRevision){
  const choice=periodOf(q);
  if(choice>=0){const x=pendingPeriod;pendingPeriod=null;bubble(q,'user');choosePeriod(x.p,x.p.choices[choice],x.rev,spoken);return;}
  if(q.length<12){bubble(tCopy('Subah ya shaam?'));if(spoken)spokenReply('सुबह या शाम?','Morning or evening?');return;}
 }
 pendingPeriod=null;
 const rev=++plannerRevision;bubble(q,'user');
 let p;try{p=JSON.parse(RemindNative.plan(q));}catch{bubble(tCopy('Couldn’t read that. Add the reminder by hand.'));return;}
 if(['today','week','plan'].includes(p.kind)){
  bubble(tCopy('Tell me which reminder to set.'));return;
 }
 if(p.kind==='clarify'){
  bubble(tCopy(p.question));pendingPeriod={p,rev};
  if(spoken&&spokenSession){const reply=voiceReplyTag||'en-IN';voiceFollowup(reply.startsWith('hi')?'सुबह या शाम?':'Morning or evening?',reply);}
  else if(spoken)spokenReply('सुबह या शाम?','Morning or evening?');
  for(const t of p.choices)plannerButton(timeLabel(t),()=>{if(pendingPeriod?.rev===rev&&rev===plannerRevision){pendingPeriod=null;choosePeriod(p,t,rev,spoken);}});
  return;
 }
 if(p.kind==='reminder'&&p.direct){reviewSpokenReminder(p,p.date,p.time,spoken);return;}

 if(p.kind==='manual'||p.kind==='reminder'){
  bubble(tCopy(p.question||'Review this reminder before saving.'));
  plannerButton(tCopy('Review reminder'),()=>{if(rev===plannerRevision)taskForm({title:p.title||'',date:p.date||undefined,time:p.time||''});});return;
 }
 bubble(tCopy(p.question||'Try a shorter request.'));
}
// Reminders only. Speak never dials anyone or sends a message.
let assistantDraft=null;
const asDigits=s=>String(s).replace(/[०-९]/g,x=>String(x.charCodeAt(0)-0x966));
const standardPeriods=s=>String(s).replace(/(?<=\d[\s\u00a0]*)([ap])\s*\.\s*m\.?(?![\p{L}\p{M}\p{N}])/giu,(_,p)=>p.toLowerCase()+'m');
const asWords=s=>asDigits(s).normalize('NFKC').trim().replace(/[.!?,।]+$/u,'').trim();
const asTrim=s=>s.replace(/^[\s,;:–—-]+|[\s,;:–—-]+$/gu,'').trim();
const asMorning=/(?:\b(?:subah|savera|morning|am)\b|सुबह|सवेरे)/iu;
const asEvening=/(?:shām|\b(?:shaam|sham|evening|raat|night|afternoon|dopahar|dophar|dopehar|dupehar|pm)\b|शाम|रात|दोपहर)/iu;
const asDateRE=/(\b\d{4}-\d{2}-\d{2}\b|(?<![\p{L}\p{M}\p{N}])(?:(?:the )?day after tomorrow|today|tomorrow|tonight|parso|parson|aaj|kal|परसों|परसो|आज|कल)(?![\p{L}\p{M}\p{N}]))/iu;
const asTimeRE=/(?:\bat\s+)?(?<![\p{L}\p{M}\p{N}:-])(\d{1,2})(?:\s*[:.]\s*(\d{2}))?(?:\s*(am|pm|a\.m\.|p\.m\.|baje|bajey|बजे))?(?![\p{L}\p{M}\p{N}:-])/iu;
const hindiClockHours=[
 ['ek','एक'],['do','दो'],['teen','तीन'],['chaar','char','चार'],['paanch','panch','पाँच','पांच'],
 ['chhe','chhah','छह'],['saat','सात'],['aath','aathh','आठ'],['nau','नौ'],['das','dus','दस'],
 ['gyarah','gyaarah','ग्यारह'],['baarah','barah','बारह']
];
function hindiHourDigits(text){
 const re=new RegExp('(?<![\\p{L}\\p{M}\\p{N}])('+hindiClockHours.flat().join('|')+')(?=\\s+(?:baje|bajey|बजे)(?![\\p{L}\\p{M}]))','giu');
 return text.replace(re,(_,word)=>String(hindiClockHours.findIndex(list=>list.includes(word.toLowerCase()))+1));
}
const voiceWeekdayNames=[['sunday','रविवार','ravivar'],['monday','सोमवार','somvar','somwar'],['tuesday','मंगलवार','mangalvar','mangalwar'],['wednesday','बुधवार','budhvar','budhwar'],['thursday','गुरुवार','guruvar','guruwar'],['friday','शुक्रवार','shukravar','shukrawar'],['saturday','शनिवार','shanivar','shaniwar']];
const voiceWeekdayRE=new RegExp('(?<![\\p{L}\\p{M}\\p{N}])(?:(next|this|coming|agla|agle|अगले|अगला|इस|on|every|har|हर)\\s+)?('+voiceWeekdayNames.flat().join('|')+')(?:\\s+(?:ko|को))?(?![\\p{L}\\p{M}\\p{N}])','giu');
function voiceWeekdaySlots(text,now=new Date()){
 const matches=[...text.matchAll(voiceWeekdayRE)];
 if(!matches.length)return {matched:false,date:null,invalid:false,rest:text};
 const m=matches[0], qualifier=(m[1]||'').toLowerCase(), index=voiceWeekdayNames.findIndex(xs=>xs.includes(m[2].toLowerCase()));
 const after=text.slice(m.index+m[0].length),before=text.slice(0,m.index);
 // A bare weekday inside a task name may not be a date. Only consume an anchored date phrase.
 const anchored=!!qualifier||/\s+(?:ko|को)$/iu.test(m[0])||(!before.trim()&&!after.trim())||/^\s+(?:at\b|\d|सुबह|शाम|subah\b|shaam\b|morning\b|evening\b)/iu.test(after);
 if(!anchored)return {matched:false,date:null,invalid:true,rest:text};
 const offset=(index-now.getDay()+7)%7;
 const invalid=matches.length!==1||(!['','on','coming','every','har','हर'].includes(qualifier))||offset===0;
 const date=new Date(now.getFullYear(),now.getMonth(),now.getDate()+offset,12);
 return {matched:true,date:invalid?null:key(date),invalid,rest:text.slice(0,m.index)+' '+after};
}
const voiceRelativeRE=/(?:\b(?:in|after)\s+(\d{1,4})\s*(minutes?|mins?|hours?|hrs?)\b|(?<![\p{L}\p{N}])(?:\d{1,4})(?!\d)\s*(?:minute|minutes|mins?|ghante|ghanta|मिनट|घंटे|घंटा)\s*(?:ke\s+baad|के\s+बाद|mein|me|baad|में|बाद)(?![\p{L}\p{M}]))/giu;
const voiceCategories=['Personal','Work','Health','Study','Bills','Other'];
function reminderVoiceCategory(title){
 const q=String(title||'');
 if(/(?<![\p{L}\p{M}])(?:medicine|medication|prescription|dawa(?:i)?|davai|dawai|tablet|doctor|hospital|clinic|दवा|दवाई|गोली|डॉक्टर|अस्पताल)(?![\p{L}\p{M}])/iu.test(q))return 'Health';
 if(/(?<![\p{L}\p{M}])(?:bill|bills|rent|emi|बिल|किराया)(?![\p{L}\p{M}])/iu.test(q))return 'Bills';
 if(/(?<![\p{L}\p{M}])(?:homework|revision|exam|परीक्षा|होमवर्क)(?![\p{L}\p{M}])/iu.test(q))return 'Study';
 if(/(?<![\p{L}\p{M}])(?:office|client|ऑफिस|दफ़्तर)(?![\p{L}\p{M}])/iu.test(q))return 'Work';
 return 'Personal';
}
const englishClockHours=['one','two','three','four','five','six','seven','eight','nine','ten','eleven','twelve'];
function normalizeFullClock(text){
 const hi=hindiClockHours.flat().join('|'),en=englishClockHours.join('|');
 const leading=new RegExp('((?:शाम|सुबह|दोपहर|रात|shaam|sham|subah|dopahar|raat)\\s+(?:के|ke|को|ko)\\s+)('+hi+')(?![\\p{L}\\p{M}])','giu');
 const english=new RegExp('\\bat\\s+('+en+')(?=\\s*(?:[ap]m\\b|[ap]\\.m\\.|(?:in the|this)\\s+(?:morning|evening|afternoon)\\b|o[’\\x27]clock\\b)|$)','giu');
 return text.replace(leading,(_,prefix,hour)=>prefix+(hindiClockHours.findIndex(x=>x.includes(hour.toLowerCase()))+1))
  .replace(english,(_,hour)=>'at '+(englishClockHours.indexOf(hour.toLowerCase())+1))
  .replace(/(\bat\s+\d{1,2})\s+(?:in the|this)\s+(morning|evening|afternoon)\b/giu,'$1 $2')
  .replace(/(\bat\s+\d{1,2})\s+o[’']clock\b/giu,'$1');
}
function normalizeClockReply(text){
 const english=englishClockHours;
 const hrs=[...hindiClockHours.flat(),...english].join('|');
 const words='(?:in the )?(?:morning|evening|afternoon|night|am|pm|subah|savera|shaam|sham|raat|dopahar|सुबह|शाम|रात|दोपहर)';
 const m=text.match(new RegExp('^('+words+'(?:\\s+(?:ke|के|ko|को))?\\s+)?('+hrs+')(?:\\s+(?:baje|bajey|बजे|o[’\\x27]clock))?(\\s+'+words+')?$','iu'));
 if(!m)return text;
 const h=m[2].toLowerCase(),hi=hindiClockHours.findIndex(xs=>xs.includes(h));
 return [m[1]||'',String((hi>=0?hi:english.indexOf(h))+1)+' बजे',(m[3]||'').replace(/in the /iu,'')].join(' ').trim();
}
// Restrict transcript repairs to time slots or tokens next to an explicit clock.
function repairSpokenClock(text,expectTime){
 const part=[
  ['sha\\s+am|शाम्','shaam'],['subha|subahh|su\\s+bah|सुब्ह|सुभा','subah'],
  ['dopher|dop\\s+har|दो\\s+पहर|दुपहर','dopahar']
 ];
 for(const [pattern,replacement] of part){
  const boundary='(?<![\\p{L}\\p{M}\\p{N}])(?:'+pattern+')(?![\\p{L}\\p{M}\\p{N}])';
  text=text.replace(new RegExp(boundary+'(?=\\s+(?:(?:ke|के|ko|को)\\s+)?\\d{1,2}(?:\\s*[:.]\\s*\\d{2}|\\s*(?:[ap]m|bajey?|बजे))(?![\\p{L}\\p{M}\\p{N}]))','giu'),replacement);
  if(expectTime)text=text.replace(new RegExp('^(?:'+pattern+')$','iu'),replacement);
 }
 text=text.replace(/(?<![\p{N}:.+-])(\d{1,2})\s+(?:thirty|तीस)(?=\s+(?:baje|bajey|बजे)(?![\p{L}\p{M}]))/giu,'$1:30')
  .replace(/(?<![\p{N}:])(\d{1,2})\s+([0-5]\d)(?=\s+(?:baje|bajey|बजे)(?![\p{L}\p{M}]))/giu,'$1:$2')
  .replace(/(?<!\d)(\d{1,2}:[0-5])[oO](?=\s*(?:am|pm|baje|bajey|बजे)(?![\p{L}\p{M}]))/giu,(_,n)=>n+'0')
  .replace(/(?<=\d\s*)([ap])\s+(?:\.\s*)?m\.?(?![\p{L}\p{M}])/giu,(_,p)=>p.toLowerCase()+'m');
 if(expectTime){
  text=text.replace(/^([ap])\s*\.?\s*m\.?$/iu,(_,p)=>p.toLowerCase()+'m');
  text=text.replace(/^(\d{1,2}:[0-5])[oO]$/u,(_,n)=>n+'0');
 }
 return text;
}
const clockChoicesRE=/(?<![\p{N}:/-])\d{1,2}(?:\s*[:.]\s*\d{2})?(?:\s*(?:am|pm|bajey?|बजे))?\s*(?:\b(?:or|ya)\b|या|\.{2,}|…)\s*\d{1,2}(?:\s*[:.]\s*\d{2})?(?:\s*(?:am|pm|bajey?|बजे))?(?![\p{N}:/-])/giu;
function isClockChoice(match,index,text,expectTime=false){
 // Do not mistake quantities such as "buy 5 or 6 pillows at 7 PM"
 // for two different clocks. The marker must belong to this phrase.
 return expectTime||/(?:[:.]\s*\d{2}|\b[ap]m\b|bajey?|बजे)/iu.test(match)
  ||/(?:\bat\b|\b(?:shaam|subah|raat|dopahar|morning|evening)\b|सुबह|शाम|रात|दोपहर)\s*$/iu.test(text.slice(Math.max(0,index-30),index));
}
function hasClockChoices(text,expectTime=false){
 return [...text.matchAll(clockChoicesRE)].some(m=>isClockChoice(m[0],m.index,text,expectTime));
}
function repairSpokenTitle(title){
 return String(title)
  .replace(/\boffis report\b|\boffice raport\b/giu,'office report')
  .replace(/\binter net bill\b/giu,'internet bill')
  .replace(/\begzam form\b/giu,'exam form')
  .replace(/\bpack madicine\b/giu,'pack medicine')
  .replace(/\bsend home work\b/giu,'send homework')
  .replace(/\bko phoon (?=karna|karo|kar do)/giu,'ko phone ');
}
function uncertainVoiceTitle(title){return /^(?:दबा लेना|दबा लेनी|daba lena|buy breed)$/iu.test(asTrim(title));}
function assistantSlots(input,expectTime=false){
 const received=standardPeriods(asWords(input));
 // A trailing proper name is protected only when the day and clock are already
 // given before "call". Never apply this to an unanchored standalone date.
 const named=received.match(/^(.*)\b[Cc]all\s+(\p{Lu}[\p{L}\p{M}]*(?:\s+\p{Lu}[\p{L}\p{M}]*)?)$/u);
 const proper=named&&asDateRE.test(named[1])&&/(?:\d{1,2}(?::\d{2})?\s*(?:[ap]m|bajey?|बजे)|(?:subah|shaam|सुबह|शाम)\s+\d{1,2})/iu.test(named[1])?named[2]:null;
 const slotted=proper?named[1]+'call ZZPingmeeNameZZ':received;
 let title=hindiHourDigits(standardPeriods(normalizeFullClock(repairSpokenClock(slotted,expectTime)))), date=null, hour=null, minute=0, period=null, explicit24=false, invalidDate=false, invalidTime=false;
 if(hasClockChoices(title,expectTime)){
  invalidTime=true;
  title=title.replace(clockChoicesRE,(m,index,whole)=>isClockChoice(m,index,whole,expectTime)?' ':m);
 }
 // A split "sha am" outside the tested time position is not an AM cue.
 if(/(?<![\p{L}\p{M}])sha\s+am(?![\p{L}\p{M}])/iu.test(title)){
  invalidTime=true;title=title.replace(/(?<![\p{L}\p{M}])sha\s+am(?![\p{L}\p{M}])/giu,' ');
 }
 if(expectTime)title=normalizeClockReply(title);
 const recurrence=[['daily',/(?:\bevery day\b|\bdaily\b|\bhar din\b|\broz\b|हर दिन|रोज़|रोज)/iu],['weekly',/(?:\bevery week\b|\bweekly\b|\bhar hafte\b|हर हफ्ते|हर सप्ताह)/iu],['monthly',/(?:\bevery month\b|\bmonthly\b|\bhar mahine\b|हर महीने)/iu],['yearly',/(?:\bevery year\b|\byearly\b|\bhar saal\b|हर साल)/iu]].filter(x=>x[1].test(title));
 const priorities=[['urgent',/(?:\burgent\b|\bvery urgent\b|बहुत ज़रूरी|अति आवश्यक)/iu],['high',/(?:\bhigh priority\b|\bimportant\b|\bzaroori\b|ज़रूरी|महत्वपूर्ण)/iu],['low',/(?:\blow priority\b|कम प्राथमिकता)/iu]].filter(x=>x[1].test(title));
 const weeklyDays=[...title.matchAll(voiceWeekdayRE)].filter(m=>/^(?:every|har|हर)$/iu.test(m[1]||''));
 const repeat=recurrence.length===1?recurrence[0][0]:weeklyDays.length===1?'weekly':null,priority=priorities.length?priorities[0][0]:null;
 const unsupportedRepeat=(priorities.length>1&&!(/बहुत ज़रूरी/u.test(title)&&priorities.length===2&&priorities[0][0]==='urgent'&&priorities[1][0]==='high'&&!/\b(?:high priority|important|zaroori)\b|महत्वपूर्ण/u.test(title)))||recurrence.length>1||(weeklyDays.length>0&&[...title.matchAll(voiceWeekdayRE)].length>1)||(weeklyDays.length>0&&recurrence.some(x=>x[0]!=='weekly'))||/(?:\bevery\s+(?:weekday|weekend)s?\b|\bevery\s+\d+\s+(?:days?|weeks?|months?|hours?)\b|हर कार्यदिवस|हर सप्ताहांत)/iu.test(title);
 if(recurrence.length===1)title=title.replace(recurrence[0][1],' ');
 for(const item of priorities)title=title.replace(item[1],' ');
 const malformedDuration=/(?<![\p{L}\p{N}])(?:[-+]\s*\d+|\d+[.,]\d+|\d{5,})\s*(?:minutes?|hours?|mins?|hrs?|ghante|ghanta|मिनट|घंटे|घंटा)/iu.test(title);
 // Do not reinterpret malformed clock or non-ISO numeric date fragments as another slot.
 if(malformedDuration||/(?<!\d)\d{1,2}\s*[:.]\s*(?:\d(?!\d)|\d{3,})(?!\d)/u.test(title)||/(?<!\d)\d{1,2}:\d{2}:\d{2}(?!\d)/u.test(title))invalidTime=true;
 if(/(?<!\d)\d{1,2}[/-]\d{1,2}(?:[/-]\d{2,4})?(?!\d)/u.test(title.replace(/\b\d{4}-\d{2}-\d{2}\b/g,' ')))invalidDate=true;
 const weekday=voiceWeekdaySlots(title);
 const calendarOffsets=[...title.matchAll(/(?:\b(?:in|after)\s+(\d{1,3})\s*(days?|weeks?)\b|(?<![\p{L}\p{N}])(\d{1,3})\s*(din|hafte|hafta|दिन|हफ्ते|हफ़्ते|सप्ताह)\s*(?:ke\s+baad|के\s+बाद|baad|बाद|mein|में)(?![\p{L}\p{M}]))/giu)];
 const uncertainCalendar=/\b(?:next week|next month|this week|this month|last month)\b|अगले हफ्ते|अगले महीने|इस हफ्ते|इस महीने|पिछले महीने/iu.test(title);
 if(uncertainCalendar||calendarOffsets.length>1||/(?<![\p{L}\p{N}])(?:[-+]\s*\d+|\d+[.,]\d+|\d{4,})\s*(?:days?|weeks?|din|hafte|दिन|हफ्ते|सप्ताह)/iu.test(title))invalidDate=true;
 if(calendarOffsets.length===1){const m=calendarOffsets[0],n=Number(m[1]||m[3]),unit=m[2]||m[4],offset=n*(/week|haft|हफ|हफ़|सप्ताह/iu.test(unit)?7:1);
  if(offset<1||offset>366||weekday.matched||weekday.invalid||asDateRE.test(title))invalidDate=true;
  else date=days(offset);
  title=title.replace(m[0],' ');
 }
 const relatives=[...title.matchAll(voiceRelativeRE)],relative=relatives[0];
 if(relative){const amount=Number(relative[0].match(/\d+/)[0]),mins=amount*(/hour|hrs?|ghant|घंट/i.test(relative[0])?60:1);
  const conflicting=calendarOffsets.length>0||asDateRE.test(title)||weekday.matched||weekday.invalid||[...title.matchAll(new RegExp(asTimeRE.source,'giu'))].some(m=>m[2]||m[3])||relatives.length>1;
  if(!invalidTime&&!invalidDate&&!conflicting&&mins>0&&mins<=10080){const target=new Date(Math.ceil((Date.now()+mins*60000)/60000)*60000);return {title:asTrim(title.replace(relative[0],' ')),date:key(target),hour:target.getHours(),minute:target.getMinutes(),period:null,explicit24:true,invalidDate:false,invalidTime:false,repeat,priority,unsupportedRepeat};}
  invalidTime=true;
 }
 if(weekday.invalid)invalidDate=true;
 if(weekday.matched){if(asDateRE.test(title))invalidDate=true;date=weekday.date;title=weekday.rest;}
 const daysMentioned=[...title.matchAll(new RegExp(asDateRE.source,'giu'))];
 if(daysMentioned.length>1||/\b(?:yesterday|last night|last week|ago|beete kal|guzre kal)\b|बीते कल|कल था|गुज़रे कल/iu.test(title))invalidDate=true;
 const day=title.match(asDateRE);
 if(day){
  const d=day[0].toLowerCase();
  if(/^\d{4}-/.test(d)){const dt=new Date(d+'T12:00:00');if(!Number.isNaN(dt.getTime())&&key(dt)===d)date=d;else invalidDate=true;}
  else date=days(/^(?:(?:the )?day after tomorrow|parso|parson|परसों|परसो)$/.test(d)?2:/^(tomorrow|kal|कल)$/.test(d)?1:0);
  title=title.replace(day[0],' ');
 }
 const am=asMorning.test(title), pm=asEvening.test(title)||/\btonight\b/i.test(day?.[0]||'');
 if(am||pm)period=am?'am':'pm';
 const clocks=Array.from(title.matchAll(new RegExp(asTimeRE.source,'giu'))).filter(m=>m[2]||m[3]||/^at /i.test(m[0]));
 if(clocks.length>1)invalidTime=true;
 const clock=clocks[0]||title.match(asTimeRE);
 if(clock&&(clock[2]||clock[3]||/^at /i.test(clock[0])||period||(expectTime&&asTrim(title)===clock[0]))){
  hour=Number(clock[1]);minute=Number(clock[2]||0);
  const token=(clock[3]||'').toLowerCase().replace(/\./g,'');
  if(am&&pm||(period&&/^(am|pm)$/.test(token)&&period!==token))invalidTime=true;
  if(token==='am'||token==='pm')period=token;
  explicit24=hour===0||hour>12||(/^(?:at\s+)?0\d:/i.test(clock[0])&&!period);
  if(hour>23||minute>59||(period&&(hour<1||hour>12)))invalidTime=true;
  title=title.replace(clock[0],' ');
 }
 if(clock||expectTime){
  title=title.replace(/(?<![\p{L}\p{M}])(?:subah|savera|shaam|sham|shām|raat|dopahar|सुबह|सवेरे|शाम|रात|दोपहर)\s+(?:ke|के|ko|को)(?![\p{L}\p{M}])/giu,' ');
  title=title.replace(asMorning,' ').replace(asEvening,' ');
 }
 if(proper)title=title.replace('ZZPingmeeNameZZ',proper);
 return {title:asTrim(title.replace(/\s{2,}/g,' ')),date,hour,minute,period,explicit24,invalidDate,invalidTime,repeat,priority,unsupportedRepeat};
}
function assistantName(s){
 return asTrim(s).replace(/(^|\s)(\p{Ll})/gu,(_,a,b)=>a+b.toLocaleUpperCase());
}
function assistantTitle(content){
 let s=asTrim(repairSpokenTitle(content)).replace(/^(?:ko|को)\s+/iu,'').replace(/^(?:please\s+)?(?:remind me to|set (?:a )?reminder (?:to|for)|yaad dilana|याद दिलाना)\s*/iu,'');
 if(/^(?:call|phone|कॉल|फोन)(?:\s+(?:karna|karo|करना|करो))?$/iu.test(s))return '';
 const person=s.match(/^(.{1,80}?)\s+(?:ko|को)\s+(?:call|phone|कॉल|फोन)(?:\s+(?:karna|karo|kar do|करना|करो|कर दो))?$/iu)
      ||s.match(/^(?:call|phone|कॉल|फोन)\s+(.{1,80}?)\s*(?:(?:\s+karna|\s+करना))?$/iu);
 // 'Phone' can name the object of a bill/recharge task, not a calling action.
 const phoneObject=/^(?:phone|फोन|फ़ोन)\s+(?:(?:ka|kae?|का|के)\s+)?(?:bill|बिल|recharge|रिचार्ज|charging|चार्जिंग)(?![\p{L}\p{M}])/iu.test(s);
 if(person&&!phoneObject)return ('Call '+assistantName(person[1])).slice(0,120);
 s=s.replace(/\s+(?:yaad dilana|याद दिलाना|karna|करना)$/iu,'');
 s=asTrim(s);
 if(/^(?:(?:hello|hey|hi|yah|yeh|ye|to|batao|bt[a-z]*|ke|liye|ek|please|reminder|remind|me|a|baje|bajey|ko|को|के|लिए|एक|बताओ)\b[\s,]*)*$/iu.test(s))return '';
 return (s[0].toLocaleUpperCase()+s.slice(1)).slice(0,120);
}
function asConfirm(text,hi,spoken){
 const reply=voiceReplyTag||db.settings.language||'en-IN';
 const copy=reply.startsWith('hi')?hi:text;
 bubble(spokenSession?copy:text);
 if(spoken&&spokenSession&&$('sheet').dataset.screen==='speak'&&$('panel')?.dataset.view!=='saved')voiceFollowup(copy,reply);
 else if(spoken)spokenReply(hi,text);
}
function remainingPeriodsToday(date,hour,minute,now=new Date()){
 if(date!==key(now)||!Number.isInteger(hour)||hour<1||hour>12||!Number.isInteger(minute)||minute<0||minute>59)return null;
 return ['am','pm'].filter(period=>{
  const time=[hour%12+(period==='pm'?12:0),minute].map(n=>String(n).padStart(2,'0')).join(':');
  return new Date(date+'T'+time)>now;
 });
}
function asAdvance(d,spoken){
 const say=(en,hi,slot)=>{d.awaiting=slot;asConfirm(en,hi,spoken);};
 if(d.unsupportedRepeat){assistantDraft=null;asConfirm('This recurrence or conflicting priority needs the manual reminder form. Nothing saved.','इस दोहराव के लिए रिमाइंडर फ़ॉर्म इस्तेमाल करें। अभी कुछ सेव नहीं किया।',spoken);return;}
 if(d.uncertainTitle){say('I’m not sure what the task is. Please repeat just the task.','काम का नाम साफ़ नहीं सुना। सिर्फ़ काम दोबारा बोलें।','title');return;}
 if(!d.title){say(d.call?'Who should I remind you to call?':'What should I remind you about?',d.call?'किसे कॉल करने की याद दिलाऊँ?':'किस बात की याद दिलाऊँ?','title');return;}
 if(d.invalidDate){say('That date isn’t valid. Which date should I use?','वह तारीख सही नहीं है। कौन सी तारीख रखूँ?','date');return;}
 if(d.hour===null||d.invalidTime){say(d.invalidTime?'That time isn’t valid. What time should I use?':'What time should I remind you?', 'किस समय याद दिलाऊँ?','time');return;}
 if(!d.date){say('Which day should I set the reminder for?','रिमाइंडर किस दिन लगाऊँ?','date');return;}
 if(!d.period&&!d.explicit24){
  const options=remainingPeriodsToday(d.date,d.hour,d.minute);
  if(options?.length===1){
   d.period=options[0];
  }else if(options?.length===0){
   d.hour=null;d.date=null;
   say('Both times have passed today. What day and time should I use?','आज दोनों समय निकल चुके हैं। किस दिन और किस समय लगाऊँ?','newTime');return;
  }else{say('Morning or evening?','सुबह या शाम?','period');return;}
 }
 const h=d.explicit24?d.hour:(d.hour%12)+(d.period==='pm'?12:0), time=[h,d.minute].map(x=>String(x).padStart(2,'0')).join(':');
 const date=d.date||days(0), stamp=new Date(date+'T'+time);
 if(stamp<=new Date()){
  if(!d.date||d.date===days(0)){say('That time has passed today. Same time tomorrow?','आज का वह समय निकल गया। कल इसी समय याद दिलाऊँ?','past');return;}
  say('That date has passed. Which day should I use?','वह तारीख निकल गई। किस दिन याद दिलाऊँ?','date');return;
 }
 assistantDraft=null;
 reviewSpokenReminder(d,date,time,spoken);
}

// Events use the event form rather than the reminder form.
const spokenOccasion=/(?<![\p{L}\p{M}])(?:birthday|बर्थडे|बर्थ डे|जन्मदिन|janmadin|anniversary|सालगिरह|वर्षगांठ|saalgirah)(?![\p{L}\p{M}])/iu;
const spokenEvent=/(?<![\p{L}\p{M}])(?:event|इवेंट|कार्यक्रम)(?![\p{L}\p{M}])/iu;
const eventCreate=/(?<![\p{L}\p{M}])(?:add|create|set|schedule|make|bana(?:a|o)?|banao|बना|बनाओ|बनाना|जोड़ो|सेट)(?![\p{L}\p{M}])/iu;
function eventDraftFromSpeech(q){
 const occasion=q.match(spokenOccasion), event=q.match(spokenEvent);
 const reminder=/(?<![\p{L}\p{M}])(?:remind|reminder|yaad|याद|रिमाइंडर)(?![\p{L}\p{M}])/iu;
 const purchase=/\b(?:buy|gift|order|purchase|kharid|kharidna|kharido|lena)\b|खरीद|उपहार/iu;
 const readOnly=/^(?:show|list|what|when|dikhana|dikhao|दिखाओ|बताओ)(?:\s|$)/iu;
 if(readOnly.test(q)||purchase.test(q)||(reminder.test(q)&&!eventCreate.test(q))||(!event&&(!occasion||!eventCreate.test(q)||reminder.test(q))))return null;
 if(event&&!eventCreate.test(q)&&!occasion)return null;
 const type=occasion?(/anniversary|सालगिरह|वर्षगांठ|saalgirah/iu.test(occasion[0])?'Anniversary':'Birthday'):'Other';
 const multi=/(?:\band then\b|\balso add\b|फिर जोड़|[;\n])/iu.test(q);
 if(multi)return false;
 const slots=assistantSlots(q);
 const stopWord=/^(?:hello|hi|hey|please|ka|ki|ke|ko|liye|for|the|a|an|hai|h|do|de|dena|dijiye|karo|karna|kar|पर|के|का|की|को|लिए|है|दो|दे|दीजिए|करो|करना)$/iu;
 let name=slots.title.replace(new RegExp(spokenOccasion.source,'giu'),' ').replace(new RegExp(spokenEvent.source,'giu'),' ')
  .replace(new RegExp(eventCreate.source,'giu'),' ').replace(/(?:\bke\s+liye\b|के\s+लिए|\bcalled\b|\bnamed\b|\breminder time\b|\bevery year\b|\byearly\b|\bhar saal\b|हर साल)/giu,' ')
  .replace(/\s*['’]s\b/giu,'').replace(/["“”]/gu,'').replace(/\s+/gu,' ').trim();
 const pieces=asTrim(name).split(/\s+/u);
 while(pieces.length&&stopWord.test(asTrim(pieces[0])))pieces.shift();
 while(pieces.length&&stopWord.test(asTrim(pieces.at(-1))))pieces.pop();
 name=asTrim(pieces.join(' '));
 const title=name&&name.length<=85?type==='Other'?name:/\p{Script=Devanagari}/u.test(name)?name+(type==='Birthday'?' का जन्मदिन':' की सालगिरह'):assistantName(name)+(type==='Birthday'?'’s birthday':'’s anniversary'):'';
 const hour=slots.explicit24?slots.hour:slots.period&&slots.hour>=1&&slots.hour<=12?slots.hour%12+(slots.period==='pm'?12:0):null;
 return {voiceDraft:true,title,date:slots.invalidDate?null:slots.date,time:!slots.invalidTime&&hour!==null?[hour,slots.minute].map(n=>String(n).padStart(2,'0')).join(':'):'',type,repeat:/(?:\bevery year\b|\byearly\b|\bhar saal\b|हर साल)/iu.test(q)?'Yearly':'Once'};
}
// Only correct Cal where grammar identifies it as the Hindi date word, not a name or "call".
function cleanVoiceTranscript(v){
 return String(v).slice(0,2000)
  .replace(/(?<![\p{L}\p{M}\p{N}])cal(?=\s+(?:ke\s+liye\b|ka\s+(?:plan|reminder)\b|ko\s+(?:subah|shaam|dopahar)\b|subah\b|shaam\b|dophar\b|dopahar\b|raat\b|\d{1,2}(?::\d{2})?\s*baj(?:e|ey)\b|के\s+लिए|सुबह|शाम|दोपहर|रात))/giu,'kal')
  .replace(/^kal(?=\s)/u,'Kal');
}
const alarmIntent=q=>{
 const t=String(q);
 if(/\bremind\s+me\s+to\s+(?:set|start|schedule|create)\b/iu.test(t))return false;
 if(/(?:\b(?:buy|shop for|purchase|kharidna|kharido|check|replace|test|repair|turn off)\b|खरीद|बंद करो|बंद करना)/iu.test(t))return false;
 return /(?:\bwake me\b|जगा(?:ना|ओ| दो)|\b(?:set|start|schedule|create)\s+(?:(?:an?|the|my)\s+)?(?:\d{1,2}(?::\d{2})?\s*(?:[ap]m)?\s+)?(?:alarm|alaram)\b|\b(?:alarm|alaram)\s+(?:set|lagao|laga do|at|for)\b|(?:अलार्म|अलारम)\s*(?:लगाओ|लगा दो|सेट|करो|कर दो)|(?:लगाओ|सेट करो)\s*(?:अलार्म|अलारम))/iu.test(t);
};
const planIntent=q=>/(?:\b(?:make|create|show)\s+(?:me\s+)?(?:a\s+|my\s+|the\s+)?(?:day |weekly )?plan\b|\bplan\s+(?:bnao|banao|bana|banaa|dikhao|my\s+(?:day|week))\b|\b(?:kal|aaj)\s+ka\s+plan\b|(?:प्लान|योजना)\s+(?:बनाओ|बना|दिखाओ))/iu.test(q)
 && !/(?:\b(?:review|discuss|read|send|revise|finish)\s+(?:my |the )?plan\b|प्लान\s+(?:भेजो|देखना))/iu.test(q);
function handlePlanOrAlarm(q,spoken){
 const plan=planIntent(q), alarm=alarmIntent(q);
 if(!plan&&!alarm)return false;
 pendingConfirmation=null;assistantDraft=null;pendingPeriod=null;
 const rev=++plannerRevision;
 bubble(q,'user');
 const slots=assistantSlots(q);
 if(plan){
  const date=slots.date;
  const message=alarm?'Use Planner for your plan. What time should I set the reminder?':'Open Planner to see or add tasks for that day.';
  asConfirm(message,alarm?'प्लान के लिए प्लानर खोलें। रिमाइंडर किस समय लगाऊँ?':'उस दिन के काम देखने या जोड़ने के लिए प्लानर खोलें।',spoken);
  plannerButton(rcopy('Open Planner','प्लानर खोलें'),()=>{
   if(rev!==plannerRevision)return;
   if(date){plannerMode='week';weekOffset=Math.max(-52,Math.min(52,Math.floor((localDay(date)-localDay(weekStart(0)))/7)));planDay=date;}
   go('Plan');
  });
  if(alarm){
   // An utterance with more than one action is never assigned a time by inference.
   assistantDraft={localAlarm:true,title:rcopy('Alarm reminder','अलार्म रिमाइंडर'),date,hour:null,minute:0,period:null,explicit24:false,invalidTime:false,awaiting:'time'};
  }
  return true;
 }
 const wake=/\bwake me\b|जगा(?:ना|ओ| दो)/iu.test(q);
 assistantDraft={...slots,localAlarm:true,title:wake?rcopy('Wake-up reminder','जागने का रिमाइंडर'):rcopy('Alarm reminder','अलार्म रिमाइंडर')};
 asAdvance(assistantDraft,spoken);
 return true;
}

// Common regional reminder phrases handled locally; complex requests can use the opt-in assistant.
const REGIONAL_VOICE = {
 fr:{tag:'fr-FR',script:/\p{Script=Latin}/u,cues:/\b(?:demain|aujourd.hui|après-demain|rappelle(?:z)?[- ]moi|rappel|du matin|du soir)\b/iu,
 tom:['demain'],today:['aujourd’hui',"aujourd'hui"],after:['après-demain'],am:['du matin','le matin','matin'],pm:['du soir','le soir','soir','après-midi'],clock:'heures?|h',trim:['rappelle-moi de','rappelez-moi de','rappelle-moi','rappelez-moi','crée un rappel pour','rappel pour','à'],ask:['Que dois-je vous rappeler ?','Quel jour ?','À quelle heure ?','Le matin ou le soir ?'],review:'Vérifiez le rappel avant de l’enregistrer.'},
 es:{tag:'es-ES',script:/\p{Script=Latin}/u,cues:/\b(?:mañana|hoy|recuérdame|recordatorio)\b/iu,tom:['mañana'],today:['hoy'],after:['pasado mañana'],am:['de la mañana','por la mañana'],pm:['de la tarde','de la noche','por la tarde','por la noche'],clock:'horas?|h',trim:['recuérdame que','recuérdame','pon un recordatorio para','a las','a la'],ask:['¿Qué quieres recordar?','¿Qué día?','¿A qué hora?','¿Por la mañana o por la tarde?'],review:'Revisa el recordatorio antes de guardarlo.'},
 de:{tag:'de-DE',script:/\p{Script=Latin}/u,cues:/\b(?:morgen|heute|übermorgen|erinnere mich|erinnerung)\b/iu,tom:['morgen'],today:['heute'],after:['übermorgen'],am:['morgens','vormittags'],pm:['nachmittags','abends','nachts'],clock:'uhr',trim:['erinnere mich daran','erinnere mich','erinnerung für','um'],ask:['Woran soll ich dich erinnern?','An welchem Tag?','Um wie viel Uhr?','Morgens oder abends?'],review:'Prüfe die Erinnerung vor dem Speichern.'},
 pt:{tag:'pt-BR',script:/\p{Script=Latin}/u,cues:/\b(?:amanhã|hoje|lembre-me|lembrete)\b/iu,tom:['amanhã'],today:['hoje'],after:['depois de amanhã'],am:['da manhã','de manhã'],pm:['da tarde','da noite','à noite'],clock:'horas?|h',trim:['lembre-me de','lembre-me','crie um lembrete para','às'],ask:['Do que devo lembrar você?','Em que dia?','A que horas?','De manhã ou à noite?'],review:'Confira o lembrete antes de salvar.'},
 id:{tag:'id-ID',script:/\p{Script=Latin}/u,cues:/\b(?:besok|lusa|hari ini|ingatkan|pengingat)\b/iu,tom:['besok'],today:['hari ini'],after:['lusa'],am:['pagi'],pm:['siang','sore','malam'],clock:'jam|pukul',trim:['ingatkan saya untuk','ingatkan saya','ingatkan','buat pengingat','jam','pukul'],ask:['Apa yang perlu saya ingatkan?','Hari apa?','Jam berapa?','Pagi atau malam?'],review:'Periksa pengingat sebelum menyimpan.'},
 bn:{tag:'bn-IN',script:/\p{Script=Bengali}/u,tom:['আগামীকাল','কাল'],today:['আজকে','আজ'],after:['পরশু'],am:['ভোরে','ভোর','সকালে','সকাল'],pm:['বিকেলে','বিকেল','সন্ধ্যায়','সন্ধ্যা','রাতে','রাত','দুপুরে','দুপুর'],clock:'টা(?:য়|য়|তে)?|বাজে',trim:['মনে করিয়ে দাও','মনে করিয়ে দাও','মনে করিয়ে দিন','মনে করাবে'],ask:['কী মনে করিয়ে দেব?','কোন দিন?','কতটায়?','সকাল না বিকেল?'],review:'সেভ করার আগে রিমাইন্ডারটি দেখে নিন।'},
 ta:{tag:'ta-IN',script:/\p{Script=Tamil}/u,tom:['நாளைக்கு','நாளை'],today:['இன்றைக்கு','இன்று'],after:['நாளை மறுநாள்'],am:['அதிகாலை','காலையில்','காலை'],pm:['பிற்பகல்','மதியம்','மாலையில்','மாலை','இரவில்','இரவு'],clock:'மணிக்கு|மணியளவில்|மணி',trim:['நினைவூட்டவும்','நினைவூட்டுங்கள்','நினைவூட்டு'],ask:['எதை நினைவூட்ட வேண்டும்?','எந்த நாள்?','எத்தனை மணிக்கு?','காலையா, மாலையா?'],review:'சேமிக்கும் முன் நினைவூட்டலைச் சரிபாருங்கள்.'},
 te:{tag:'te-IN',script:/\p{Script=Telugu}/u,tom:['రేపటికి','రేపు'],today:['ఈరోజు','ఈ రోజు','నేడు'],after:['ఎల్లుండి'],am:['ఉదయాన్నే','ఉదయం','పొద్దున'],pm:['మధ్యాహ్నం','సాయంత్రం','రాత్రి'],clock:'గంటలకు|గంటకు|గంటలకి|గంటకి|గంటలు|గంట',trim:['గుర్తు చేయండి','గుర్తు చేయి','గుర్తుచేయి','గుర్తు చెయ్యి','గుర్తు చేయు'],ask:['ఏది గుర్తు చేయాలి?','ఏ రోజు?','ఎన్ని గంటలకు?','ఉదయమా, సాయంత్రమా?'],review:'సేవ్ చేసే ముందు రిమైండర్ వివరాలు చూడండి.'},
 mr:{tag:'mr-IN',script:/\p{Script=Devanagari}/u,tom:['उद्याच्या','उद्या'],today:['आज'],after:['परवा'],am:['सकाळी','सकाळ','पहाटे'],pm:['दुपारी','दुपार','संध्याकाळी','संध्याकाळ','रात्री','रात्र'],clock:'वाजता|वाजून|वाजेपर्यंत',trim:['आठवण करून द्या','आठवण करून दे','आठवण द्या','आठवण दे'],ask:['कशाची आठवण करून देऊ?','कोणत्या दिवशी?','किती वाजता?','सकाळी की संध्याकाळी?'],review:'सेव्ह करण्यापूर्वी रिमाइंडर तपासा.'},
 gu:{tag:'gu-IN',script:/\p{Script=Gujarati}/u,tom:['કાલના','કાલે','આવતીકાલે'],today:['આજે'],after:['પરમદિવસે'],am:['વહેલી સવારે','સવારે','સવાર'],pm:['બપોરે','બપોર','સાંજે','સાંજ','રાત્રે','રાતે'],clock:'વાગ્યે|વાગે|વાગ્યાની',trim:['યાદ અપાવજો','યાદ અપાવો','યાદ અપાવ','યાદ કરાવજો'],ask:['શેની યાદ અપાવું?','કયા દિવસે?','કેટલા વાગ્યે?','સવારે કે સાંજે?'],review:'સેવ કરતાં પહેલાં રિમાઇન્ડર તપાસો.'},
 kn:{tag:'kn-IN',script:/\p{Script=Kannada}/u,tom:['ನಾಳೆಗೆ','ನಾಳೆ'],today:['ಇವತ್ತು','ಇಂದು'],after:['ನಾಡಿದ್ದು'],am:['ಬೆಳಿಗ್ಗೆ','ಬೆಳಗ್ಗೆ','ಬೆಳಗಿನ'],pm:['ಮಧ್ಯಾಹ್ನ','ಸಂಜೆಗೆ','ಸಂಜೆ','ರಾತ್ರಿ'],clock:'ಗಂಟೆಗೆ|ಗಂಟೆಗೆಂದು|ಗಂಟೆ',trim:['ನೆನಪಿಸಿ','ನೆನಪಿಸು','ನೆನಪಿಗೆ ತನ್ನಿ'],ask:['ಯಾವುದನ್ನು ನೆನಪಿಸಬೇಕು?','ಯಾವ ದಿನ?','ಎಷ್ಟು ಗಂಟೆಗೆ?','ಬೆಳಿಗ್ಗೆ ಅಥವಾ ಸಂಜೆ?'],review:'ಉಳಿಸುವ ಮೊದಲು ಜ್ಞಾಪನೆಯನ್ನು ಪರಿಶೀಲಿಸಿ.'}
};
const regionalExtra=[["ml",["നാളെ"],["ഇന്ന്"],["മറ്റന്നാൾ"],["രാവിലെ"],["വൈകുന്നേരം","രാത്രി"],"മണിക്ക്|മണി",["ഓർമ്മിപ്പിക്കൂ","ഓർമിപ്പിക്കൂ"],["എന്താണ് ഓർമ്മിപ്പിക്കേണ്ടത്?","ഏത് ദിവസം?","എത്ര മണിക്ക്?","രാവിലെയോ വൈകുന്നേരമോ?"]],["pa",["ਭਲਕੇ","ਕੱਲ੍ਹ"],["ਅੱਜ"],["ਪਰਸੋਂ"],["ਸਵੇਰੇ"],["ਸ਼ਾਮ","ਰਾਤ"],"ਵਜੇ",["ਯਾਦ ਦਿਵਾਓ","ਯਾਦ ਕਰਾਓ"],["ਕੀ ਯਾਦ ਕਰਾਵਾਂ?","ਕਿਹੜੇ ਦਿਨ?","ਕਿੰਨੇ ਵਜੇ?","ਸਵੇਰੇ ਜਾਂ ਸ਼ਾਮ?"]],["ur",["آنے والے کل","کل"],["آج"],["پرسوں"],["صبح"],["شام","رات"],"بجے",["یاد دلاؤ","یاد دلائیں"],["کیا یاد دلاؤں؟","کس دن؟","کتنے بجے؟","صبح یا شام؟"]],["ru",["завтра"],["сегодня"],["послезавтра"],["утром"],["вечером","ночи"],"час(?:а|ов)?",["напомни","напомните","в"],["О чём напомнить?","В какой день?","В какое время?","Утром или вечером?"]],["ar",["غدًا","غداً","غدا"],["اليوم"],["بعد غد"],["صباحًا","صباحاً","صباحا"],["مساءً","مساء","مساءً"],"الساعة",["ذكّرني بـ","ذكّرني","ذكرني","الساعة"],["بماذا أذكرك؟","في أي يوم؟","في أي ساعة؟","صباحًا أم مساءً؟"]],["ja",["明日"],["今日"],["明後日"],["午前"],["午後"],"時",["に ようにリマインドして","ようにリマインドして","リマインドして","に "],["何をリマインドしますか？","何日にしますか？","何時ですか？","午前ですか、午後ですか？"]],["zh",["明天"],["今天"],["后天","後天"],["早上","上午"],["晚上","下午"],"点|點",["提醒我"],["要提醒什么？","哪一天？","几点？","上午还是下午？"]]];
const regionalScripts={ml:/\p{Script=Malayalam}/u,pa:/\p{Script=Gurmukhi}/u,ur:/\p{Script=Arabic}/u,ru:/\p{Script=Cyrillic}/u,ar:/\p{Script=Arabic}/u,ja:/[\p{Script=Hiragana}\p{Script=Katakana}]/u,zh:/\p{Script=Han}/u};
const regionalTags={ml:'ml-IN',pa:'pa-IN',ur:'ur-IN',ru:'ru-RU',ar:'ar-SA',ja:'ja-JP',zh:'zh-CN'};
for(const [lang,tom,today,after,am,pm,clock,trim,ask] of regionalExtra){
 REGIONAL_VOICE[lang]={tag:regionalTags[lang],script:regionalScripts[lang],cjk:lang==='ja'||lang==='zh',tom,today,after,am,pm,clock,trim,ask};
}
const regionalControls=Object.fromEntries([["bn","সেভ করো","বাতিল করো"],["ta","சேமி","ரத்து செய்"],["te","సేవ్ చేయి","రద్దు చేయి"],["mr","सेव्ह कर","रद्द करा"],["gu","સેવ કરો","રદ કરો"],["kn","ಉಳಿಸು","ರದ್ದುಮಾಡು"],["ml","സേവ് ചെയ്യൂ","റദ്ദാക്കൂ"],["pa","ਸੇਵ ਕਰੋ","ਰੱਦ ਕਰੋ"],["ur","محفوظ کرو","منسوخ کرو"],["fr","enregistre","annule"],["es","guárdalo","cancela"],["de","speichern","abbrechen"],["pt","salvar","cancelar"],["id","simpan","batalkan"],["ru","сохрани","отмени"],["ar","احفظ","ألغِ"],["ja","保存して","キャンセル"],["zh","保存","取消"]].map(([lang,save,cancel])=>[lang,{save,cancel}]));
const regionalControlText=x=>String(x||'').normalize('NFKC').trim().toLocaleLowerCase().replace(/[.!?।؟。！]+$/u,'').trim();
function regionalControl(q,lang,kind){
 const value=regionalControls[lang]?.[kind];
 return !!value&&regionalControlText(q)===regionalControlText(value);
}
function regionalReviewPrompt(lang){
 const rules=REGIONAL_VOICE[lang], controls=regionalControls[lang];
 return [rules.review,controls&&'“'+controls.save+'” / “'+controls.cancel+'”'].filter(Boolean).join(' ');
}
let regionalDraft=null;
const scriptDigits=v=>String(v).replace(/[०-९০-৯੦-੯૦-૯௦-௯౦-౯೦-೯൦-൯٠-٩۰-۹]/gu,c=>{
 const n=c.codePointAt(0), base=[0x966,0x9e6,0xa66,0xae6,0xbe6,0xc66,0xce6,0xd66,0x660,0x6f0].find(x=>n>=x&&n<x+10);
 return base===undefined?c:String(n-base);
});
const regEscape=s=>s.replace(/[.*+?^${}()|[\]\\]/g,'\\$&');
function regWords(list){return new RegExp('(?<![\\p{L}\\p{M}])(?:'+[...list].sort((a,b)=>b.length-a.length).map(regEscape).join('|')+')(?![\\p{L}\\p{M}])','giu');}
function regionalLexicon(input,tag){
 const lang=(tag||'').split('-')[0];
 // Marathi needs distinctive words, not the script shared with Hindi.
 const mrCue=/(?<![\p{L}\p{M}])(?:उद्या|उद्याच्या|वाजता|आठवण|संध्याकाळी|सकाळी)(?![\p{L}\p{M}])/u;
 if(mrCue.test(input))return 'mr';
 if(REGIONAL_VOICE[lang]?.script.test(input)&&(!REGIONAL_VOICE[lang].cues||REGIONAL_VOICE[lang].cues.test(input)))return lang;
 const arabicCue=/(?:(?:ذكّرني|ذكرني|غدًا|غدا|الساعة))/u, urduCue=/(?:یاد دلاؤ|یاد دلائیں|پرسوں|بجے)/u;
 if(urduCue.test(input))return 'ur';
 if(arabicCue.test(input))return 'ar';
 // A Latin-language cue must be specific; an English word like 'morning'
 // cannot take over an existing local conversation.
 for(const [k,v] of Object.entries(REGIONAL_VOICE))if(!['mr','ur','ar','zh'].includes(k)&&v.script.test(input)&&(!v.cues||v.cues.test(input)))return k;
 if(/提醒我|明天|后天|後天|今天/u.test(input))return 'zh';
 return '';
}
function regionalWords(list,l){
 if(!l.cjk)return regWords(list);
 return new RegExp('(?:'+[...list].sort((a,b)=>b.length-a.length).map(regEscape).join('|')+')','giu');
}
function regionalCjkClock(q){
 const numbers='零一二三四五六七八九';
 const parse=x=>{
  if(/^\d+$/u.test(x))return Number(x);
  x=x.replace(/[〇]/gu,'零').replace(/[两兩]/gu,'二');
  if(x.includes('十')){const [a,b]=x.split('十');return (a?numbers.indexOf(a):1)*10+(b?numbers.indexOf(b):0);}
  return numbers.indexOf(x);
 };
 return q.replace(/([0-9零〇一二两兩三四五六七八九十]{1,3})\s*(?:時|点|點)(?:\s*(半|[0-9零〇一二三四五六七八九十]{1,3}\s*分))?/gu,(_,h,m)=>{
  const hh=parse(h), mm=!m?0:m==='半'?30:parse(m.replace(/\s*分$/u,''));
  return ' '+hh+':'+String(mm).padStart(2,'0')+' ';
 }).replace(/(\d{1,2}:\d{2})/gu,' $1 ');
}
function parseRegionalSlots(input,l,asFollowup=false){
 let rest=standardPeriods(scriptDigits(input).normalize('NFKC'));
 if(l.tag==='ml-IN')rest=rest.replace(/(\d{1,2}(?::\d{2})?)\s*-ന്(?![\p{L}\p{M}])/gu,'$1 ');
 if(l.tag==='ja-JP')rest=rest.replace(/(明後日|明日|今日)の/gu,'$1 ');
 if(l.cjk)rest=regionalCjkClock(rest);
 if(l.tag==='ja-JP')rest=rest.replace(/(\d{1,2}:\d{2})\s*に/gu,'$1 ');
 const words=list=>regionalWords(list,l);
 if(l.tag==='fr-FR')rest=rest.replace(/(?<![\p{L}\p{N}])(?:à\s+)?(\d{1,2})\s*h(?:\s*(\d{2}))?(?![\p{L}\p{N}])/giu,(_,h,m)=>h+':'+(m||'00')+(Number(h)>0&&Number(h)<=12?' h':''));
 let date='', badDate=false, dateConflict=false, period='', hour=null, minute=0, conflict=false;
 let foundPeriod='';
 if(l.cues){
  const a=words(l.am),p=words(l.pm),hasAM=a.test(rest),hasPM=p.test(rest);
  if(hasAM&&hasPM)conflict=true;
  foundPeriod=hasAM&&!hasPM?'am':hasPM&&!hasAM?'pm':'';
  rest=rest.replace(a,' ').replace(p,' ');
 }
 const dayRules=[[l.after,2],[l.tom,1],[l.today,0]];
 const iso=rest.match(/\b\d{4}-\d{2}-\d{2}\b/);
 if(iso){
  const parsed=new Date(iso[0]+'T12:00:00');
  if(!Number.isNaN(parsed.getTime())&&key(parsed)===iso[0])date=iso[0];else badDate=true;
  rest=rest.replace(iso[0],' ');
 }
 for(const [dayWords,offset] of dayRules){
  const rx=words(dayWords);
  if(rx.test(rest)){const k=days(offset);if(date&&date!==k)dateConflict=true;else date=k;rest=rest.replace(rx,' ');}
 }
 const am=words(l.am), pm=words(l.pm);
 const seenAM=am.test(rest),seenPM=pm.test(rest);
 if(seenAM&&seenPM)conflict=true;
 else period=seenAM?'am':seenPM?'pm':foundPeriod||(rest.match(/(?:^|\s)(am|pm)(?:\s|$)/iu)?.[1]?.toLowerCase()||'');
 rest=rest.replace(am,' ').replace(pm,' ');
 const re=new RegExp('(?<![\\p{L}\\p{M}\\p{N}:\\-])(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm|'+l.clock+')?(?![\\p{L}\\p{M}\\p{N}:\\-])','giu');
 const clockLead={'id-ID':/(?:jam|pukul)\s*$/iu,'ar-SA':/الساعة\s*$/u,'fr-FR':/(?:^|\s)à\s*$/iu,'es-ES':/(?:^|\s)a\s+las?\s*$/iu,'de-DE':/(?:^|\s)um\s*$/iu,'pt-BR':/(?:^|\s)às?\s*$/iu,'ru-RU':/(?:^|\s)в\s*$/iu}[l.tag];
 let matches=Array.from(rest.matchAll(re)).filter(m=>m[2]||m[3]||clockLead?.test(rest.slice(0,m.index))||((asFollowup||period)&&rest.trim()===m[0].trim()));
 if(matches.length>1)conflict=true;
 if(matches.length===1){
  const m=matches[0];hour=Number(m[1]);minute=Number(m[2]||0);
  const suffix=(m[3]||'').toLowerCase();
  if(suffix==='am'||suffix==='pm'){if(period&&period!==suffix)conflict=true;period=suffix;}
  if(hour>23||minute>59||(period&&(hour<1||hour>12)))conflict=true;
  rest=rest.replace(m[0],' ');
 }
 const hadCommand=words(l.trim).test(rest);
 if(asFollowup&&period&&hour===null)rest=rest.replace(/^\s*(?:am|pm)\s*$/iu,' ');
 const title=asTrim(rest.replace(words(l.trim),' ').replace(/[.?!।]+$/gu,'').replace(/\s+/gu,' '));
 return {title,date:badDate||dateConflict?'':date,hour,minute,period,dateConflict:badDate||dateConflict,conflict:conflict||badDate||dateConflict,hadCommand,oneClock:matches.length===1};
}
function regionalAsk(text,lang,spoken){
 bubble(text);
 if(spoken&&spokenSession)voiceFollowup(text,REGIONAL_VOICE[lang].tag);
 else if(spoken&&db.settings.voice)RemindNative.speak(text,REGIONAL_VOICE[lang].tag);
}
function handleRegional(input,spoken,tag){
 const language=regionalDraft?.lang||regionalLexicon(input,tag);
 if(!language)return false;
 const l=REGIONAL_VOICE[language], f=parseRegionalSlots(input,l,!!regionalDraft), old=regionalDraft;
 // With no clear reminder cues, let the opted-in assistant interpret the request.
 if(!old&&!f.date&&f.hour===null&&!f.period&&!f.hadCommand)return false;
 if(!old){pendingConfirmation=null;assistantDraft=null;pendingPeriod=null;plannerRevision++;}
 bubble(input,'user');
 if(old&&/^(?:cancel|stop|never mind|रद्द|छोड़ो)$/iu.test(input.trim())){regionalDraft=null;asConfirm('Okay, nothing saved.','ठीक है, कुछ सेव नहीं किया।',spoken);return true;}
 const d=old||{lang:language,title:'',date:'',hour:null,minute:0,period:''};
 regionalDraft=d;
 if(isVoiceSaveReply(input)||regionalControl(input,language,'save')){
  regionalAsk(l.ask[({title:0,date:1,time:2,period:3})[d.awaiting]??2],language,spoken);return true;
 }
 if(f.conflict){
  if(f.dateConflict)d.date='';else if(f.date)d.date=f.date;
  if(!old&&f.hadCommand&&f.oneClock&&l.script.test(f.title))d.title=f.title.slice(0,120);
  d.hour=null;d.period='';d.awaiting=f.dateConflict?'date':'time';
  regionalAsk(l.ask[f.dateConflict?1:2],language,spoken);return true;
 }
 if(f.date)d.date=f.date;
 if(f.hour!==null){d.hour=f.hour;d.minute=f.minute;d.period='';}
 else if(f.period&&d.hour>12)d.hour=d.hour%12;
 if(f.period)d.period=f.period;
 if((!old||d.awaiting==='title')&&l.script.test(f.title))d.title=f.title.slice(0,120);
 const ask=(slot,index)=>{d.awaiting=slot;regionalAsk(l.ask[index],language,spoken);return true;};
 if(!d.title)return ask('title',0);
 if(!d.date)return ask('date',1);
 if(d.hour===null)return ask('time',2);
 if(!d.period&&d.hour>=1&&d.hour<=12)return ask('period',3);
 const hour=d.period?d.hour%12+(d.period==='pm'?12:0):d.hour;
 const time=[hour,d.minute].map(x=>String(x).padStart(2,'0')).join(':');
 if(new Date(d.date+'T'+time)<=new Date()){d.date='';return ask('date',1);}
 regionalDraft=null;
 reviewSpokenReminder({...d,replyTag:l.tag,regionalLang:language,reviewCopy:regionalReviewPrompt(language)},d.date,time,spoken);
 return true;
}

const voiceAffirmation=/^(?:yes(?: please)?(?: (?:save|set)(?: it)?)?|confirm|save(?: it)?|set it|try again|retry|(?:haan|han|ha)(?: (?:save|set|kar do|karo|laga do)(?: (?:karo|kar do))?)?|(?:save|set) kar(?:o| do)|laga do|(?:हाँ|हां)(?: (?:सेव|सेट|कर दो|करो|लगा दो|कर दीजिए)(?: (?:करो|कर दो|कर दीजिए))?)?|(?:सेव|सेट) (?:करो|कर दो|कर दीजिए)|लगा दो|फिर से सेव करो)$/iu;
function isVoiceSaveReply(q){return voiceAffirmation.test(asWords(q).replace(/[,，،]\s*/gu,' ').replace(/\s+/gu,' ').trim());}
const correctionLead=/^(?:no(?:pe)?|nahin?|nahi|नहीं|नही)(?:[\s,，]+|$)/iu;
// Names cannot be inferred from the transcript alone. Accept a deliberately
// spelled replacement without parsing it as a date, time, or another command.
function spelledVoiceName(q){
 const match=q.match(/^(?:spell(?: the)? name|name spelling(?: is)?|naam ki spelling|नाम की स्पेलिंग)[\s,:]+(.+)$/iu);
 if(!match)return null;
 const spelling=match[1].trim();
 if(!/^[A-Za-z](?:[\s,.-]+[A-Za-z]){1,39}$/u.test(spelling))return '';
 return assistantName(spelling.replace(/[^A-Za-z]/g,'').toLowerCase());
}
function editSpokenTime(q,spoken){
 const previous=pendingConfirmation;
 const changeLead=/^(?:change(?: (?:it|the date|the time|the day))? to|make it|set it (?:to|for))\s+/iu;
 const explicit=correctionLead.test(q)||changeLead.test(q)||/\s+instead$/iu.test(q);
 const reply=q.replace(correctionLead,'').replace(changeLead,'').replace(/\s+instead$/iu,'').trim();
 const f=assistantSlots(reply,true);
 const clean=!f.title&&!f.unsupportedRepeat&&!f.invalidTime&&!f.invalidDate;
 if(!explicit&&!(clean&&(f.hour!==null||f.date||f.period)))return false;
 if(!previous||previous.saving)return true;
 pendingConfirmation=null;plannerRevision++;
 $('chat')?.querySelector('.assistant-result.is-latest')?.remove();
 bubble(q,'user');
 const [priorHour,priorMinute]=previous.time.split(':').map(Number);
 const keepClock=clean&&f.hour===null&&(f.date||f.period);
 const validDate=f.date&&!f.invalidDate&&!f.title;
 assistantDraft={title:previous.title,notes:previous.notes,category:previous.category,repeat:previous.repeat,priority:previous.priority,
   alarmMode:previous.alarmMode,replyTag:previous.replyTag,date:validDate?f.date:previous.date,
   hour:clean&&f.hour!==null?f.hour:keepClock?(f.period?priorHour%12||12:priorHour):null,
   minute:clean&&f.hour!==null?f.minute:keepClock?priorMinute:0,
   period:clean?f.period:null,explicit24:clean&&(f.hour!==null?f.explicit24:!!keepClock&&!f.period),
   invalidDate:f.invalidDate,invalidTime:f.invalidTime};
 asAdvance(assistantDraft,spoken);return true;
}
function editRegionalReview(q,spoken){
 const previous=pendingConfirmation, lang=previous.regionalLang, l=REGIONAL_VOICE[lang];
 const f=parseRegionalSlots(q,l,true);
 if(previous.saving)return;
 if(!f.conflict&&!f.title&&(f.date||f.hour!==null||f.period)){
  const [h,m]=previous.time.split(':').map(Number);
  let hour=f.hour??h,minute=f.hour===null?m:f.minute;
  let period=f.period;
  if(f.hour===null&&period)hour=hour%12||12;
  pendingConfirmation=null;plannerRevision++;$('chat')?.querySelector('.assistant-result.is-latest')?.remove();
  regionalDraft={...previous,lang,date:f.date||previous.date,hour,minute,period,awaiting:''};
  if(f.hour===null&&!period&&h>=1&&h<=12)regionalDraft.period=h===12?'pm':'am';
  handleRegional(q,spoken,l.tag);return;
 }
 // Never leave a stale draft confirmable after an unrecognized correction.
 pendingConfirmation=null;plannerRevision++;$('chat')?.querySelector('.assistant-result.is-latest')?.remove();
 const [h,m]=previous.time.split(':').map(Number);
 regionalDraft={...previous,lang,date:f.conflict?'':previous.date,hour:null,minute:m,period:'',awaiting:f.conflict?'date':'time'};
 bubble(q,'user');regionalAsk(l.ask[f.conflict?1:2],lang,spoken);
}
function command(input,spoken=false,tag=''){
 if(!voiceContextValid())return;
 const interpreted=spoken?cleanVoiceTranscript(input):String(input);
 const q=asWords(interpreted).slice(0,2000);if(!q)return;
 if(voicePendingBatch&&answerVoiceBatch(q))return;
 if(!hasSpokenDraft()&&splitSpokenBatch(interpreted).length>1&&trySpokenBatch(interpreted,tag||db.settings.input||'en-IN'))return;
 const draftLang=pendingConfirmation?.regionalLang||regionalDraft?.lang;
 if(spokenSession&&(cancelSpoken.test(q)||regionalControl(q,draftLang,'cancel'))){
  setSpeakFocus(false);endSpokenSession();assistantDraft=null;regionalDraft=null;pendingPeriod=null;pendingConfirmation=null;plannerRevision++;
  $('chat')?.querySelector('.assistant-result.is-latest')?.remove();bubble(q,'user');asConfirm('Okay, nothing saved.','ठीक है, कुछ सेव नहीं किया।',spoken);return;
 }
 if(pendingConfirmation&&(spoken||spokenSession)){
  if(isVoiceSaveReply(q)||regionalControl(q,pendingConfirmation.regionalLang,'save')){
   bubble(q,'user');confirmSpokenReminder();return;
  }
  const spelled=spelledVoiceName(q);
  if(spelled!==null){
   const prior=pendingConfirmation;
   if(prior.saving)return;
   if(!spelled||!/^Call /u.test(prior.title)){
    if(/^Call /u.test(prior.title)){
     prior.needsNameCorrection=true;
     const button=$('confirmSpokenReminder');if(button)button.disabled=true;
    }
    asConfirm('To correct a call name, say “spell name” and then the letters, or use Edit.','कॉल का नाम सुधारने के लिए “नाम की स्पेलिंग” बोलें, फिर अक्षर बोलें।',spoken||spokenSession);return;
   }
   plannerRevision++;bubble(q,'user');
   reviewSpokenReminder({...prior,title:'Call '+spelled},prior.date,prior.time,spoken||spokenSession);return;
  }
  const renaming=q.match(/^(?:rename(?: it)? to|change (?:the )?(?:task )?(?:name|title) to|task name is|(?:टास्क|काम) का नाम(?: बदलकर)?)\s+(.+)$/iu);
  if(renaming){
   const prior=pendingConfirmation, renamed=assistantTitle(renaming[1]);
   if(!prior.saving&&renamed&&!uncertainVoiceTitle(renamed)){
    plannerRevision++;bubble(q,'user');
    reviewSpokenReminder({...prior,title:renamed,category:reminderVoiceCategory(renamed)},prior.date,prior.time,spoken||spokenSession);
    return;
   }
  }
  if(pendingConfirmation.regionalLang){editRegionalReview(q,spoken||spokenSession);return;}
  if(editSpokenTime(q,spoken||spokenSession))return;
  bubble(q,'user');
  asConfirm('Nothing saved yet. Say “save it” or tap Confirm. To change details, tap Edit.','अभी सेव नहीं हुआ। “सेव करो” बोलें या Confirm दबाएँ। बदलाव के लिए Edit दबाएँ।',spoken||spokenSession);
  return;
 }

 if(handleRegional(q,spoken,tag))return;
 if(handlePlanOrAlarm(q,spoken))return;
 const event=eventDraftFromSpeech(q);
 if(event===false){bubble(q,'user');asConfirm('Add one event at a time. Nothing saved.','एक बार में एक इवेंट जोड़ें। अभी कुछ सेव नहीं किया।',spoken);return;}
 if(event){pendingConfirmation=null;assistantDraft=null;pendingPeriod=null;plannerRevision++;eventForm(event);return;}
 if(/^(?:hello|hi|hey|namaste|नमस्ते|हेलो)(?:\s+(?:set karo|सेट करो|please))?$/iu.test(q)){
  pendingConfirmation=null;assistantDraft=null;pendingPeriod=null;plannerRevision++;
  bubble(q,'user');
  const reply=voiceReplyTag||db.settings.language||'en-IN';
  const ask=reply.startsWith('hi')?'किस बात की याद दिलाऊँ?':'What should I remind you about?';
  if(spoken&&spokenSession){bubble(ask);voiceFollowup(ask,reply);}else asConfirm('What should I remind you about?','किस बात की याद दिलाऊँ?',spoken);return;
 }
 pendingConfirmation=null;
 if(!assistantDraft&&/^\p{Script=Cyrillic}/u.test(q))return priorCommand(q,spoken);
 if(assistantDraft){
  const d=assistantDraft;
  if(/^(?:cancel|stop|never mind|chhodo|rehne do|छोड़ो|रहने दो|रद्द)$/iu.test(q)){assistantDraft=null;plannerRevision++;bubble(q,'user');asConfirm('Okay, nothing saved.','ठीक है, कुछ सेव नहीं किया।',spoken);return;}
  bubble(q,'user');
  if(d.awaiting==='past'&&/^(?:yes|yeah|haan|han|ha|हाँ|हां|ठीक है)$/iu.test(q)){d.date=days(1);asAdvance(d,spoken);return;}
  if(d.awaiting==='past'&&/^(?:no|nahi|nahin|नहीं)$/iu.test(q)){assistantDraft=null;plannerRevision++;asConfirm('Okay, nothing saved.','ठीक है, कुछ सेव नहीं किया।',spoken);return;}
  const f=assistantSlots(q,['time','period','past','newTime'].includes(d.awaiting));
  if(f.date){d.date=f.date;d.invalidDate=false;}
  if(f.invalidDate)d.invalidDate=true;
  if(f.invalidTime)d.invalidTime=true;
  else if(f.hour!==null){d.period=null;d.hour=f.hour;d.minute=f.minute;d.explicit24=f.explicit24;d.invalidTime=false;}
  if(f.period&&!f.invalidTime)d.period=f.period;
  if(f.repeat)d.repeat=f.repeat;if(f.priority)d.priority=f.priority;if(f.unsupportedRepeat)d.unsupportedRepeat=true;
  if(d.awaiting==='title'&&f.title&&!isVoiceSaveReply(q)&&!/^(?:bataya to|bataya tha|maine bataya|told you|already told you)$/iu.test(f.title))d.title=d.call?assistantTitle(f.title)||'Call '+assistantName(f.title):assistantTitle(f.title);
  if(d.awaiting==='title'&&d.title)d.uncertainTitle=uncertainVoiceTitle(d.title);
  if(d.awaiting==='title'&&d.call&&d.title&&!/^Call /i.test(d.title))d.title='Call '+assistantName(d.title);
  asAdvance(d,spoken);return;
 }
 // Keep longer planning and list requests in their existing flows.
 const listOrPlan=/^(?:plan |make (?:a |my )?plan|show |list |what(?:'s| is) (?:on|due)|what do i|aaj ke (?:task|kaam)|आज के (?:काम|टास्क)|(?:на |что )|[\p{Script=Cyrillic}])/iu.test(q);
 const multiple=/(?:\band then\b|\balso remind\b|फिर याद|[;\n])/iu.test(q);
 if(multiple){bubble(q,'user');asConfirm('Give me one reminder at a time. Nothing saved.','एक बार में एक रिमाइंडर बताइए। अभी कुछ सेव नहीं किया।',spoken);return;}
 if(listOrPlan){bubble(q,'user');asConfirm(tCopy('Tell me which reminder to set.'),'बताइए, कौन सा रिमाइंडर लगाना है?',spoken);return;}
 const noted=q.match(/^(.+?)[,;]\s*(?:note\s*(?::|mein\b|me\b|that\b)|नोट\s*(?::|में))\s*(.+)$/iu);
 const f=assistantSlots(noted?noted[1]:q);
 const trigger=/(?:\b(?:remind|reminder|call|phone|baje|bajey|karna|karo|ko|aaj|kal)\b|याद|बजे|करना|कॉल|फोन)/iu;
 if(!trigger.test(q)&&f.hour===null&&!f.date&&!f.invalidTime&&!f.invalidDate)return priorCommand(q,spoken);
 pendingPeriod=null;plannerRevision++;bubble(q,'user');
 const call=/(?:\b(?:call|phone)\b|कॉल|फोन)/iu.test(f.title);
 assistantDraft={...f,title:assistantTitle(f.title),uncertainTitle:spoken&&uncertainVoiceTitle(f.title),notes:noted?asTrim(noted[2]).slice(0,1000):'',call};
 asAdvance(assistantDraft,spoken);
}


// The initial tap can yield several scheduled reminders. Follow-up questions use one turn.
let voicePendingBatch=null;
let voiceContextOwner=null,voiceContextLease=null;
function voiceLeaseKey(){if(typeof RemindNative.voiceSession==='function'){try{return RemindNative.voiceSession()||null;}catch{return null;}}return isPreview?voiceOwnerKey():null;}
function voiceContextValid(){const owner=voiceOwnerKey();if(owner!==null&&voiceContextOwner===owner&&voiceContextLease!==null&&voiceContextLease===voiceLeaseKey())return true;window.voiceOwnerChanged?.();return false;}
window.voiceOwnerChanged=(force=false)=>{const owner=voiceOwnerKey(),lease=voiceLeaseKey();if(!force&&voiceContextOwner===owner&&voiceContextLease===lease)return;voiceContextOwner=owner;voiceContextLease=lease;voicePendingBatch=null;plannerRevision++;pendingPeriod=null;pendingConfirmation=null;assistantDraft=null;regionalDraft=null;endSpokenSession();pauseSpokenCapture();$('voiceBatchReview')?.remove();$('chat')?.replaceChildren();if($('commandInput'))$('commandInput').value='';stopVoice();if(page==='Briefing'){pull();render();}};
function briefingOwnerVerified(owner){return owner!==null&&(isPreview||db.reminderOwnerVerified===owner);}
function voiceOwnerKey(){if(typeof RemindNative.voiceOwner==='function'){try{return RemindNative.voiceOwner()||null;}catch{return null;}}if(!isPreview)return null;const a=authState();return a.signedIn?(a.email?String(a.email).toLowerCase():null):a.configured===true||a.configured===false?"guest":null;}
const batchAction=/(?<![\p{L}\p{M}])(?:call|phone|remind|alarm|meeting|pay|buy|submit|send|pick up|take (?:my )?(?:medicine|medication)|bill\s+bhar(?:na|o)|daw(?:a|ai) lena|davai lena|दवा लेना|दवाई लेना|दवा खानी|दवाई खानी|जगा(?:ना|ओ)|याद|कॉल|फोन|अलार्म|मीटिंग|खरीद(?:ना|ो)|भुगतान|भरना|जमा|भेजना)(?![\p{L}\p{M}])/iu;
const batchCommand=/(?<![\p{L}\p{M}])(?:also remind|remind me|set (?:an?|the) (?:alarm|reminder)|याद दिला(?:ना|ओ| दो)|रिमाइंडर लगाओ)(?![\p{L}\p{M}])/iu;
function splitSpokenBatch(value,context=null){
 const cleaned=standardPeriods(String(value)).replace(/\s+/gu, x=>x.includes('\n')?'\n':' ').trim();
 if(hasClockChoices(asWords(cleaned)))return [cleaned];
 // Alternative times are clarification, not separate tasks. Never auto-split them.
 const separated=cleaned.split(/[;।!?\n]+|(?<![\p{L}\p{M}])(?:and then|aur phir|uske baad|और फिर|उसके बाद)(?![\p{L}\p{M}])/iu);
 if(separated.some(clause=>/(?<![\p{L}\p{M}])(?:or|ya|या)(?![\p{L}\p{M}])/iu.test(clause)&&assistantSlots(clause).invalidTime))return [cleaned];
 const separator=/(?:[;।!?\n]+|\.(?!\d)|(?<![\p{L}\p{M}])(?:and then|aur phir|uske baad|then|और फिर|उसके बाद|फिर|phir|aur|और|also|and|साथ ही)(?![\p{L}\p{M}]))/giu;
 let start=0,linkedFromPrevious=false;const parts=[];
 for(const sep of cleaned.matchAll(separator)){
  const left=asTrim(cleaned.slice(start,sep.index));
  const right=asTrim(cleaned.slice(sep.index+sep[0].length)).split(/[;।!?\n]|\.(?!\d)|(?<![\p{L}\p{M}])(?:and then|aur phir|uske baad|और फिर|उसके बाद)(?![\p{L}\p{M}])/iu)[0];
  const head=right.replace(/^(?:(?:और|and|then|aur|फिर|phir|also)\s+)+/iu,'');
  const first=assistantSlots(left),next=assistantSlots(head);
  const strongBoundary=/[;।!?\n.]|then|phir|uske baad|फिर|उसके बाद|also|साथ ही/iu.test(sep[0]);
  const bothActions=batchAction.test(left)&&batchAction.test(head);
  const anchoredTime=linkedFromPrevious||(first.hour!==null&&!first.invalidTime&&!first.invalidDate);
  const explicitSharedTime=/(?:^|\s)at the same time(?=\s|$)/iu.test(head)&&anchoredTime&&next.hour===null&&!next.period&&!next.invalidTime&&!next.invalidDate&&batchAction.test(head);
  const share=explicitSharedTime||!strongBoundary&&bothActions&&first.hour!==null&&next.hour===null&&!next.date&&!next.period&&!next.invalidTime&&!next.invalidDate
    &&!/later|afterwards|baad mein|बाद में|अलग समय/iu.test(head);
  if(left&&head&&(share||(anchoredTime&&(next.hour!==null||(strongBoundary&&batchCommand.test(head))))||
    (strongBoundary&&bothActions&&(anchoredTime||next.hour!==null)))){
   parts.push(left);
   if(share&&context)context.set(parts.length,parts.length-1);
   linkedFromPrevious=share;
   start=sep.index+sep[0].length;
  }
 }
 parts.push(asTrim(cleaned.slice(start)));
 // Natural dictation may omit punctuation or conjunctions. Only split a clearly
 // time-first list; an action-first sentence with multiple clocks requires review.
 if(parts.length===1){
  const normalized=hindiHourDigits(standardPeriods(asWords(cleaned)));
  const clocks=[...normalized.matchAll(/(?<![\p{N}:])\d{1,2}(?::\d{2})?\s*(?:am|pm|bajey?|बजे)(?![\p{L}\p{M}])/giu)];
  const lead=clocks.length?normalized.slice(0,clocks[0].index):'';
  if(clocks.length>1&&lead.length<=46&&!batchAction.test(lead)&&!/[;।!?]/u.test(normalized)){
   const cuts=[0];
   for(let i=1;i<clocks.length;i++){
    const at=clocks[i].index, priorEnd=clocks[i-1].index+clocks[i-1][0].length;
    const between=normalized.slice(priorEnd,at);
    const pre=between.match(/(?:^|\s)(?:(?:कल|आज|परसों|kal|aaj|parso|tomorrow|today)\s+)?(?:(?:सुबह|शाम|रात|दोपहर|subah|shaam|raat|dopahar|morning|evening)\s+)?(?:at\s+)?$/iu);
    cuts.push(at-(pre?.[0]?.length||0));
   }
   const list=cuts.map((cut,i)=>asTrim(normalized.slice(cut,cuts[i+1]??normalized.length)));
   if(list.every(x=>{const f=assistantSlots(x);return f.hour!==null&&(alarmIntent(x)||!!assistantTitle(f.title));}))parts.splice(0,1,...list);
  }
 }
 return parts.map(x=>x.replace(/^(?:(?:और|and|then|aur|फिर|phir|also|उसके बाद|uske baad)\s+)+/iu,'')
  .replace(/\s*(?:[,।.!]\s*)?(?:इसके लिए भी सेटअप कर दो|इसके लिए भी सेट कर दो|इसके लिए भी रिमाइंडर लगा दो|and set that too|set that too)\s*$/iu,'').trim()).filter(Boolean);
}
function batchCandidate(text,date,period,sharedPeriod){
 const cleaned=cleanVoiceTranscript(text).replace(/^(?:भाई|bhai|please)[,\s]+/iu,'')
  .replace(/(?:\s|^)(?:के लिए|ke liye)(?=\s+(?:[०-९0-9]|[\p{L}\p{M}]+\s+(?:बजे|baje)))/giu,' ');
 const notes=cleaned.match(/^(.+?)[,;]\s*(?:note\s*(?::|mein\b|that\b)|नोट\s*(?::|में))\s*(.+)$/iu);
 const source=notes?notes[1]:cleaned;
 const f=assistantSlots(source);
 const content=f.title.replace(/^(?:मुझे|मुझको|main|mujhe|mujhko|i need to|i have to)\s+/iu,'')
  .replace(/\s+(?:करनी है|करना है|करना होगा|karni hai|karna hai|कर दो|कर दीजिए|set it|set karo)$/iu,'');
 const alarmMode=alarmIntent(source);
 let title=alarmMode?(/जगा|wake/iu.test(source)?rcopy('Wake-up reminder','जागने का रिमाइंडर'):rcopy('Alarm reminder','अलार्म रिमाइंडर')):assistantTitle(content);
 if(!title&&!batchAction.test(source))title='';
 if(uncertainVoiceTitle(content))title='';
 return {...f,title,alarmMode,notes:notes?notes[2].slice(0,1000):'',date:f.date||date,period:f.period||(sharedPeriod?period:'')};
}
function batchTime(row){
 if(row.hour===null||row.invalidTime||(!row.period&&!row.explicit24))return '';
 const h=row.explicit24?row.hour:row.hour%12+(row.period==='pm'?12:0);
 return [h,row.minute].map(x=>String(x).padStart(2,'0')).join(':');
}
function batchProblem(row){
 if(!row.title)return 'title';
 if(row.invalidDate||!row.date)return 'date';
 if(row.hour===null||row.invalidTime)return 'time';
 const at=batchTime(row);if(!at)return 'period';
 if(new Date(row.date+'T'+at)<=new Date())return 'future';
 return '';
}
function assistantSoft(text,tag){
 if(!db.settings.voice)return;
 if(typeof RemindNative.speakAssistant==='function')RemindNative.speakAssistant(text,tag);else RemindNative.speak?.(text,tag);
}
function batchSay(en,hi){
 const tag=voiceReplyTag||db.settings.language||'en-IN';
 const phrase=tag.startsWith('hi')?hi:en;
 if(spokenSession)voiceFollowup(phrase,tag);else assistantSoft(phrase,tag);
}
function nextVoiceBatch(){
 const job=voicePendingBatch;if(!job)return;
 if(job.owner===null||job.owner!==voiceOwnerKey()||job.lease===null||job.lease!==voiceLeaseKey()){voicePendingBatch=null;endSpokenSession();return;}
 for(const row of job.rows){
  if(row.sameTimeAs!==undefined){
   const first=job.rows[row.sameTimeAs];
   if(first&&!batchProblem(first)){
    Object.assign(row,{date:row.date||first.date,hour:first.hour,minute:first.minute,period:first.period,explicit24:first.explicit24,sameTimeAs:undefined});
   }
  }
 }
 const i=job.rows.findIndex(batchProblem);
 if(i>=0){
  job.i=i;const row=job.rows[i];job.need=batchProblem(row);
  const q={title:['What should reminder '+(i+1)+' say?','रिमाइंडर '+(i+1)+' किस बात का है?'],date:['What date for '+row.title+'?','“'+row.title+'” किस दिन लगाऊँ?'],time:['What time for '+row.title+'?','“'+row.title+'” किस समय लगाऊँ?'],period:['Morning or evening for '+row.title+'?','“'+row.title+'” सुबह या शाम?'],future:['That time has passed. What day and time for '+row.title+'?','वह समय निकल गया। “'+row.title+'” किस दिन और किस समय लगाऊँ?']}[job.need];
  bubble(voiceReplyTag.startsWith('hi')?q[1]:q[0]);batchSay(...q);return;
 }
 if(job.rows.some(x=>x.unsupportedRepeat)){voicePendingBatch=null;endSpokenSession();bubble(rcopy('Unsupported recurring batch items need individual review. Nothing saved.','दोहराव या प्राथमिकता वाले काम अलग से जाँचें। कुछ सेव नहीं हुआ।'));return;}
 const rows=job.rows.map(x=>({title:x.title,notes:x.notes,date:x.date,time:batchTime(x),repeat:x.repeat||'none',priority:x.priority||'medium',category:x.category||reminderVoiceCategory(x.title),alarmMode:x.alarmMode!==false}));
 const keyOf=r=>r.date+'T'+r.time+'|'+(r.category||'Personal')+'|'+r.title.trim().toLowerCase().replace(/\s+/g,' ');const keys=rows.map(keyOf);const existing=new Set(tasks.filter(r=>!r.done).map(keyOf));if(new Set(keys).size!==keys.length||keys.some(k=>existing.has(k))){voicePendingBatch=null;endSpokenSession();bubble(rcopy('Duplicate reminders detected. Nothing saved.','एक जैसे रिमाइंडर मिले। कुछ सेव नहीं हुआ।'));return;}
 const signature=JSON.stringify(rows);
 if(job.confirmed!==signature){
  job.need='confirm';job.reviewSignature=signature;if(!spokenSession)setSpeakFocus(false);
  const box=$('chat');if(!box)return;
  $('voiceBatchReview')?.remove();const review=document.createElement('section');review.id='voiceBatchReview';review.className='voice-batch-summary';
  const list=document.createElement('ul');for(const [index,row] of rows.entries()){const li=document.createElement('li');for(const [field,type] of [['title','text'],['date','date'],['time','time']]){const input=document.createElement('input');input.type=type;input.value=row[field];input.setAttribute('aria-label',field+' '+(index+1));input.addEventListener('input',()=>{job.confirmed=null;job.reviewSignature=null;});li.append(input);}for(const [field,choices] of [['repeat',['none','daily','weekly','monthly','yearly']],['priority',['medium','low','high','urgent']],['category',voiceCategories]]){const sel=document.createElement('select');sel.setAttribute('aria-label',field+' '+(index+1));for(const value of choices){const opt=document.createElement('option');opt.value=value;opt.textContent=tCopy(value);sel.append(opt);}sel.value=row[field];sel.addEventListener('change',()=>{job.confirmed=null;job.reviewSignature=null;});li.append(sel);}list.append(li);}review.append(list);
  const confirm=document.createElement('button');confirm.type='button';confirm.className='btn';confirm.textContent=tCopy('Confirm');confirm.onclick=()=>{if(voicePendingBatch!==job)return;const edited=[...list.children].map(li=>[...li.querySelectorAll('input,select')].map(x=>x.value));if(edited.some(([title,date,time])=>!title.trim()||!date||!/^\d{2}:\d{2}$/.test(time))){bubble(rcopy('Complete all fields.','सभी जानकारी भरें।'));return;}const changed=edited.some(([title,date,time,repeat,priority,category],i)=>title!==rows[i].title||date!==rows[i].date||time!==rows[i].time||repeat!==rows[i].repeat||priority!==rows[i].priority||category!==rows[i].category);if(changed){edited.forEach(([title,date,time,repeat,priority,category],i)=>{const [hour,minute]=time.split(':').map(Number);Object.assign(job.rows[i],{title:title.trim(),date,hour,minute,repeat,priority,category,period:null,explicit24:true,invalidDate:false,invalidTime:false});});job.confirmed=null;}else job.confirmed=signature;review.remove();pauseSpokenCapture();nextVoiceBatch();};review.append(confirm);
  const cancel=document.createElement('button');cancel.type='button';cancel.className='btn soft';cancel.textContent=tCopy('Cancel');cancel.onclick=()=>{if(voicePendingBatch!==job)return;review.remove();voicePendingBatch=null;endSpokenSession();bubble(rcopy('Nothing saved.','कुछ सेव नहीं किया।'));};review.append(cancel);box.append(review);
  speakScreen('ready');
  const en=job.lang?regionalReviewPrompt(job.lang):'Check the reminders. Say “save it” or tap Confirm.',hi='रिमाइंडर देख लें। “सेव करो” बोलें या Confirm दबाएँ।';
  bubble(voiceReplyTag.startsWith('hi')?hi:en);if(spokenSession)batchSay(en,hi);return;
 }
 if(job.saving)return;job.saving=true;
 const reply=voiceReplyTag||db.settings.language||'en-IN';
 let error;try{error=send('saveVoiceBatch',{rows,owner:job.owner,lease:job.lease});}catch{voicePendingBatch=null;endSpokenSession();bubble(rcopy('Could not verify save. Check Tasks before trying again.','सेव की पुष्टि नहीं हुई। फिर कोशिश से पहले टास्क देखें।'));return;}finally{job.saving=false;}
 $('retryVoiceBatch')?.remove();
 if(error==='Could not save the change.'||error==='Could not save the change. Try again.'){voicePendingBatch=null;endSpokenSession();bubble(rcopy('Save status unknown. Check Tasks before retrying.','सेव की स्थिति स्पष्ट नहीं है। पहले टास्क देखें।'));return;}
 if(error){
  job.need='retry';
  const message=tCopy(error);
  const retryCopy=rcopy('Say “try again” or tap Retry.','“फिर कोशिश करो” बोलें या दोबारा दबाएँ।');
  bubble(message+' '+retryCopy);
  const retry=document.createElement('button');
  retry.type='button';retry.className='btn soft';retry.id='retryVoiceBatch';retry.textContent=tCopy('Retry');
  retry.onclick=()=>{if(voicePendingBatch!==job)return;pauseSpokenCapture();nextVoiceBatch();};
  (focusedSpeak()?$('orbStage'):$('chat'))?.appendChild(retry);
  batchSay('The reminders were not saved. Say try again or cancel.','रिमाइंडर सेव नहीं हुए। फिर कोशिश करो या रद्द करो बोलें।');return;
 }
 setSpeakFocus(false);voicePendingBatch=null;endSpokenSession();pull();render();
 const box=$('chat');if(!box)return;
 const alerts=Array.isArray(db.lastSavedAlerts)?db.lastSavedAlerts:[];
 const unscheduled=alerts.some(a=>a.status==='blocked'||a.status==='failed');
 const approximate=alerts.some(a=>a.status==='inexact');
 const status=alerts.length? (reply.startsWith('hi')
  ? rows.length+' रिमाइंडर सेव हुए।'+(unscheduled?' कुछ अलर्ट शेड्यूल नहीं हुए।':'')+(approximate?' कुछ अलर्ट देर से आ सकते हैं।':'')
  : rows.length+' reminders saved.'+(unscheduled?' Some alerts were not scheduled.':'')+(approximate?' Some alerts may arrive late.':''))
  :reply.startsWith('hi')
  ? rows.length+' रिमाइंडर सेव हुए।'+(!db.notifications?' नोटिफिकेशन बंद हैं।':!db.exact?' अलर्ट देर से आ सकते हैं।':'')
  : rows.length+' reminders saved.'+(!db.notifications?' Notifications are off.':!db.exact?' Alerts may arrive late.':'');
 bubble(status);
 const card=document.createElement('section');card.className='voice-batch-summary';
 card.innerHTML=`<ul>${rows.map((r,i)=>`<li><strong dir="auto">${esc(r.title)}</strong><div class="voice-due"><time datetime="${esc(r.date+'T'+r.time)}">${esc(timeLabel(r.time))}</time><span>${esc(dateLabel(r.date))}</span></div>${alertMessage(alerts[i]?.status)?`<small class="result-meta">${esc(alertMessage(alerts[i]?.status))}</small>`:''}</li>`).join('')}</ul><button class="btn soft" type="button" id="undoVoiceBatch">${esc(tCopy('Undo'))}</button>`;
 const blocked=alerts.find(a=>a.status==='blocked'), inexact=alerts.find(a=>a.status==='inexact');
 if(blocked||inexact)card.insertAdjacentHTML('beforeend',alertSettingsButton(blocked||inexact));
 else if(!alerts.length&&(!db.notifications||!db.exact)){
  const alertButton=document.createElement('button');
  alertButton.type='button';alertButton.className='btn soft';alertButton.id='batchAlertSettings';
  alertButton.dataset.native=db.notifications?'alarms':'notifications';
  alertButton.textContent=db.notifications?rcopy('Enable on-time alerts','समय पर अलर्ट चालू करें'):rcopy('Enable notifications','नोटिफिकेशन चालू करें');
  card.append(alertButton);
 }
 const label=document.createElement('p');label.className='voice-batch-result';label.textContent=status;card.prepend(label);
 box.append(card);speakScreen('saved');box.scrollTop=box.scrollHeight;assistantSoft(status,reply);
}
function answerVoiceBatch(answer){
 const job=voicePendingBatch;if(!job)return false;
 const q=asWords(answer);
 if(cancelSpoken.test(q)||regionalControl(q,job.lang,'cancel')){
  $('retryVoiceBatch')?.remove();$('voiceBatchReview')?.remove();setSpeakFocus(false);voicePendingBatch=null;endSpokenSession();bubble(rcopy('Nothing saved.','कुछ सेव नहीं किया।'));return true;
 }
 if(job.need==='confirm'){
  if(job.reviewSignature&&(isVoiceSaveReply(q)||regionalControl(q,job.lang,'save'))){job.confirmed=job.reviewSignature;$('voiceBatchReview')?.remove();nextVoiceBatch();return true;}
  if(job.lang||correctionLead.test(q)||/^(?:change|make it|set it for)\b|\binstead$/iu.test(q)){
   job.confirmed=null;job.reviewSignature=null;
   bubble(rcopy('Edit the intended reminder on the list, then tap Confirm.','लिस्ट में जिस रिमाइंडर को बदलना है उसे बदलें, फिर Confirm दबाएँ।'));
   batchSay('Which reminder changed? Edit it in the list, then confirm.','लिस्ट में सही रिमाइंडर का समय बदलें, फिर पुष्टि करें।');return true;
  }
  const en=job.reviewSignature?'Say save it or cancel.':'Tap Confirm to review your edits, or say cancel.';
  const hi=job.reviewSignature?'सेव करो या रद्द करो बोलें।':'बदलाव जाँचने के लिए Confirm दबाएँ, या रद्द करो बोलें।';
  bubble(rcopy(en,hi));batchSay(en,hi);return true;
 }
 if(job.need==='retry'){
  if(/^(?:try again|retry|save(?: it)?|save karo|फिर कोशिश करो|फिर से सेव करो|सेव करो)$/iu.test(q)){bubble(q,'user');nextVoiceBatch();return true;}
  const hint=rcopy('Say “try again” to save, or say “cancel”.','सेव करने के लिए “फिर कोशिश करो” बोलें, या “रद्द करो” बोलें।');
  bubble(hint);batchSay('Say try again or cancel.','फिर कोशिश करो या रद्द करो बोलें।');return true;
 }
 const r=job.rows[job.i],f=assistantSlots(q,true);
 const mode=job.need;
 if(mode==='title'&&!isVoiceSaveReply(q)){const title=assistantTitle(f.title);if(title&&!uncertainVoiceTitle(title))r.title=title;}
 if(['date','future'].includes(mode)&&f.date&&!f.invalidDate){r.date=f.date;r.invalidDate=false;}
 if(['time','period','future'].includes(mode)){
  if(f.invalidTime)r.invalidTime=true;
  else if(f.hour!==null){r.period=null;r.hour=f.hour;r.minute=f.minute;r.explicit24=f.explicit24;r.invalidTime=false;}
  if(!f.invalidTime){if(f.period)r.period=f.period;
   else if(!asEvening.test(q)&&asMorning.test(q))r.period='am';
   else if(!asMorning.test(q)&&asEvening.test(q))r.period='pm';}
 }
 bubble(q,'user');nextVoiceBatch();return true;
}
function regionalBatchParts(value,tag){
 const lang=regionalLexicon(value,tag);
 if(!lang)return null;
 const l=REGIONAL_VOICE[lang];
 // Spoken transcripts do not always include punctuation. Split a local
 // connector only before another explicit reminder command, not inside titles.
 const boundaries=lang==='fr'?/[;；\n]+|(?<![\p{L}\p{M}])(?:et\s+puis|puis|ensuite)\s+(?=rappelle(?:z)?[- ]moi\b)/iu:/[;；\n]+/u;
 const parts=value.split(boundaries).map(asTrim).filter(Boolean);
 if(parts.length<2)return null;
 const rows=parts.map(input=>{
  const f=parseRegionalSlots(input,l);
  return {...f,invalidDate:f.conflict,invalidTime:f.conflict,explicit24:!f.period&&(f.hour===0||f.hour>12),alarmMode:true};
 });
 return {lang,parts,rows};
}
function trySpokenBatch(value,tag){
 const regional=regionalBatchParts(value,tag);
 if(regional){
  const {rows,parts,lang}=regional;
  if(rows.length>6||rows.some(x=>batchProblem(x)||!x.hadCommand)){
   regionalAsk(REGIONAL_VOICE[lang].ask[2],lang,true);return true;
  }
  voicePendingBatch={rows,i:0,need:'',lang,owner:voiceOwnerKey(),lease:voiceLeaseKey()};
  bubble(parts.join('\n'),'user');nextVoiceBatch();return true;
 }
 const clockLinks=new Map();
 const parts=splitSpokenBatch(value,clockLinks);
 if(parts.length<2)return false;
 const lang=(tag||'').split('-')[0];
 if(!['hi','en'].includes(lang)||parts.length>6||
    parts.some(x=>planIntent(x)||eventDraftFromSpeech(x))){
  asConfirm('Nothing saved. Say two to six reminders in Hindi or English, or add events separately.','कुछ सेव नहीं किया। हिंदी या अंग्रेज़ी में 2 से 6 एक बार वाले रिमाइंडर बोलें; इवेंट अलग जोड़ें।',true);
  return true;
 }
 let date=null,period='';
 const shared=/(?:^(?:भाई[, ]*)?(?:कल|आज)\s+(?:सुबह|शाम|रात)\s+के\s+लिए|^(?:bhai[, ]*)?(?:kal|aaj)\s+(?:subah|shaam|raat)\s+ke\s+liye|^(?:for\s+)(?:tomorrow|today)\s+(?:morning|evening))/iu.test(parts[0]);
 const rows=parts.map((x,i)=>{
  const clause=clockLinks.has(i)?x.replace(/(?:^|\s)at the same time(?=\s|$)/iu,' '):x;
  const r=batchCandidate(clause,i>0?date:null,period,shared&&i>0);
  if(r.date)date=r.date;
  if(i===0&&shared&&r.period)period=r.period;
  if(clockLinks.has(i))r.sameTimeAs=clockLinks.get(i);
  return r;
 });
 voicePendingBatch={rows,i:0,need:'',owner:voiceOwnerKey(),lease:voiceLeaseKey()};bubble(parts.join('\n'),'user');nextVoiceBatch();return true;
}
let voiceActive=false, voiceHasPartial=false, voiceAttempt='', heardVoiceTag='', voiceInputRequest='';
let onlineTurn=null,onlineHistory=null,onlineSerial=0;
function discardOnlinePending(){if(onlineTurn)clearTimeout(onlineTurn.timeout);onlineTurn=null;}
function clearOnlineTurn(){discardOnlinePending();onlineHistory=null;}
const cancelSpoken=/^(?:cancel|stop|never mind|chhodo|rehne do|छोड़ो|रहने दो|रद्द(?: करो)?)$/iu;
function routeOnlineReminder(value,tag,apply=(text)=>command(text,true,tag),kind='single'){
 if(!focusedSpeak()||!spokenSession||isPreview||db.settings.onlineReminderHelp!==true||
  !authState().signedIn||typeof RemindNative.onlineReminderTurnBound!=='function'||cancelSpoken.test(asWords(value)))return false;
 const id=++onlineSerial,localDraft=hasSpokenDraft();
 const payload=JSON.stringify({request:(onlineHistory?.request||value).slice(0,3500),language:tag,
  ...(onlineHistory?{question:onlineHistory.question,reply:value.slice(0,1000)}:{}),
  ...(localDraft?{deviceFollowup:$('speakQuestion')?.textContent?.slice(0,170)||''}:{}),
  hint:kind});
 const timeout=setTimeout(()=>window.onlineReminderResult(id,null),10000);
 onlineTurn={id,value,tag,timeout,kind,apply,localDraft,owner:voiceOwnerKey(),lease:voiceLeaseKey()};
 try{RemindNative.onlineReminderTurnBound(id,payload,db.actionBinding);}catch{window.onlineReminderResult(id,null);}
 return true;
}
function sameReminderFacts(initial,normalized,tag='en-IN'){
 const a=assistantSlots(initial),b=assistantSlots(normalized);
 const clockKnown=a.hour!==null||a.period!==null||a.date!==null;
 if(a.invalidDate||a.invalidTime||b.invalidDate||b.invalidTime||a.unsupportedRepeat||b.unsupportedRepeat)return false;
 const localLanguage=/^(?:en|hi)(?:-|$)/i.test(tag);
 if((clockKnown||localLanguage)&&['date','hour','minute','period'].some(k=>a[k]!==b[k]))return false;
 if((localLanguage||a.repeat!==null)&&a.repeat!==b.repeat)return false;
 if((localLanguage||a.priority!==null)&&a.priority!==b.priority)return false;
 return alarmIntent(initial)===alarmIntent(normalized)&&!eventDraftFromSpeech(normalized)&&!planIntent(normalized)&&
  !cancelSpoken.test(asWords(normalized));
}
window.onlineReminderResult=(id,result)=>{
 if(onlineTurn?.id!==id)return;
 if(onlineTurn.owner===null||onlineTurn.owner!==voiceOwnerKey()||onlineTurn.lease!==voiceLeaseKey()||!focusedSpeak()||!spokenSession||!voiceContextValid()){clearOnlineTurn();return;}
 const {value,tag,timeout,apply,kind,localDraft}=onlineTurn;clearTimeout(timeout);onlineTurn=null;
 const question=typeof result?.question==='string'?result.question.trim():'';
 const instruction=typeof result?.instruction==='string'?result.instruction.trim():'';
 const original=onlineHistory?.request||value,fields=assistantSlots(original);
 const explicit=alarmIntent(original)||eventDraftFromSpeech(original)||planIntent(original)||
  (fields.date&&fields.hour!==null);
 if(!localDraft&&kind==='single'&&!explicit&&question&&question.length<=170&&!instruction&&(!onlineHistory||onlineHistory.turns<3)){
  onlineHistory={request:original,question,turns:(onlineHistory?.turns||0)+1};
  voiceQuestion(question);voiceFollowup(question,tag);return;
 }
 const hadCloudContext=Boolean(onlineHistory);
 const originalTurns=hadCloudContext?original+' '+value:value;
 onlineHistory=null;
 let normalized='';
 if(!localDraft&&instruction&&instruction.length<=1800&&!question){
  if(kind==='single'&&!eventDraftFromSpeech(original)&&!planIntent(original)&&splitSpokenBatch(instruction).length<2){
   if(sameReminderFacts(originalTurns,instruction,tag))normalized=instruction;
  }else if(kind==='batch'){
   const before=splitSpokenBatch(value),after=splitSpokenBatch(instruction);
   if(before.length>1&&before.length===after.length&&before.every((row,i)=>sameReminderFacts(row,after[i],tag)))normalized=instruction;
  }
 }
 try{
  if(normalized&&kind==='single'){command(normalized,true,tag);}
  else apply(normalized||(hadCloudContext?originalTurns:value));
 }finally{checkSpeakProgress();}
};
let spokenSession=false,voiceReplyTag='',voiceCue=0,voiceSerial=0,voiceCueTimer=0;
function clearVoiceCue(){clearTimeout(voiceCueTimer);voiceCueTimer=0;voiceCue=0;}
function pauseSpeakInterface(message){
 voiceActive=false;
 orbPhase('paused',message);
 if($('speakResumeHint'))$('speakResumeHint').textContent=message;
}
function processSpokenInput(){
 voiceActive=false;voiceHasPartial=false;
 if(spokenSession&&focusedSpeak())orbPhase('processing','Checking request…');
 else voiceIdle();
}
function checkSpeakProgress(){
 // A parser path that didn't save or ask a question must not leave a dead orb.
 if(spokenSession&&focusedSpeak()&&!voiceCue&&!voiceActive&&$('orbStage')?.dataset.phase==='processing'){
  const q=$('speakQuestion')?.textContent||rcopy('Say what you want to be reminded about.','बताएँ किस बात की याद दिलाऊँ।');
  voiceQuestion(q);voiceFollowup(q,voiceReplyTag||db.settings.language||'en-IN');
 }
}
function hasSpokenDraft(){return Boolean(voicePendingBatch||assistantDraft||regionalDraft||pendingPeriod||pendingConfirmation);}
function pauseSpokenCapture(text){
 discardOnlinePending();
 const wasListening=voiceActive;clearVoiceCue();voiceActive=false;voiceHasPartial=false;
 if(wasListening)RemindNative.open('voice-stop','');
 stopVoice();voiceIdle(text);
}
let voiceSilenceRetries=0, previewRec=null, liveReminderPrimary=false;
function endSpokenSession(){
 if(liveReminderPrimary){liveReminderPrimary=false;RemindNative.liveStop?.();}
 voicePendingBatch=null;spokenSession=false;clearOnlineTurn();clearVoiceCue();voiceReplyTag='';voiceInputRequest='';voiceSilenceRetries=0;
}
function voiceFollowup(text,tag){
 if(!spokenSession||!$('micStatus'))return;
 clearVoiceCue();const id=++voiceSerial;voiceCue=id;
 orbPhase('reply',rcopy('Speaking… Mic opens after this.','ऐप बोल रहा है। इसके बाद माइक खुलेगा।'));
 if(db.settings.voice&&!isPreview){
  voiceCueTimer=setTimeout(()=>{if(voiceCue===id){clearVoiceCue();stopVoice();if(document.hidden)pauseSpeakInterface(rcopy('Tap to continue.','जारी रखने के लिए दबाएँ।'));else listen(undefined,true);}},13500);
  try{RemindNative.speakTurn(id,text,tag);}catch{window.nativeVoiceTurnEnded(id,true);}
 }
 else window.nativeVoiceTurnEnded(id,true);
}
window.nativeVoiceTurnEnded=(id,resume)=>{
 if(voiceCue!==id)return;
 clearVoiceCue();
 if(!spokenSession||!focusedSpeak())return;
 if(!resume||document.hidden){pauseSpeakInterface(rcopy('Tap to continue.','जारी रखने के लिए दबाएँ।'));return;}
 listen(undefined,true);
};
function transcriptReply(value,reported,detected){
 const local=regionalLexicon(value,reported);if(local)return REGIONAL_VOICE[local].tag;
 if(detected&&reported)return reported;
 if(/\p{Script=Devanagari}|\b(?:shaam|sham|subah|baje|yaad|kal|aaj|karna|karo)\b/iu.test(value))return 'hi-IN';
 if(/\p{Script=Cyrillic}/u.test(value))return 'ru-RU';
 return voiceReplyTag||reported||'en-IN';
}
function orbPhase(phase,text){
 const stage=$('orbStage'),status=$('micStatus'),mic=$('voiceMic'),finish=$('voiceCancel');
 if(stage){stage.dataset.phase=phase;if(phase!=='listening')stage.style.setProperty('--mic-level','0');}if(['idle','waiting'].includes(phase))ws07ShowTranscript('');
 if(status)status.textContent=tCopy(text);
 if(mic){
  mic.disabled=!['idle','language','paused'].includes(phase);
  mic.setAttribute('aria-label', phase==='paused'?rcopy('Resume listening','फिर से सुनें'):tCopy('Start listening'));
 }
 if($('speakResumeHint'))$('speakResumeHint').hidden=phase!=='paused';
 if($('voiceRecovery'))$('voiceRecovery').hidden=phase!=='language';
 if($('speakPeriodOptions')){
  const slot=assistantDraft?.awaiting||voicePendingBatch?.need;
  $('speakPeriodOptions').hidden=!focusedSpeak()||slot!=='period'||!['reply','waiting','listening','paused','language'].includes(phase);
 }
 if(finish)finish.hidden=phase!=='listening';
 if($('cancelRecording'))$('cancelRecording').hidden=!['waiting','listening','processing','reply','paused','language'].includes(phase);
 if(status&&phase==='listening'){status.textContent=ui2(11);speakScreen(pendingConfirmation||voicePendingBatch?.need==='confirm'?'ready':'live');}else if(phase==='idle'||phase==='language'){if(!['ready','saved'].includes($('panel').dataset.view))speakScreen($('chat')?.childElementCount?'conversation':'idle');}
}
function voiceIdle(text){
 voiceActive=false;orbPhase('idle',text||'Tap to speak');
}
function listen(locale,follow=false){
 if(!$('micStatus')||voiceActive||!voiceContextValid())return;
 setSpeakFocus(true);
 const continuing=follow||spokenSession;
 if(!follow)voiceSilenceRetries=0;
 if($('panel').dataset.view==='saved')speakScreen('live');
 if(!continuing){voiceSilenceRetries=0;voiceQuestion('');endSpokenSession();spokenSession=isPreview||typeof RemindNative.speakTurn==='function';}
 if(isPreview){
  stopVoice();
  voiceActive=true;voiceHasPartial=false;heardVoiceTag='';
  const SR=window.SpeechRecognition||window.webkitSpeechRecognition;
  if(SR){
   try{
    const rec=new SR();previewRec=rec;
    rec.lang=locale||db.settings.input||'en-IN';rec.interimResults=true;rec.maxAlternatives=1;
    let gotResult=false;
    orbPhase('listening','Listening…');
    if(!continuing)voiceQuestion(rcopy('Speak your reminder. I’m listening until it’s saved.','अपना रिमाइंडर बोलें। सेव होने तक मैं सुन रहा हूँ।'));
    rec.onresult=ev=>{
     let text='',final=false;
     for(let i=ev.resultIndex;i<ev.results.length;i++){
      text+=ev.results[i][0].transcript;
      if(ev.results[i].isFinal)final=true;
     }
     if(!final){window.plannerVoicePartial(text);return;}
     gotResult=true;previewRec=null;window.plannerVoiceResult(text,rec.lang,true);
    };
    rec.onerror=()=>{if(previewRec===rec){previewRec=null;if(!gotResult&&voiceActive)window.plannerVoiceStatus('Didn’t hear anything.','idle');}};
    rec.onend=()=>{if(previewRec===rec){previewRec=null;if(!gotResult&&voiceActive)window.plannerVoiceStatus('Didn’t hear anything.','idle');}};
    rec.start();
    return;
   }catch{previewRec=null;}
  }
  if($('panel'))$('panel').dataset.previewOrb='true';
  orbPhase('listening',rcopy('Listening… Speak or type below','सुन रहा हूँ… बोलें या नीचे लिखें'));
  if(!continuing)voiceQuestion(rcopy('Orb active — speak or type a reminder until saved.','ऑर्ब सक्रिय है — रिमाइंडर बोलें या लिखें।'));
  return;
 }
 stopVoice();
 voiceActive=true;voiceHasPartial=false;heardVoiceTag='';
 if(!follow&&!locale&&db.settings.liveReminderAudio===true&&liveGeminiAvailable()&&authState().signedIn&&!hasSpokenDraft()){
  liveReminderPrimary=true;
  orbPhase('waiting',rcopy('Connecting Gemini Live…','Gemini Live से जुड़ रहे हैं…'));
  if(isPreview)RemindNative.liveStart('reminder','');else RemindNative.liveStartBound?.('reminder','',db.actionBinding);
  return;
 }
 const status=$('voiceLanguageStatus');if(status){status.hidden=true;status.textContent='';}
 // Reply language is not necessarily installed as an offline mic model.
 // Keep using the original recognizer configuration across follow-ups.
 if(locale)voiceInputRequest=locale;
 else if(!voiceInputRequest)voiceInputRequest=(db.settings.inputAuto?'auto:':'')+(db.settings.input||'en-IN');
 voiceAttempt=voiceInputRequest.replace(/^auto:/,'');
 orbPhase('waiting','Starting mic…');const action=!hasSpokenDraft()&&!locale&&RemindNative.supportsVoiceSession?.()?'voice-session':'voice';(isPreview?RemindNative.open(action,voiceInputRequest):RemindNative.openBound(action,voiceInputRequest,db.actionBinding));
}
window.nativeLiveEvent=(state,role,value)=>{
 if(liveReminderPrimary&&$('sheet').dataset.screen==='speak'&&$('micStatus')){
  if(!voiceContextValid())return;
  if(state==='reconnecting'){orbPhase('waiting',value);if($('commandInput'))$('commandInput').value='';return;}
  if(state==='listening'){orbPhase('listening',rcopy('Gemini Live listening…','Gemini Live सुन रहा है…'));return;}
  if(state==='text'){
   if(role==='input'&&$('commandInput')){$('commandInput').value=($('commandInput').value+value).slice(-1200);ws07ShowTranscript($('commandInput').value);}
   else if(role==='output'&&value)voiceQuestion(value);
   return;
  }
  if(state==='tool_question'&&value){voiceQuestion(value);bubble(value,'ai');return;}
  if(state==='tool_instruction'&&value){
   liveReminderPrimary=false;RemindNative.liveStop?.();voiceActive=false;
   const heard=$('commandInput')?.value.trim()||'',tag=transcriptReply(heard,voiceReplyTag||db.settings.input||'en-IN',false);
   const lines=splitSpokenBatch(String(value)),before=splitSpokenBatch(heard);
   const safe=heard&&before.length===lines.length&&before.every((row,i)=>sameReminderFacts(row,lines[i],tag));
   if(!safe){voiceIdle();showSpeakTyping(false);voiceQuestion(rcopy('Check the captured words before submitting. No reminder was saved.','भेजने से पहले सुने गए शब्द जाँचें। कोई रिमाइंडर सेव नहीं हुआ।'));return;}
   if(lines.length>1){if(!trySpokenBatch(lines.join(' and then '),tag)){voiceIdle();showSpeakTyping(false);}}
   else command(lines[0]||value,true,tag);
   return;
  }
  if(state==='error'){
   liveReminderPrimary=false;voiceActive=false;
   if($('commandInput')?.value.trim()){voiceIdle();showSpeakTyping(false);voiceQuestion(rcopy('Review the captured text before continuing.','जारी रखने से पहले सुने गए शब्द जाँचें।'));}
   else listen(undefined,true);
   return;
  }
  if(state==='done'){liveReminderPrimary=false;voiceIdle();return;}
 }
 if(!$('liveStart')||!$('liveStart').hidden)return;
 if(state==='reconnecting'){$('liveOrb').dataset.phase='idle';$('liveStatus').textContent=value;$('liveHeard').textContent='';$('liveReply').textContent='';}
 if(state==='listening'){$('liveOrb').dataset.phase='listening';$('liveStatus').textContent=value;}
 if(state==='done'||state==='error')window.nativeLiveReset?.(tCopy(value));
 if(state==='text'){
  $('liveText').hidden=false;const el=$(role==='input'?'liveHeard':'liveReply');el.textContent=(el.textContent+value).slice(-1200);
 }
};
function finishListening(){
 if(!voiceActive||$('orbStage')?.dataset.phase!=='listening')return;
 if(liveReminderPrimary){liveReminderPrimary=false;RemindNative.liveStop?.();voiceActive=false;voiceIdle();showSpeakTyping(false);voiceQuestion(rcopy('Review the captured text, then submit.','सुने गए शब्द जाँचें, फिर भेजें।'));return;}
 orbPhase('processing','Checking request…');(isPreview?RemindNative.open('voice-finish',''):RemindNative.openBound('voice-finish','',db.actionBinding));
}
window.plannerVoiceStatus=(status,phase)=>{
 if(tourNativeVoiceStatus(status,phase))return;

 if(!$('micStatus')||!voiceActive)return;
 if(phase==='paused'){
  pauseSpeakInterface(rcopy('Tap to continue.','जारी रखने के लिए दबाएँ।'));return;
 }
 if(status==='Microphone permission is off.'||status==='Couldn’t start the mic.'){
  pauseSpeakInterface(rcopy('Microphone unavailable. Tap to try again or type instead.','माइक उपलब्ध नहीं है। फिर कोशिश करें या लिखें।'));return;
 }
 if(status==='Offline voice unavailable.'){
  const message=rcopy('Type your reminder instead.','रिमाइंडर लिखें।');voiceIdle(message);showSpeakTyping(false);voiceQuestion(message);return;
 }
 if(phase==='waiting'||phase==='listening'||phase==='processing')orbPhase(phase,status);
 else if(phase==='language'){
  voiceActive=false;
  const name=locOptions.find(([tag])=>tag===voiceAttempt)?.[1].split(' · ')[0].replace(/ \(.+\)$/,'')||'Selected';
  orbPhase('language',voiceAttempt.startsWith('ru')?'Russian voice unavailable':name+' voice unavailable');
  $('tryEnglish').hidden=voiceAttempt.startsWith('en');
  if($('speakPeriodOptions')?.hidden)voiceQuestion(rcopy('This mic language is unavailable. Try English or type your answer.','इस भाषा में माइक उपलब्ध नहीं है। अंग्रेज़ी आज़माएँ या जवाब लिखें।'));
 }else if(spokenSession&&$('sheet').dataset.screen==='speak'&&!document.hidden&&$('panel')?.dataset.voiceTyping!=='true'&&voiceSilenceRetries<4){
  voiceActive=false;voiceSilenceRetries++;
  const question=$('speakQuestion')?.textContent;
  const missed=/missed|couldn’t hear|didn’t hear/i.test(status);
  if(missed&&question){
   const repeat=rcopy('I didn’t get the full reply. ','पूरा जवाब सुनाई नहीं दिया। ');
   bubble(repeat.trim());
   voiceFollowup(repeat+question,voiceReplyTag||db.settings.language||'en-IN');
  }else voiceFollowup(question||rcopy('Didn’t catch that. Say your reminder, or say cancel.','समझ नहीं आया। अपना रिमाइंडर बोलें, या रद्द कहें।'),voiceReplyTag||db.settings.language||'en-IN');
 }else {
  const message=rcopy('Tap to speak again.','फिर बोलने के लिए माइक दबाएँ।');
  if(spokenSession&&focusedSpeak())pauseSpeakInterface(message);
  else voiceIdle(message);
 }
};
window.plannerVoiceLevel=value=>{
 const stage=$('orbStage');
 if(!voiceActive||!stage||stage.dataset.phase!=='listening')return;
 stage.style.setProperty('--mic-level',String(Math.max(0,Math.min(Number(value)||0,100))/100));
};
window.plannerVoicePartial=value=>{
 const input=$('commandInput');
 if(!voiceActive||!input||$('orbStage')?.dataset.phase!=='listening'||typeof value!=='string')return;
 input.value=cleanVoiceTranscript(value);voiceHasPartial=true;ws07ShowTranscript(input.value);
 try{input.scrollLeft=input.scrollWidth;}catch{}
};
function voiceLanguageName(tag){
 const match=locOptions.find(([k])=>k===tag);
 if(match)return match[1];
 try{return new Intl.DisplayNames([languageCode],{type:'language'}).of(tag)||tag;}catch{return tag;}
}
window.plannerVoiceLanguage=(tag,mode)=>{
 if(!voiceActive||typeof tag!=='string'||!(/^[a-z]{2,3}(?:-[a-z0-9]{2,8}){0,3}$/i.test(tag)))return;
 heardVoiceTag=tag;
 const el=$('voiceLanguageStatus');if(!el)return;
 if(mode==='fallback'){el.hidden=true;el.textContent='';return;}
 const name=voiceLanguageName(tag);
 el.hidden=false;
 el.textContent=mode==='detected'?rcopy('Detected: ','पहचानी गई भाषा: ')+name:mode==='auto'?rcopy('Detecting language…','भाषा पहचान रहे हैं…'):name;
};
window.plannerVoiceSessionPartial=value=>{
 if(voiceActive&&!voiceContextValid())return;
 if(voiceActive&&$('commandInput')&&typeof value==='string'){
  $('commandInput').value=value.trim().slice(0,3500);voiceHasPartial=true;ws07ShowTranscript($('commandInput').value);
  $('commandInput').scrollLeft=$('commandInput').scrollWidth;
 }
};
window.plannerVoiceSessionResult=(value,tag,detected)=>{
 if(!voiceActive||$('sheet').dataset.screen!=='speak'||typeof value!=='string'||!value.trim()||!voiceContextValid())return;
 const reply=db.settings.inputAuto?transcriptReply(value,tag,detected):tag;
 const parts=regionalBatchParts(value,reply)?.parts||splitSpokenBatch(value);
 if(parts.length<2){
  const joined=value.replace(/\s+/g,' ').trim();
  const clocks=(hindiHourDigits(standardPeriods(asWords(joined))).match(/(?:\d{1,2}(?:[:.]\d{2})?\s*(?:am|pm|बजे|bajey?))(?![\p{L}\p{M}])/giu)||[]).length;
  if(clocks<2){window.plannerVoiceResult(joined,tag,detected);return;}
  processSpokenInput();$('commandInput').value=joined;voiceReplyTag=reply;
  const ambiguous=()=>asConfirm('Say each reminder separately, with its own time. Nothing was saved.','हर रिमाइंडर उसका समय देकर अलग से बोलें। अभी कुछ सेव नहीं हुआ।',true);
  if(!routeOnlineReminder(value,reply,ambiguous,'ambiguous-batch'))ambiguous();return;
 }
 processSpokenInput();$('commandInput').value='';voiceReplyTag=reply;
 if(!routeOnlineReminder(value,reply,text=>trySpokenBatch(text,reply),'batch'))trySpokenBatch(value,reply);
};
window.plannerVoiceResult=(value,tag,detected)=>{
 if(tourNativeVoiceResult(value,tag))return;

 if(!$('micStatus')||typeof value!=='string'||!value.trim()||!voiceActive||!voiceContextValid())return;
 voiceSilenceRetries=0;
 const input=$('commandInput');if(input)input.value='';
 processSpokenInput();
 const reported=typeof tag==='string'&&tag?tag:heardVoiceTag||voiceAttempt;
 const activeTag=db.settings.inputAuto?transcriptReply(value,reported,detected):reported;
 if(spokenSession){voiceReplyTag=activeTag;
  if(db.settings.inputAuto&&!detected&&activeTag.split('-')[0]!==reported.split('-')[0]){
   const el=$('voiceLanguageStatus');if(el){el.hidden=false;el.textContent=rcopy('Reply language: ','जवाब की भाषा: ')+voiceLanguageName(activeTag);}
  }
 }
 if(!hasSpokenDraft()&&routeOnlineReminder(value,activeTag,text=>applyVoiceTranscript(text,activeTag)))return;
 applyVoiceTranscript(value,activeTag);
};
function applyVoiceTranscript(value,activeTag){
 if(!voiceContextValid())return;
 const input=$('commandInput');
 const speechLang=activeTag.split('-')[0];
 const local=regionalLexicon(value,activeTag);
 if(!VOICE_COMMAND_LANGS.has(speechLang)&&!local&&!regionalDraft&&!pendingConfirmation&&!voicePendingBatch){
  if(spokenSession){voiceFollowup(rcopy('Please say the task and time clearly.','कृपया काम और समय साफ़ बोलें।'),activeTag);return;}
  if(input){input.value=value;showSpeakTyping();}
  const label=$('micStatus');if(label)label.textContent=rcopy('Check the text, or add the reminder manually.','टेक्स्ट जाँचें या रिमाइंडर खुद जोड़ें।');
  return;
 }
 if(local&&!regionalDraft&&!pendingConfirmation&&!voicePendingBatch){
  const f=parseRegionalSlots(value,REGIONAL_VOICE[local]);
  if(!f.date&&f.hour===null&&!f.period&&!f.hadCommand){
   if(spokenSession){voiceFollowup(rcopy('Please say the task and time clearly.','कृपया काम और समय साफ़ बोलें।'),activeTag);return;}
   if(input){input.value=value;showSpeakTyping();const label=$('micStatus');if(label)label.textContent=rcopy('Check the text, or add the reminder manually.','टेक्स्ट जाँचें या रिमाइंडर खुद जोड़ें।');return;}
  }
 }
 try{command(value,true,activeTag);}finally{checkSpeakProgress();}
}

$('phoneIcon').innerHTML=artImage('logo','brand-art');
$('settingsBtn').onclick=()=>{
 if(page==='Profile')return;
 if(page!=='Settings'&&!(page==='Notifications'&&notificationReturn==='Profile'))profileReturn=page;
 go('Profile');
};
$('notificationsBtn').onclick=()=>{if(page==='Notifications')go(notificationReturn);else{notificationReturn=page;go('Notifications');}};
$('screen').addEventListener('input',e=>{if(e.target.id==='refTaskSearch'){refTasksState.search=e.target.value;$('clearTaskSearch').hidden=!e.target.value;$('refSearchResults').innerHTML=refTasksList();}});
$('phone').addEventListener('click',e=>{
 const btn=e.target.closest('button');if(!btn)return;
 if(btn.dataset.page)go(btn.dataset.page);
 if(btn.id==='clearTaskSearch'){const field=$('refTaskSearch');field.value='';field.dispatchEvent(new Event('input',{bubbles:true}));field.focus();return;}
 if(btn.id==='refHomeSpeak'||btn.id==='taskVoiceShortcut')openSheet(()=>assistant(false));
 if(btn.id==='refViewTasks'){refTasksState.search='';filter='All';go('Tasks');}
 if(btn.id==='openBriefing')go('Briefing');
 if(btn.id==='backBriefing')go('Home');
 if(btn.id==='briefStop'){stopVoice();btn.hidden=true;if($('briefStatus'))$('briefStatus').textContent=refDate();}
 if(btn.dataset.plannerMode){plannerMode=btn.dataset.plannerMode;render();$('screen').querySelector('[data-planner-mode][aria-pressed=true]')?.focus({preventScroll:true});}
 if(btn.dataset.monthStep){monthOffset=Math.max(-24,Math.min(24,monthOffset+Number(btn.dataset.monthStep)));monthSelected='';render();$('screen').querySelector('[data-month-step="'+btn.dataset.monthStep+'"]:not([disabled])')?.focus({preventScroll:true});}
 if(btn.dataset.monthDay){const d=parseDate(btn.dataset.monthDay),n=new Date();monthOffset=Math.max(-24,Math.min(24,12*(d.getFullYear()-n.getFullYear())+d.getMonth()-n.getMonth()));monthSelected=btn.dataset.monthDay;render();$('screen').querySelector('[data-month-day][aria-pressed=true]')?.focus({preventScroll:true});}
 if(btn.dataset.refVoice==='plan')go('Plan');
 if(btn.dataset.refVoice==='birthday')eventForm({voiceDraft:true,type:'Birthday'});
 if(btn.dataset.refVoice==='meeting'||btn.dataset.refVoice==='wake'){const input=$('commandInput');input.value=btn.dataset.refVoice==='meeting'?rcopy('Remind me about my meeting tomorrow at 4 PM','कल शाम 4 बजे मीटिंग की याद दिलाना'):rcopy('Wake me tomorrow at 6:30 AM','कल सुबह 6:30 बजे जगाना');input.focus();}
 if(btn.dataset.intro){introAction(btn.dataset.intro);return;}

 if(btn.id==='backProfile'){go(profileReturn);$('settingsBtn').focus();}
 if(btn.id==='previewTour'&&isPreview){startIntro(false);return;}
 if(btn.id==='openFamily'){if(!isPreview&&!authState().signedIn){beginEmailAccount('signin');return;}openSheet(()=>familyHome());return;}
 if(btn.dataset.familyAction){handleFamilyButton(btn);return;}
 if(btn.id==='openAppGuide'){openSheet(appGuideSheet);return;}
 if(btn.id==='guideTrySpeak'){closeSheet();openSheet(()=>assistant(true));return;}
 if(btn.id==='replayAppTour'){closeSheet();startIntro(true);return;}
 if(btn.id==='chooseProfilePhoto'||btn.id==='removeProfilePhoto'){profilePhotoRequest(btn.id==='chooseProfilePhoto'?'pick':'remove');return;}
 if(btn.id==='openRegionalSettings'){openSheet(openLocaleTool);return;}
 if(btn.id==='profileSettingsToggle'){toggleProfileSettings();return;}
 if(btn.dataset.pref||btn.dataset.refPref){
  const ref=btn.dataset.refPref||({voice:'Voice',language:'Language'})[btn.dataset.pref];
  if(ref){preferencesReturn=page;go(ref);}
  else {go('Settings');$('screen').querySelector('.theme-choices button')?.focus();}
 }
 if(btn.id==='backPreferences')go(preferencesReturn);
 if(btn.dataset.notificationFilter){notificationFilter=btn.dataset.notificationFilter;render();$('screen').querySelector('[data-notification-filter][aria-pressed=true]')?.focus();}
 if(btn.id==='confirmSpokenReminder')confirmSpokenReminder();
 if(btn.id==='editSpokenReminder'&&pendingConfirmation){const d=pendingConfirmation;pendingConfirmation=null;taskForm(d);}
 if(btn.id==='undoVoiceBatch'){const error=send('undoVoiceBatch',{lease:voiceContextLease});if(error){bubble(error);return;}btn.closest('.voice-batch-summary')?.remove();pull();render();bubble(rcopy('Reminders removed.','रिमाइंडर हटा दिए।'));return;}
 if(btn.id==='undoSpoken'){const error=send('undoAssistant',{lease:voiceContextLease});if(error){bubble(error);return;}plannerRevision++;$('chat').querySelector('.assistant-result.is-latest')?.remove();pull();render();bubble(tCopy('Reminder removed.'));}
 if(btn.id==='nextSpoken')closeSheet();
 if(btn.id==='reviewPersonalSync'){RemindNative.reviewPersonalSync?.(db.actionBinding);return;}
 if(btn.id==='profileRecoverReminders'){if(authState().signedIn&&db.personalArchiveAvailable)RemindNative.reviewPersonalArchive?.(db.actionBinding);return;}
 if(btn.id==='editProfile'){openSheet(editProfile);return;}
 if(['profileName','profileCountry'].includes(btn.dataset.profileField)){openSheet(()=>{editProfile();$(btn.dataset.profileField)?.focus({preventScroll:true});});return;}
 if(btn.id==='backNotifications')go(notificationReturn);
 if(btn.id==='readAllAlerts')markNotifications(notificationRows());
 if(btn.dataset.notificationOpen){const t=tasks.find(x=>String(x.id)===btn.dataset.notificationOpen);if(t){markNotifications([t]);openSheet(()=>taskForm(t));}}
 if(btn.dataset.day)showDay(btn.dataset.day);
 if(btn.dataset.weekStep){shiftWeek(Number(btn.dataset.weekStep));$('screen').querySelector('[data-week-step="'+btn.dataset.weekStep+'"]')?.focus();}
 if(btn.id==='weekToday'){weekOffset=0;planDay=days(0);render();$('weekToday')?.focus();}
 if(btn.dataset.addDate)openSheet(()=>taskForm({date:btn.dataset.addDate}));

 if(btn.dataset.planDay){planDay=btn.dataset.planDay;render();$('screen').querySelector('.weekstrip [aria-pressed=true]')?.focus({preventScroll:true});}
 if(btn.dataset.swipe)finishCard(btn.dataset.swipe);
 if(btn.id==='undoCard')undoCard();
 if(btn.id==='reviewSkipped'&&deck){const d=deck.day;closeSheet();showDay(d);}
 if(btn.dataset.eventFilter){eventFilter=btn.dataset.eventFilter;render();$('screen').querySelector('[aria-pressed=true]')?.focus();}
 if(btn.id==='addEvent')openSheet(()=>eventForm());
 if(btn.dataset.eventIndex!==undefined){const i=Number(btn.dataset.eventIndex);if(events[i])openSheet(()=>eventForm(events[i],i));}
 if(btn.id==='saveCloseDeck'){closeSheet();}

 if(btn.id==='addBtn'){if($('sheet').dataset.screen==='speak')closeSheet();else openSheet(()=>assistant(true));}
 if(btn.dataset.setupLocale){finishLocaleSetup(btn.dataset.setupLocale);return;}
 if(btn.dataset.authEntry){beginEmailAccount(btn.dataset.authEntry);return;}
 if(btn.id==='introAccountBack'||btn.id==='introAccountBackSecondary'){introAccount=false;paintIntro();return;}
 if(btn.id==='openAuthEmail'){
  if(authPending)return;
  authEntryChoice=false;authVerify=false;authFeedback='';paintEmailAccount();return;
 }
 if(btn.id==='accountPasswordToggle'){
  const field=$('accountPassword'), reveal=field.type==='password';
  field.type=reveal?'text':'password';btn.textContent=reveal?btn.dataset.hide:btn.dataset.show;return;
 }
 if(btn.id==='authFlowBack'){
  if(authPending)return;
  if(authState().signedIn||authState().reauthRequired||authEntryChoice){closeSheet();return;}
  authEmail=($('accountEmail')||$('otpEmail'))?.value.trim()||authEmail;
  authFeedback='';accountFeedbackChannel='email';
  if(authVerify||authMode!=='signin'){authVerify=false;authMode='signin';paintEmailAccount();return;}
  if(authState().googleEnabled||isPreview){authEntryChoice=true;paintEmailAccount();return;}
  closeSheet();return;
 }
 if(btn.id==='continueGoogle'){
  const status=$('accountGoogleFeedback')||$('accountFeedback');
  if(!status)return;
  accountFeedbackChannel='google';
  if(!authState().googleEnabled||typeof RemindNative.googleAccount!=='function'){
   status.hidden=false;status.textContent=authLabel('Google sign-in will be available once OAuth is configured.','OAuth सेटअप होने के बाद Google साइन-इन उपलब्ध होगा।');return;
  }
  if(authPending)return;
  authPending=true;btn.disabled=true;if($('openAuthEmail'))$('openAuthEmail').disabled=true;
  status.hidden=false;status.textContent=tCopy('Please wait…');try{RemindNative.googleAccount();}catch{window.accountResult('Google sign-in unavailable. Use email or try again.');}return;
 }
 if(btn.id==='authOtherMethod'){if(authPending)return;authVerify=false;authEntryChoice=true;authFeedback='';accountFeedbackChannel='email';paintEmailAccount();return;}
 if(btn.id==='otpOpen'){if(authPending||!signupOtpEnabled())return;authEmail=$('accountEmail').value.trim();authVerify=true;authFeedback='';paintEmailAccount();return;}
 if(btn.id==='otpBack'){if(authPending)return;authEmail=$('otpEmail').value.trim();authVerify=false;authFeedback='';paintEmailAccount();return;}
 if(btn.id==='otpResend'){
  if(authPending||!signupOtpEnabled()||!$('otpEmail').reportValidity())return;
  if(Date.now()<otpResendAfter){
   $('accountFeedback').textContent=authLabel('Please wait a minute before requesting another code.','दूसरा कोड मँगाने से पहले एक मिनट रुकें।');return;
  }
  authEmail=$('otpEmail').value.trim();otpResendAfter=Date.now()+60_000;submitSignupCode('resend','');return;
 }
 if(btn.dataset.authTab){if(authPending)return;authVerify=false;authEmail=$('accountEmail')?.value.trim()||authEmail;authMode=btn.dataset.authTab==='signup'?'signup':'signin';authFeedback='';paintEmailAccount();return;}
 if(btn.id==='accountForgot'){if(authPending)return;authVerify=false;authEmail=$('accountEmail')?.value.trim()||authEmail;authMode='forgot';authFeedback='';paintEmailAccount();return;}
 if(btn.id==='accountSwitch'){if(authPending)return;authVerify=false;authEmail=$('accountEmail')?.value.trim()||authEmail;authMode=authMode==='signin'?'signup':'signin';authFeedback='';paintEmailAccount();return;}
 if(btn.id==='accountEnd'){
  if(authPending)return;
  if(typeof RemindNative.emailAccount!=='function'){window.accountResult('Sign out is unavailable in this build.');return;}
  const binding=btn.dataset.authBinding;
  if(!binding||binding!==authState().accountActionBinding){window.accountResult('Account changed. Open account settings again.');return;}
  authPending=true;btn.disabled=true;if($('accountDelete'))$('accountDelete').disabled=true;if($('accountDeletionStatus'))$('accountDeletionStatus').disabled=true;
  try{RemindNative.emailAccount('logout','',binding);}catch{window.accountResult('Sign out failed. Try again.');}return;
 }
 if(btn.id==='accountDeletionStatus'){
  if(authPending)return;
  if(typeof RemindNative.checkDeletionStatus!=='function'){window.accountResult('Deletion status is unavailable in this build.');return;}
  const binding=btn.dataset.authBinding;
  if(!binding||binding!==authState().accountActionBinding||!authState().signedIn){window.accountResult('Account changed. Open account settings again.');return;}
  authPending=true;btn.disabled=true;if($('accountEnd'))$('accountEnd').disabled=true;if($('accountDelete'))$('accountDelete').disabled=true;
  try{RemindNative.checkDeletionStatus(binding);}catch{window.accountResult('Deletion status unavailable. Last known receipt is preserved.');}return;
 }
 if(btn.id==='accountDelete'){
  if(authPending)return;
  if(typeof RemindNative.deleteAccount!=='function'){window.accountResult('Account deletion is unavailable in this build.');return;}
  const binding=btn.dataset.authBinding;
  if(!binding||binding!==authState().accountActionBinding){window.accountResult('Account changed. Open account settings again.');return;}
  authPending=true;btn.disabled=true;if($('accountEnd'))$('accountEnd').disabled=true;if($('accountDeletionStatus'))$('accountDeletionStatus').disabled=true;
  try{RemindNative.deleteAccount(binding);}catch{window.accountResult('Deletion status unknown. Try again later.');}return;
 }
 if(btn.id==='quickAddBtn'){openSheet();return;}
 if(btn.id==='manualBtn'||btn.id==='firstReminder')openSheet(()=>taskForm({}));
 if(btn.id==='importantBtn'){filter='High';go('Tasks');}
 if(btn.dataset.doneTask){if(change('done',{id:btn.dataset.doneTask})){lastDone=btn.dataset.doneTask;notice='Marked done.';render();}}
 if(btn.id==='undoDirect'&&lastDone){const id=lastDone;if(change('undoDone',{id})){lastDone='';notice='Reminder restored.';render();}}
 if(btn.id==='resetPreview'&&isPreview){RemindNative.reset();pull();render();}
 if(btn.id==='briefBtn'){const owner=voiceOwnerKey(),lease=voiceLeaseKey();if(owner===null||lease===null||!pull()||owner!==voiceOwnerKey()||lease!==voiceLeaseKey()||!briefingOwnerVerified(owner)){stopVoice();if($('briefStatus'))$('briefStatus').textContent=rcopy('Account reminders are not verified.','खाते के रिमाइंडर सत्यापित नहीं हैं।');return;}const brief=briefingSpeech(briefingModel(days(0),tasks,events));if(!isPreview&&typeof RemindNative.speakBriefing!=='function'){if($('briefStatus'))$('briefStatus').textContent=rcopy('Briefing playback is unavailable.','आज की जानकारी सुनना उपलब्ध नहीं है।');return;}if($('briefStatus'))$('briefStatus').textContent=tCopy('Playback requested.');if($('briefStop'))$('briefStop').hidden=false;if(isPreview)speak(brief);else RemindNative.speakBriefing(brief,db.settings.language,owner,lease);}
 if(btn.id==='voicePlay')speak(sample[db.settings.language]||sample['en-IN']);
 if(btn.id==='voiceStop')stopVoice();
 if(btn.id==='voiceReset')setSetting('rate',0.95);
 if(btn.id==='themeToggle'){setSetting('theme',dark?'light':'dark');return;}
 if(btn.id==='openTodoTool'){if(!authState().signedIn){beginEmailAccount('signin');return;}openSheet(openTodoTool);return;}
 if(btn.id==='openCalcTool'){if(!authState().signedIn){beginEmailAccount('signin');return;}openSheet(openCalculatorTool);return;}
 if(btn.id==='openExpenseTool'){if(!authState().signedIn){beginEmailAccount('signin');return;}openSheet(()=>openExpenseTool());return;}
 if(btn.hasAttribute('data-open-tools')){if(!authState().signedIn){beginEmailAccount('signin');return;}openSheet(openToolsHub);return;}
 if(btn.dataset.theme){setSetting('theme',btn.dataset.theme);$('screen').querySelector('.theme-choices [aria-pressed=true]')?.focus();}
 if(btn.dataset.native){(isPreview?RemindNative.open(btn.dataset.native,btn.dataset.nativeArg||''):RemindNative.openBound(btn.dataset.native,btn.dataset.nativeArg||'',db.actionBinding));if(btn.dataset.native==='batch')closeSheet();}
 if(btn.dataset.editTask){const t=tasks.find(x=>x.id===btn.dataset.editTask);if(t)openSheet(()=>taskForm(t.done?{...t,date:days(0),time:''}:t));}
 if(btn.dataset.deleteItem){
  const event=$('eventForm')!==null;
  if(confirm(tCopy(event?'Delete this event?':'Delete this reminder?'))){
   const error=send('delete',{id:btn.dataset.deleteItem});
   if(error){const msg=$(event?'eventPreview':'validation');if(msg)msg.textContent=tCopy(error);}
   else{pull();closeSheet();notice='Deleted.';render();}
  }
 }
 if(btn.dataset.action==='listen')listen($('orbStage')?.dataset.phase==='language'?voiceAttempt:undefined);
 if(btn.dataset.action==='finish-listen')finishListening();
 if(btn.dataset.action==='example')command(btn.dataset.text);
 if(btn.dataset.action==='toggle-checklist'){if(change('toggleChecklist',{checklist:btn.dataset.list,index:Number(btn.dataset.index)}))render();}
 if(btn.dataset.action==='delete-checklist'&&confirm(tCopy('Delete this checklist?'))){if(change('deleteChecklist',{checklist:btn.dataset.list}))render();}
 if(btn.dataset.action==='remind-step'){const row=(db.checklists||[]).find(x=>x.id===btn.dataset.list)?.steps[Number(btn.dataset.index)];if(row)openSheet(()=>taskForm({title:row.text}));}
 if(btn.dataset.filter){filter=btn.dataset.filter;render();$('screen').querySelector('[data-filter][aria-pressed=true]')?.focus();}
 if(btn.hasAttribute('data-close'))closeSheet();
 const m=btn.dataset.mode;
 if(m==='smart')assistant(true);if(m==='manual')taskForm({});if(m==='event')eventForm();if(m==='batch')manualBatch();if(m==='back')sheetStart();
});
$('phone').addEventListener('change',e=>{
 const el=e.target;
 if(el.id==='onlineReminderHelp'){setSetting('onlineReminderHelp',el.checked);return;}
 if(el.id==='soundEffects'){setSetting('soundEffects',el.checked,false);return;}
 if(introStep&&introDraft){
  if(el.id==='introCountry'){introDraft.profileCountry=validCountry(el.value)?el.value:'';return;}
  if(el.id==='introMic'){
   introDraft.inputAuto=el.value==='auto';
   if(el.value!=='auto'&&locOptions.some(([tag])=>tag===el.value))introDraft.input=el.value;
   return;
  }
  if(el.id==='introReply'){
   if(locOptions.some(([tag])=>tag===el.value))introDraft.language=el.value;
   return;
  }
 }
 if(el.id==='uiLocale'){setSetting('uiLocale',el.value);return;}
 if(el.id==='voiceInput'){setMicChoice(el.value,true);return;}
 const keys={voiceLang:'language',voiceChoice:'voiceName'};
 if(keys[el.id])setSetting(keys[el.id],el.value,el.id==='voiceLang');
 if(el.id==='voiceReplies')setSetting('voice',el.checked,false);
 if(el.id==='voiceRate')setSetting('rate',Number(el.value),false);
 if(el.id==='liveReminderAudio'){setSetting('liveReminderAudio',el.checked,false);return;}
 if(el.id==='voiceStyle'&&['Auto','Male','Female'].includes(el.value))setSetting('style',el.value,false);
});
$('phone').addEventListener('input',e=>{if(introStep===3&&e.target.form?.id==='introReminderForm')introReminder={...introReminder,...Object.fromEntries(new FormData(e.target.form))};if(e.target.id==='voiceRate'){ $('voiceRateValue').textContent=Number(e.target.value).toFixed(2)+'×';e.target.style.setProperty('--rate-fill',voiceSpeedFill(e.target.value));}});
$('sheet').addEventListener('click',e=>{if(e.target===$('sheet'))closeSheet()});
document.addEventListener('keydown',e=>{
 if($('sheet').hidden)return;
 if(e.key==='Escape'){closeSheet();return;}
 if(deck && e.target.id==='swipeCard'&&['ArrowLeft','ArrowRight'].includes(e.key)){e.preventDefault();finishCard((e.key==='ArrowRight')!==isRtl()?'done':'skip');return;}
 if(e.key==='Tab'&&$('panel').getAttribute('aria-modal')==='true'){const items=[...$('panel').querySelectorAll('button,input,select,textarea,summary,[tabindex="0"]')].filter(el=>!el.disabled&&el.tabIndex>=0&&el.getClientRects().length&&!el.closest('[hidden],[inert]')&&getComputedStyle(el).visibility==='visible');const first=items[0],last=items[items.length-1];if(!first)return;
 if(e.shiftKey&&document.activeElement===first){e.preventDefault();last.focus()}else if(!e.shiftKey&&document.activeElement===last){e.preventDefault();first.focus()}}
});
function submitSignupCode(action,code){
 if(authPending)return;
 authPending=true;
 for(const b of $('signupCodeForm').querySelectorAll('button'))b.disabled=true;
 $('otpResend').disabled=true;
 $('otpBack').disabled=true;
 $('accountFeedback').textContent=authLabel('Please wait…','एक पल…');
 try{RemindNative.signupCode(action,authEmail,code);}catch{window.accountResult('Could not connect. Check your internet and try again.');}
}
$('panel').addEventListener('submit',e=>{
 if(e.target.id==='signupCodeForm'){
  e.preventDefault();if(authPending||!signupOtpEnabled())return;
  authEmail=$('otpEmail').value.trim();
  const field=$('otpCode'), code=field.value.trim();
  if(!/^[0-9]{6}$/.test(code))return;
  field.value='';submitSignupCode('verify',code);return;
 }

 if(e.target.id==='introReminderForm'){e.preventDefault();commitIntroReminder(e.target);return;}
 if(e.target.id==='eventForm'){e.preventDefault();commitEvent(e.target);}
 if(e.target.id==='reviewForm'){e.preventDefault();commitTask(e.target);}
 if(e.target.id==='emailAccountForm'){
  accountFeedbackChannel='email';e.preventDefault();if(authPending||isPreview)return;
  if(!e.target.reportValidity())return;
  authEmail=$('accountEmail').value.trim();
  if(authMode==='forgot'){
   authPending=true;e.target.querySelector('button[type=submit]').disabled=true;
   if($('accountSwitch'))$('accountSwitch').disabled=true;
   $('accountFeedback').textContent=tCopy('Please wait…');
   try{if(typeof RemindNative.forgotPassword!=='function')throw new Error();RemindNative.forgotPassword(authEmail);}
   catch{window.accountResult('Password recovery unavailable. Update the app or try again.');}
   return;
  }
  const field=$('accountPassword'),password=field.value;
  field.value='';authPending=true;e.target.querySelector('button[type=submit]').disabled=true;
  if($('accountSwitch'))$('accountSwitch').disabled=true;
  if($('continueGoogle'))$('continueGoogle').disabled=true;
  $('accountFeedback').textContent=tCopy('Please wait…');
  try{RemindNative.emailAccount(authMode,authEmail,password);}catch{window.accountResult('Could not connect. Check your internet and try again.');}return;
 }
 if(e.target.id==='manageAccountForm'){
  e.preventDefault();if(authPending||!authState().signedIn)return;
  const data=Object.fromEntries(new FormData(e.target));
  data.name=String(data.name||'').replace(/[\x00-\x1f\x7f]/g,'').trim();
  data.phone=String(data.phone||'').trim();
  if(data.phone&&(!/^\+?[0-9 ()-]{6,29}$/.test(data.phone)||data.phone.replace(/\D/g,'').length<6||data.phone.replace(/\D/g,'').length>15)){
   $('accountFeedback').textContent=rcopy('Enter a valid phone number, or leave it blank.','सही फ़ोन नंबर दर्ज करें या खाली छोड़ें।');return;
  }
  const error=send('profileDetails',data);
  if(error){$('accountFeedback').textContent=tCopy(error);return;}
  const savedMsg=rcopy('Details saved.','जानकारी सेव हो गई।');
  authFeedback=savedMsg;notify(savedMsg);pull();render();paintEmailAccount();return;
 }
 if(e.target.id==='profileForm'){
  e.preventDefault();if(authPending||authState().reauthRequired)return;
  const data=Object.fromEntries(new FormData(e.target));
  data.name=String(data.name||'').replace(/[\x00-\x1f\x7f]/g,'').trim();
  data.phone=String(data.phone||'').trim();
  if(data.phone&&(!/^\+?[0-9 ()-]{6,29}$/.test(data.phone)||data.phone.replace(/\D/g,'').length<6||data.phone.replace(/\D/g,'').length>15)){
   $('profileFeedback').textContent=rcopy('Enter a valid phone number, or leave it blank.','सही फ़ोन नंबर दर्ज करें या खाली छोड़ें।');return;
  }
  const error=send('profileDetails',data);
  if(error){$('profileFeedback').textContent=tCopy(error);return;}
  pull();render();closeSheet();$('editProfile')?.focus({preventScroll:true});
 }
});
function openNotificationTarget(){
 if($('localeWelcome')&&!$('sheet').hidden)return false;
 const id=RemindNative.takeAlertTarget?.();
 if(!id)return false;
 const task=tasks.find(x=>String(x.id)===id),index=events.findIndex(x=>String(x.id)===id);
 if(!task&&index<0)return false;
 launchTourHandled=true;
 if(introStep)finishIntro(introSaved);
 if(!$('sheet').hidden)closeSheet();
 if(task){
   if(['notified','missed'].includes(task.status))markNotifications([task],false);
   go('Tasks');openSheet(()=>taskForm(task));
 }else{
   go('Events');openSheet(()=>eventForm(events[index],index));
 }
 return true;
}
let ws08RenderedOwner='';
window.pingmeeResetPersonalView=()=>{
 try{endSpokenSession();stopVoice();}catch{}
 clearPrivateVoiceComposer();
 assistantDraft=null;regionalDraft=null;pendingPeriod=null;pendingConfirmation=null;voicePendingBatch=null;saveFeedbackAlert=null;plannerRevision++;
 deck=null;gesture=null;swipeBusy=false;
 try{if(!$('sheet').hidden&&!introStep){$('sheet').hidden=true;delete $('sheet').dataset.screen;delete $('panel').dataset.view;$('panel').replaceChildren();for(const id of ['nav','screen','topTools','brandHome'])$(id).inert=false;}}catch{}
};
function clearPrivateVoiceComposer(){
 ws07ShowTranscript('');
 const command=$('commandInput');if(command)command.value='';
 $('chat')?.replaceChildren();
}
window.refreshNative=()=>{
 const owner=JSON.stringify([utilityOwner(),utilitySessionLease()]);
 if(ws08RenderedOwner&&owner!==ws08RenderedOwner){
  resetUtilityFocus();
  calcExpr='0';calcResult='';fxLeft='100';fxRight='';
  clearPrivateVoiceComposer();
  if(!$('sheet').hidden&&['wsHabitForm','wsLocaleForm','wsTLRows','wsRescheduleRows','focusClock','featureExpenseForm','featureNoteForm','featureTodoForm','fxLeft','utilityHabitsView','hubOpenNotes'].some(id=>$(id)))closeSheet();
 }
 ws08RenderedOwner=owner;
 const before=todayKey,alerts=db.notifications,exact=db.exact;
 if(pull()&&before!==todayKey&&planDay===before&&weekOffset===0)planDay=todayKey;
 render();
 if(openNotificationTarget())return;
 if(introStep){if(introStep===4&&(alerts!==db.notifications||exact!==db.exact))paintIntro(false);return;}
 if(!refWelcome()&&isPreview&&!previewStartupTour)languageSetup();
};
setInterval(()=>{if(days(0)!==todayKey&&!document.hidden)window.refreshNative();},60_000);
window.remindBack=()=>{if(!$('sheet').hidden)closeSheet();else if(page==='Voice'||page==='Language')go(preferencesReturn);else if(page==='Notifications')go(notificationReturn);else if(page==='Profile')go(profileReturn);else if(page!=='Home')go('Home');else RemindNative.open('exit','');};

if(isPreview){
 const storageKey='pingmee-v01345-preview';let d,undo={},last='';
 function seed(){let sample=[['Team meeting','10:00','high','Work'],['Finish project report','13:00','high','Work'],['Buy groceries','17:00','medium','Personal'],['Evening workout','19:00','low','Health']].map(([title,time,priority,category],i)=>({id:'demo-'+i,title,date:days(0),time,priority,category,repeat:'none',status:'pending',done:false}));sample.push({id:'demo-5',title:'Doctor appointment',date:days(1),time:'10:00',priority:'high',category:'Health',repeat:'none',status:'pending',done:false});return {tasks:sample,events:[{id:'ev-1',title:"Rahul’s birthday",date:days(3),time:'09:00',type:'Birthday',repeat:'yearly',advanceDays:1},{id:'ev-2',title:'Family anniversary',date:days(12),time:'09:00',type:'Anniversary',repeat:'yearly',advanceDays:3}],checklists:[],settings:{...config,language:'en-IN',input:'en-IN'},notifications:true,exact:true};}
 function persist(){try{localStorage.setItem(storageKey,JSON.stringify(d))}catch{}}
 try{d=JSON.parse(localStorage.getItem(storageKey))||seed()}catch{d=seed()}
 function uid(){return 'p-'+Date.now()+'-'+Math.random().toString(36).slice(2,7)}
 const samplePeople=[{id:'preview-person',display_name:'Riya Sharma',can_assign_to_me:true,i_can_assign:true}];
 const sampleShared=[{id:'preview-family-reminder',task_key:'preview-family-reminder',title:'Pick up groceries',notes:'Milk and fruit',kind:'reminder',direction:'received',due_at:new Date(Date.now()+86400000).toISOString(),time_zone:Intl.DateTimeFormat().resolvedOptions().timeZone||'UTC',status:'active',delivery:'scheduled',revision:1}];
 const previewGroup={id:'sample-family',label:'Sharma family',owner:true};
 const previewFamily=(tag,action)=>queueMicrotask(()=>familyResult(tag,{data:({list_groups:[previewGroup],list_tasks:sampleShared,members:samplePeople,task_info:{set_by:'Riya Sharma'},invite:{token:'Preview only'}})[action]??{ok:true}},null));
 let previewVoiceBatch=[];
 window.RemindNative={state:()=>JSON.stringify(d),accountInfo:()=>JSON.stringify({configured:true,signedIn:false,googleEnabled:false}),familyConfigured:()=>true,familyCall:previewFamily,liveEnabled:()=>true,liveStop:()=>{},liveStart:kind=>queueMicrotask(()=>{nativeLiveEvent("listening","","Preview · no microphone");nativeLiveEvent("text","input",kind==="interpret"?"कल शाम मम्मी को फ़ोन करना है।":"Remind me to call Mum tomorrow.");nativeLiveEvent("text","output",kind==="interpret"?"Call Mum tomorrow evening.":"What time should I remind you?");}),reset:()=>{d=seed();undo={};last='';persist()},screen:()=>{},voices:locale=>setTimeout(()=>window.nativeVoiceList(locale,[]),0),speak:()=>{},open:(action,locale)=>{if(action==='speech-stop'&&'speechSynthesis'in window)speechSynthesis.cancel();if(action==='voice')window.plannerVoiceStatus('Browser preview: type a command below. Native mic works in the Android app.');if(action==='batch'){setTimeout(()=>openSheet(()=>assistant('Plan my week')),0)}if(action==='export'){let a=document.createElement('a');a.href='data:application/json;charset=utf-8,'+encodeURIComponent(JSON.stringify(d,null,2));a.download='remindai-preview.json';a.click()}},write:(action,input)=>{try{let v=JSON.parse(input),all=[...d.tasks,...d.events],t=all.find(x=>x.id===v.id);if(action==='settings')d.settings=v;else if(action==='profileDetails')d.profileDetails={name:v.name,phone:v.phone,country:v.country};else if(action==='save'){if(!v.title?.trim()||!v.date||!v.time)return 'Choose a name, date and time.';if(!v.event&&new Date(v.date+'T'+v.time)<=new Date())return 'Choose a future date and time.';let arr=v.event?d.events:d.tasks,item={...v,id:v.id||uid(),done:false,status:'pending'};delete item.event;let at=arr.findIndex(x=>x.id===item.id);if(at>=0)arr[at]=item;else arr.push(item);if(v.assistant)last=item.id;}else if(action==='saveManualBatch'||action==='saveVoiceBatch'){const rows=v.rows;const error=manualBatchValidation(rows,d.tasks);if(error)return error;if(action==='saveVoiceBatch'&&(rows.length>6||v.owner!==voiceOwnerKey()))return 'Check account and batch.';const items=rows.map(r=>({...r,id:uid(),done:false,status:'pending',priority:action==='saveVoiceBatch'?r.priority:'medium',category:r.category||'Personal',repeat:action==='saveVoiceBatch'?r.repeat:'none'}));d.tasks.push(...items);if(action==='saveVoiceBatch')previewVoiceBatch=items.map(x=>x.id);d.lastSavedAlerts=[];}else if(action==='undoVoiceBatch'){if(!previewVoiceBatch.length)return 'Nothing to undo.';d.tasks=d.tasks.filter(x=>!previewVoiceBatch.includes(x.id));previewVoiceBatch=[];}else if(action==='delete'){d.tasks=d.tasks.filter(x=>x.id!==v.id);d.events=d.events.filter(x=>x.id!==v.id)}else if(action==='done'){if(!t)return 'Task not found.';undo[t.id]={...t};t.done=true;t.status='done'}else if(action==='undoDone'){if(!t||!undo[t.id])return 'Nothing to undo.';Object.assign(t,undo[t.id]);delete undo[t.id]}else if(action==='undoAssistant'){d.tasks=d.tasks.filter(x=>x.id!==last);last=''}else if(action==='saveChecklist'){d.checklists.push({id:uid(),title:v.title,steps:v.steps.map(text=>({text,done:false}))})}else if(action==='toggleChecklist'){let step=d.checklists.find(x=>x.id===v.checklist)?.steps[v.index];if(step)step.done=!step.done}else if(action==='deleteChecklist')d.checklists=d.checklists.filter(x=>x.id!==v.checklist);else return 'Not available in browser preview.';persist();return ''}catch{return 'Could not save this preview change.'}},plan:phrase=>{let q=phrase.toLowerCase(),m=q.match(/(\d{1,2})(?::(\d{2}))?\s*(am|pm)?\s*(?:baje)?/),date=/tomorrow|kal|कल/.test(q)?days(1):days(0);if(/today.*tasks|today.*plan|aaj.*task|आज.*काम/.test(q))return JSON.stringify({kind:'today'});if(/week.*tasks|tasks.*week/.test(q))return JSON.stringify({kind:'week'});if(/plan|revision/.test(q)&&!/remind|yaad/.test(q))return JSON.stringify({kind:'plan',title:phrase,question:'Preview checklist; review before saving.',steps:['Define the goal','Break work into smaller tasks','Choose a time for each task','Review your progress']});if(m){let h=+m[1],min=m[2]||'00',amp=m[3]||(/shaam|evening|raat/.test(q)?'pm':/subah|morning/.test(q)?'am':'');let title=phrase.replace(/remind me to|tomorrow|today|kal|aaj|subah|shaam|at|baje|yaad dilana|karna hai/gi,' ').replace(m[0],' ').replace(/\s+/g,' ').trim()||'New reminder';const ft=x=>String(x).padStart(2,'0')+':'+min;if(!amp&&h>=1&&h<=12)return JSON.stringify({kind:'clarify',title,date,question:'Morning or evening?',choices:[ft(h%12),ft(h%12+12)]});if(amp)h=h%12+(amp==='pm'?12:0);return JSON.stringify({kind:'manual',title,date,time:ft(h),question:'Review this reminder before saving.'})}return JSON.stringify({kind:'manual',title:phrase,date,question:'Choose the date and time.'})}};
}


window.refreshNative();
RemindNative.refreshTaskIcons?.();
document.addEventListener('visibilitychange',()=>{if(!document.hidden)RemindNative.refreshTaskIcons?.();});

