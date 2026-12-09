let introBinding=null,introVoiceStatus='';
const tourVoicePrefix={en:'',hi:''};
function tourNativeCopy(en,hi){const lang=introLanguage();return lang==='hi'?hi:tIn(en,lang);}
function paintIntro(focus=true){
 if(!introStep)return;
 const tt=tourNativeCopy,stage=introStep,lang=introLanguage(),d=introReminder||{},tourOrder=introSequence(),n=tourOrder.indexOf(stage)+1;
 if(stage===6){paintTourAccount(focus);return;}
 const btn=(action,label,primary=false)=>`<button type="button" class="tour-btn ${primary?'tour-primary':''}" data-intro="${action}">${esc(label)}</button>`;
 const back=btn('back',tt('Back','वापस')),skip=btn('skip',tt('Skip tour','टूर छोड़ें'));
 const mode=d.mode==='notification'?tt('Notification','नोटिफ़िकेशन'):tt('Alarm mode','अलार्म मोड');
 const highlights=[
  ['mic',tt('Voice reminders','बोलकर रिमाइंडर'),tt('Say the task and time','काम और समय बोलें')],
  ['plan',tt('Tasks & Planner','काम और प्लानर'),tt('See today and ahead','आज और आगे का प्लान')],
  ['events',tt('Birthdays & Events','जन्मदिन और इवेंट'),tt('Remember special dates','खास तारीखें याद रखें')],
  ['user',tt('Family reminders','परिवार के रिमाइंडर'),tt('Assign tasks to family','परिवार को काम दें')],
  ['tasks',tt('Notes & Checklists','नोट्स और चेकलिस्ट'),tt('Make lists and link tasks','लिस्ट बनाएँ, काम से जोड़ें')],
  ['bell',tt('Focus & Utilities','फ़ोकस और टूल्स'),tt('Timer, expenses & more','टाइमर, खर्चे और भी बहुत कुछ')]
 ];
 const features=`<div class="tour-features"><h3>${esc(tt('What’s inside','ऐप में क्या मिलेगा'))}</h3><ul>${highlights.map(([ic,label,detail])=>`<li><span class="tour-feature-icon" aria-hidden="true">${layoutIcon(ic)}</span><span><strong>${esc(label)}</strong><small>${esc(detail)}</small></span></li>`).join('')}</ul></div>`;
 const wave=`<span class="tour-wave" aria-hidden="true">${[7,12,20,13,8].map((h,i)=>`<i style="--h:${h}px;--i:${i}"></i>`).join('')}</span>`;
 const summary=`<article class="tour-box tour-ticket"><span class="tour-ticket-icon" aria-hidden="true">${layoutIcon('bell')}</span><small>${esc(tt('Your reminder','आपका रिमाइंडर'))}</small><strong dir="auto">${esc(d.title)}</strong><div class="tour-meta"><span class="tour-pill">${esc(d.date?dateLabel(d.date):'')}</span><span class="tour-pill">${esc(d.time?timeLabel(d.time):'')}</span><span class="tour-pill">${layoutIcon('bell')}${esc(mode)}</span></div></article>`;
 let title,kicker,copy='',content='',primary='',links='',lead='';
 if(stage===1){
  kicker=tt('Welcome','स्वागत');title=tt('Say it. We’ll remind you.','आप बोलें, हम याद दिलाएँगे।');
  copy=tt('From a quick reminder to your whole week, keep it in PingMee.','एक छोटे रिमाइंडर से पूरे हफ़्ते की प्लानिंग तक, सब PingMee में रखें।');
  content=features;primary=btn('next',tt('Start tour','टूर शुरू करें'),true);
  links=((authState().configured||isPreview)&&!authState().signedIn?`<button type="button" class="tour-btn" id="openEmailAccount" data-auth-entry="signin">${esc(tt('Sign in','लॉग इन करें'))}</button>`:'')+skip;
 }else if(stage===5){
  kicker=tt('Speak','बोलें');title=tt('One tap. Just say it.','एक टैप करें और बोलें।');
  copy=tt('PingMee turns what it hears into a reminder.','PingMee आपकी बात को रिमाइंडर में बदलती है।');
  const prefix=tourVoicePrefix[lang]||tourVoicePrefix.en;
  content=`<div class="tour-visual" aria-hidden="true"><div class="tour-orb" data-pulse="${introVoice}">${layoutIcon('mic')}</div></div><div class="tour-quote tour-capture">${wave}${prefix?`<small>${esc(prefix)}</small>`:''}<strong role="status">${esc(introVoiceStatus||tt('Ready to listen','सुनने के लिए तैयार'))}</strong></div>`;
  primary=btn('tour-mic',introVoice?tt('Finish speaking','बोलना पूरा करें'):tt('Start speaking','बोलना शुरू करें'),true)+`<div class="tour-links">${btn('tour-type',tt('Type instead','या लिखें'))}</div>`;
  links=back+skip;
 }else if(stage===3){
  kicker=tt('Review','जाँचें');title=tt('Your words, one clear reminder','आपकी बात से बना रिमाइंडर');
  copy=tt('Check the task, date and time before saving.','सेव करने से पहले काम, तारीख और समय जाँचें।');
  content=`<form class="tour-box tour-editor" id="introReminderForm">
  <label>${esc(tt('Task','काम'))}<input id="introTask" name="title" value="${esc(d.title)}" maxlength="100" dir="auto" required></label>
  <label>${esc(tt('Date','तारीख'))}<input name="date" type="date" min="${days(0)}" value="${esc(d.date)}" required></label>
  <label>${esc(tt('Time','समय'))}<input name="time" type="time" value="${esc(d.time)}" required></label>
  <label>${esc(tt('Alert','अलर्ट'))}<select name="mode"><option value="alarm" ${d.mode==='alarm'?'selected':''}>${esc(tt('Alarm mode','अलार्म मोड'))}</option><option value="notification" ${d.mode==='notification'?'selected':''}>${esc(tt('Notification','नोटिफ़िकेशन'))}</option></select></label>
  </form>`;
  primary=`<button type="submit" form="introReminderForm" class="tour-btn tour-primary">${esc(tt('Save reminder','रिमाइंडर सेव करें'))}</button>`;links=back+skip;
 }else{
  kicker=tt('Ready','तैयार');title=tt('Ready for your day','अपने दिन के लिए तैयार');
  lead=`<div class="tour-check" aria-hidden="true">${layoutIcon('check')}</div>`;content=summary;
  const task=tasks.find(t=>String(t.id)===String(d.id)), state=alertMessage(task?.alarmSchedule||savedAlert()?.status);
  copy=state||tt('Your reminder is saved.','आपका रिमाइंडर सेव है।');
  if(!db.notifications||!db.exact&&d.mode!=='notification'){
   const permission=db.notifications?'alarms':'notifications';
   const label=permission==='alarms'?tt('Enable on-time alerts','समय पर अलर्ट चालू करें'):tt('Allow alerts','अलर्ट की अनुमति दें');
   primary=`<button type="button" data-native="${permission}" class="tour-btn tour-primary">${esc(label)}</button>`;
   links=btn('finish',tt('Go to Home','होम पर जाएँ'));
  }else primary=btn('finish',tt('Go to Home','होम पर जाएँ'),true);
 }
 const panel=$('panel');$('sheet').dataset.screen='intro';panel.dataset.view='intro';panel.setAttribute('aria-modal','true');panel.setAttribute('aria-labelledby','introHeading');panel.removeAttribute('aria-label');
 panel.innerHTML=`<section class="tour-review" data-step="${n}" lang="${esc(lang)}" dir="${lang==='ar'?'rtl':'ltr'}"><header class="tour-head"><div class="tour-brand">${artImage('logo','intro-mark')}<strong>Ping<span>Mee</span></strong></div><span class="tour-count">${n} / 4</span><div class="tour-progress" role="progressbar" aria-label="${esc(tt('App Tour','ऐप टूर'))}" aria-valuemin="1" aria-valuemax="4" aria-valuenow="${n}">${tourOrder.map((_,i)=>`<i class="${i<n?'done':''}"></i>`).join('')}</div></header><main class="tour-body">${lead}<p class="tour-kicker">${esc(kicker)}</p><h2 id="introHeading" tabindex="-1">${esc(title)}</h2><p class="tour-copy">${esc(copy)}</p>${content}<p id="introError" role="status"></p></main><footer class="tour-footer">${primary}<div class="tour-links">${links}</div></footer></section>`;
 if(focus)$('introHeading').focus({preventScroll:true});
}
function paintTourAccount(focus){
 const lang=introLanguage(),panel=$('panel'),stage=6;
 const button=(action,label,strong=false)=>`<button type="button" class="btn ${strong?'art-primary':'journey-link'}" data-intro="${action}">${esc(label)}</button>`;
 let title='',contents='',footer='',lead='';
 if(stage===6){
  title=accountTitle(lang);
  lead=`<div class="account-screen-brand">${artImage('logo','intro-mark')}<strong>PingMee</strong></div>`;
  if(authState().signedIn){
   contents=`<p class="intro-desc" dir="auto">${esc(authState().email||'')}</p>`;
  }else{
   introAccount=true;contents=emailAccountContent(lang);
  }
  footer=authState().signedIn?button('next',introText(12),true):'';

 }
 $('sheet').dataset.screen='intro';panel.dataset.view='intro';panel.setAttribute('aria-modal','true');panel.setAttribute('aria-labelledby','introHeading');panel.removeAttribute('aria-label');
 panel.innerHTML=`<div class="intro-screen journey-v2" data-stage="${stage}" dir="${lang==='ar'?'rtl':'ltr'}" lang="${esc(lang)}">
 <header class="intro-bar">${stage!==1&&stage!==4?`<button type="button" class="profile-back" data-intro="back" aria-label="${esc(introText(13))}">${layoutIcon(isRtl()?'next':'back')}</button>`:''}${stage===6?'':`<div class="intro-brand">${artImage('logo','intro-mark')}<strong>Ping<span>Mee</span></strong></div>`}</header>
 <main class="intro-main">${lead}<div class="intro-heading-row"><div><h2 id="introHeading" tabindex="-1">${esc(title)}</h2></div></div>${contents}<p id="introError" class="message" role="status"></p></main>
 <footer class="intro-actions">${footer}</footer></div>`;
 if(focus)$('introHeading').focus({preventScroll:true});
}
function startIntro(replay=false){
 if(introStep)return;
 launchTourHandled=true;
 introReturning=!replay&&(db.settings.welcomeSeen||(!isPreview&&(tasks.length>0||events.length>0||(db.checklists||[]).length>0)));
 introDraft={uiLocale:db.settings.uiLocale||'auto',input:db.settings.input||'en-IN',inputAuto:db.settings.inputAuto!==false,language:db.settings.language||'en-IN'};
 introDraft.profileCountry=validCountry(db.settings.profileCountry)?db.settings.profileCountry:'';
 introAccountPassed=authState().signedIn===true;authEntryChoice=true;authMode='signin';authPending=false;authEmail='';authFeedback='';
 introDirectAccount=false;introReturn=page;introStep=1;introSaved=false;introBinding=db.actionBinding;introReminder={title:'',date:'',time:'',mode:'alarm'};introVoiceStatus='';stopVoice();
 openSheet(()=>paintIntro());
}
function finishIntro(apply){
 const old=db.settings, next={...old,...(apply?introDraft:{}),welcomeSeen:true,setupLanguageSeen:true};
 if(next.language!==old.language)next.voiceName='';
 const error=send('settings',next);
 if(error){$('introError').textContent=tCopy(error);return;}
 const saved=introSaved;endIntroMic();introBinding=null;introAccount=false;introStep=0;introDraft=null;introReminder=null;introSaved=false;stopVoice();
 $('panel').removeAttribute('aria-labelledby');$('panel').setAttribute('aria-label','PingMee');
 closeSheet();$('panel').replaceChildren();pull();go(saved?'Home':introReturn);
 openNotificationTarget();
}
function endIntroMic(){if(introVoice){introVoice=false;RemindNative.open('voice-stop','');}}
function introAction(action){
 if(!introStep)return;
 if(action==='skip'||action==='finish'){finishIntro(introSaved);return;}
 if(introStep===6&&introDirectAccount&&(action==='back'||action==='next')){introDirectAccount=false;introAccount=false;authMode='signin';authFeedback='';authEmail='';if(action==='next'){finishIntro(false);return;}introStep=1;paintIntro();return;}
 if(action==='back'&&introStep===4){finishIntro(true);return;}
 if(action==='back'||action==='next'){
  const seq=introSequence(), next=seq[seq.indexOf(introStep)+(action==='back'?-1:1)];
  if(next&&next!==4){endIntroMic();introAccount=false;introVoiceStatus='';introStep=next;stopVoice();paintIntro();}
  return;
 }
 if(action==='tour-type'&&introStep===5){endIntroMic();introVoiceStatus='';introStep=3;paintIntro();return;}
 if(action==='tour-mic'&&introStep===5&&!isPreview){
  if(!introBinding||introBinding!==db.actionBinding){
   introVoiceStatus=tourNativeCopy('Account changed. Reopen the tour.','खाता बदल गया। टूर फिर खोलें।');paintIntro(false);return;
  }
  if(introVoice){RemindNative.openBound('voice-finish','',introBinding);return;}
  introVoice=true;introVoiceStatus=tourNativeCopy('Starting microphone…','माइक्रोफ़ोन शुरू हो रहा है…');paintIntro(false);
  const q=db.settings;RemindNative.openBound('voice',q.inputAuto?'auto:'+q.input:q.input,introBinding);
 }
}
function tourNativeVoiceStatus(status,phase){
 if(!introVoice||introStep!==5)return false;
 if(!['waiting','listening','processing'].includes(phase))introVoice=false;
 introVoiceStatus=tCopy(status);paintIntro(false);return true;
}
function tourNativeVoiceResult(value,tag){
 if(!introVoice||introStep!==5||typeof value!=='string')return false;
 introVoice=false;
 if(introBinding!==db.actionBinding){introVoiceStatus=tourNativeCopy('Account changed. Reopen the tour.','खाता बदल गया। टूर फिर खोलें।');paintIntro(false);return true;}
 const spoken=cleanVoiceTranscript(value).trim();
 if(!spoken){introVoiceStatus=tourNativeCopy('No speech heard. Try again or type instead.','आवाज़ नहीं मिली। फिर बोलें या लिखें।');paintIntro(false);return true;}
 let draft={title:spoken,date:'',time:'',notes:''};
 // Fill recognized fields only. Missing date or ambiguous AM/PM stays blank for review.
 const locale=regionalLexicon(spoken,tag||db.settings.input);
 if(locale){
  const slots=parseRegionalSlots(spoken,REGIONAL_VOICE[locale]);
  if(!slots.conflict){
   if(slots.title)draft.title=slots.title;
   draft.date=slots.date;
   if(slots.hour!==null&&(slots.period||slots.hour===0||slots.hour>12)){
    const h=slots.period?slots.hour%12+(slots.period==='pm'?12:0):slots.hour;
    draft.time=[h,slots.minute].map(v=>String(v).padStart(2,'0')).join(':');
   }
  }
 }else{
  const slots=batchCandidate(spoken,'','',false);
  if(slots.title)draft.title=slots.title;
  draft.date=slots.date||''; draft.time=batchTime(slots);draft.notes=slots.notes||'';
 }
 introReminder={...introReminder,...draft,title:draft.title.slice(0,100)};
 introVoiceStatus='';introStep=3;paintIntro();return true;
}
function commitIntroReminder(form){
 if(introStep!==3||introSaved)return;
 const data=Object.fromEntries(new FormData(form));data.title=data.title.trim();
 const fail=x=>{$('introError').textContent=tIn(x,introLanguage());};
 if(!data.title){fail('Enter a task name.');$('introTask')?.focus();return;}
 if(!data.date||!data.time||!(new Date(data.date+'T'+data.time)>new Date())){fail('Choose a future date and time.');return;}
 const alarmMode=data.mode!=='notification', draft={...data};
 delete draft.mode;
 const error=send('save',{id:'',...draft,notes:introReminder.notes||'',alarmMode,category:'Personal',priority:'medium',repeat:'none',event:false},introBinding);
 if(error){fail(error);return;}
 endIntroMic();introSaved=true;introStep=4;hadSavedReminder=true;pull();
 introReminder={...data,id:savedAlert()?.id};paintIntro();
}
function refWelcome(){
 if(launchTourHandled||(isPreview&&!previewStartupTour)||page!=='Home'||!$('sheet').hidden)return false;
 if(isPreview&&previewStartupTour){startIntro(true);return true;}
 if(db.settings.welcomeSeen){launchTourHandled=true;return false;}
 // On builds with sign-in, only a real session suppresses the account tour.
 try{if(JSON.parse(RemindNative.accountInfo?.()||'{}').signedIn===true){launchTourHandled=true;return false;}}catch{}
 startIntro();return true;
}

