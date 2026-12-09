function paintIntro(focus=true){
 if(!introStep)return;
 const lang=introLanguage(), panel=$('panel'), design=journeyDesign[lang]||journeyDesign.en;
 const overview=introOverview[lang]||introOverview.en, tr=i=>jc(i,lang), x=i=>esc(design[i]);
 const button=(action,label,strong=false)=>`<button type="button" class="btn ${strong?'art-primary':'journey-link'}" data-intro="${action}">${esc(label)}</button>`;
 const stage=introStep, seq=introSequence(), progress=seq.indexOf(stage)+1;
 let title='',contents='',footer='',lead='';
 if(stage===1){
  title=design[0];
  const example=welcomeStory[lang]||welcomeStory.en;
  contents=`<p class="intro-desc">${x(1)}</p>
   <div class="welcome-usp" aria-label="${esc(example[2])}">
    <div class="welcome-voice-pill">
     <span class="welcome-orb" aria-hidden="true">${layoutIcon('mic')}</span>
     <div class="welcome-voice-copy"><small>${esc(example[6])}</small><strong>“${esc(example[2])}”</strong></div>
    </div>
    <div class="welcome-usp-arrow" aria-hidden="true"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M12 5v14m0 0-5-5m5 5 5-5"/></svg></div>
    <div class="welcome-result-card">
     ${artTile('bell')}
     <div class="welcome-result-copy"><strong>${esc(example[2])}</strong><span class="welcome-example-time">${esc(example[3])}</span></div>
     <span class="welcome-ready-badge">${esc(example[4])}</span>
    </div>
   </div>`;
  const canAuth=(authState().configured||isPreview)&&!authState().signedIn;
  const authRow=canAuth?`<div class="welcome-signin-row"><span>${esc(authLabel('Already have an account?','पहले से खाता है?',lang))}</span><button type="button" class="btn journey-link" id="openEmailAccount" data-auth-entry="signin">${esc(authLabel('Sign in','लॉग इन करें',lang))}</button></div>`:'';
  footer=(introReturning?button('skip',tr(4),true):button('next',design[2],true))+(introReturning?'':`<button type="button" class="btn soft welcome-guest-btn" data-intro="skip">${esc(design[6])}</button>`)+authRow;
  if(db.offlineRelease){
   const say=(en,hi)=>lang==='hi'?hi:tIn(en,lang);
   title=say('Welcome to PingMee','PingMee में आपका स्वागत है');
   contents=`<p class="intro-desc">${esc(say('Speak or type a reminder. PingMee alerts you at the time you choose.','रिमाइंडर बोलें या लिखें। PingMee चुने हुए समय पर अलर्ट देगी।'))}</p>
    <section class="intro-tour-cards">
     <article class="intro-feature">${artTile('mic')}<div><strong>${esc(say('Create a reminder','रिमाइंडर बनाएँ'))}</strong><p>${esc(say('Add a task, date and time.','काम, तारीख और समय डालें।'))}</p></div></article>
     <article class="intro-feature">${artTile('bell')}<div><strong>${esc(say('Get an alert','अलर्ट पाएँ'))}</strong><p>${esc(say('Alerts can arrive even when PingMee is closed.','PingMee बंद होने पर भी अलर्ट मिल सकते हैं।'))}</p></div></article>
    </section>`;
   footer=button('next',say('Set my first reminder','पहला रिमाइंडर लगाएँ'),true)+button('skip',say('Skip to Home','होम पर जाएँ'));
  }
 }
 if(stage===5){
  title=design[4];
  contents=`<p class="intro-desc">${esc(overview[1])}</p><section class="intro-tour-cards">${[[8,2,'mic'],[9,3,'plan'],[10,4,'events']].map(([label,detail,icon],idx)=>`<article class="intro-feature" style="animation-delay:${idx*55}ms">${artTile(icon)}<div><span class="tour-step-tag">0${idx+1}</span><strong>${esc(introText(label))}</strong><p>${esc(overview[detail])}</p></div></article>`).join('')}</section>`;
  footer=button('next',introText(12),true)+button('skip',design[3]);
 }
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
 if(stage===3){
  const d=introReminder;title=db.offlineRelease?(lang==='hi'?'अपना पहला रिमाइंडर बनाएँ':tIn('Your first reminder',lang)):design[8];
  contents=`<form class="intro-controls" id="introReminderForm">
  <div class="intro-select"><label for="introTask">${esc(tIn('Task name',lang))}</label><div class="journey-field"><input id="introTask" type="text" name="title" value="${esc(d.title)}" placeholder="${x(7)}" dir="auto" maxlength="100" required><button type="button" data-intro="mic" aria-label="${esc(introText(20))}" ${isPreview?'disabled':''}>${layoutIcon('mic')}</button></div></div>
  <div class="intro-select"><label for="introDate">${esc(tIn('Date',lang))}</label><input id="introDate" type="date" name="date" value="${esc(d.date)}" min="${days(0)}" required></div>
  <div class="intro-select"><label for="introTime">${esc(tIn('Time',lang))}</label><input id="introTime" type="time" name="time" value="${esc(d.time)}" required></div>
  </form><button type="button" class="btn journey-link journey-example" data-intro="example">${esc(tr(0))}</button>`;
  footer=`<button type="submit" form="introReminderForm" class="btn art-primary">${esc(tIn('Save reminder',lang))}</button>`+button('skip',design[9]);
 }
 if(stage===4){
  const d=introReminder;title=tr(5);
  lead=`<div class="journey-success" aria-hidden="true">${layoutIcon('check')}</div>`;
  contents=`<div class="intro-feature journey-saved-card">${artTile('bell')}<div><strong dir="auto">${esc(d.title)}</strong><p>${esc(dateLabel(d.date)+' · '+timeLabel(d.time))}</p></div></div>`;
  if(!db.notifications){
   contents+=`<p class="intro-desc">${esc(tr(6))}</p>`;
   footer=`<button type="button" id="introNotifications" data-native="notifications" class="btn art-primary">${esc(introText(22))}</button>`+button('finish',design[9]);
  }else if(!db.exact){
   contents+=`<p class="intro-desc">${esc(tIn('Allow exact alarms for alerts on time.',lang))}</p>`;
   footer=`<button type="button" data-native="alarms" class="btn art-primary">${esc(tIn('Enable',lang))}</button>`+button('finish',tr(4));
  }else {
   const task=d.id!=null?tasks.find(t=>String(t.id)===String(d.id)):null;
   const status=alertMessage(task?.alarmSchedule);
   if(status)contents+=`<p class="intro-desc">${esc(status)}</p>${alertSettingsButton({id:d.id,status:task.alarmSchedule})}`;
   footer=button('finish',tr(4),true);
  }
 }
 $('sheet').dataset.screen='intro';panel.dataset.view='intro';panel.setAttribute('aria-modal','true');panel.setAttribute('aria-labelledby','introHeading');panel.removeAttribute('aria-label');
 panel.innerHTML=`<div class="intro-screen journey-v2" data-stage="${stage}" dir="${lang==='ar'?'rtl':'ltr'}" lang="${esc(lang)}">
 <header class="intro-bar">${stage!==1&&stage!==4?`<button type="button" class="profile-back" data-intro="back" aria-label="${esc(introText(13))}">${layoutIcon(isRtl()?'next':'back')}</button>`:''}${stage===6?'':`<div class="intro-brand">${artImage('logo','intro-mark')}<strong>Ping<span>Mee</span></strong></div>`}</header>
 <main class="intro-main">${lead}<div class="intro-heading-row"><div><h2 id="introHeading" tabindex="-1">${esc(title)}</h2></div></div>${contents}<p id="introError" class="message" role="status"></p></main>
 <div class="intro-progress" ${!db.offlineRelease&&(introReturning||stage===1||stage===6||introDirectAccount)?'hidden':''} data-journey-step="${stage}" style="grid-template-columns:repeat(${seq.length},minmax(0,1fr)) auto" role="progressbar" aria-label="${esc(introText(23))}" aria-valuemin="1" aria-valuemax="${seq.length}" aria-valuenow="${progress}">${seq.map((n,i)=>`<i class="${i<progress?'done':''}"></i>`).join('')}<span>${new Intl.NumberFormat(lang).format(progress)} / ${seq.length}</span></div>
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
 introDirectAccount=false;introReturn=page;introStep=1;introSaved=false;introReminder={title:'',date:days(1),time:'18:00'};stopVoice();
 openSheet(()=>paintIntro());
}
let notifiedSetupThisRun=false;
function askForSetupAlerts(){
 if(isPreview||db.notifications||notifiedSetupThisRun)return;
 notifiedSetupThisRun=true;
 RemindNative.open('notifications-first','');
}
function finishIntro(apply){
 const old=db.settings, next={...old,...(apply?introDraft:{}),welcomeSeen:true,setupLanguageSeen:true};
 if(next.language!==old.language)next.voiceName='';
 const error=send('settings',next);
 if(error){$('introError').textContent=tCopy(error);return;}
 const saved=introSaved;endIntroMic();introAccount=false;introStep=0;introDraft=null;introReminder=null;introSaved=false;stopVoice();
 $('panel').removeAttribute('aria-labelledby');$('panel').setAttribute('aria-label','PingMee');
 closeSheet();$('panel').replaceChildren();pull();go(saved?'Home':introReturn);
 if(openNotificationTarget())return;
 askForSetupAlerts();
}
function endIntroMic(){if(introVoice){introVoice=false;RemindNative.open('voice-stop','');}}
function introAction(action){
 if(!introStep)return;
 if(action==='skip'){finishIntro(introSaved);return;}
 if(introStep===6&&introDirectAccount&&(action==='back'||action==='next')){introDirectAccount=false;introAccount=false;authMode='signin';authFeedback='';authEmail='';if(action==='next'){finishIntro(false);return;}introStep=1;paintIntro();return;}
 if(action==='back'||action==='next'){
   const seq=introSequence(),offset=action==='back'?-1:1,next=seq[seq.indexOf(introStep)+offset];
   if(next&&next!==4){endIntroMic();introAccount=false;introStep=next;stopVoice();paintIntro();}return;
 }
 if(action==='finish'){finishIntro(true);return;}
 if(action==='example'&&introStep===3){
  endIntroMic();introReminder={title:(journeyDesign[introLanguage()]||journeyDesign.en)[7],date:days(1),time:'18:00'};
  paintIntro(false);$('introTask').focus();return;
 }
 if(action==='mic'&&introStep===3&&!isPreview){
  if(introVoice){(isPreview?RemindNative.open('voice-finish',''):RemindNative.openBound('voice-finish','',db.actionBinding));return;}
  introVoice=true;
  $('introError').textContent=tCopy('Listening…');
  const q=db.settings;(isPreview?RemindNative.open('voice',q.inputAuto?'auto:'+q.input:q.input):RemindNative.openBound('voice',q.inputAuto?'auto:'+q.input:q.input,db.actionBinding));
 }
}
function commitIntroReminder(form){
 if(introStep!==3||introSaved)return;
 const data=Object.fromEntries(new FormData(form));data.title=data.title.trim();
 const lang=introLanguage(), fail=x=>{$('introError').textContent=tIn(x,lang);};
 if(!data.title){fail('Enter a task name.');$('introTask').focus();return;}
 if(!data.date||!data.time||!(new Date(data.date+'T'+data.time)>new Date())){fail('Choose a future date and time.');return;}
 const error=send('save',{id:'',...data,category:'Personal',priority:'medium',repeat:'none',event:false});
 if(error){fail(error);return;}
 endIntroMic();introSaved=true;introStep=4;hadSavedReminder=true;pull();introReminder={...data,id:savedAlert()?.id};paintIntro();askForSetupAlerts();
}
function refWelcome(){
 if(launchTourHandled||(isPreview&&!previewStartupTour)||page!=='Home'||!$('sheet').hidden)return false;
 if(isPreview&&previewStartupTour){startIntro(true);return true;}
 if(db.offlineRelease&&db.settings.welcomeSeen){launchTourHandled=true;return false;}
 // On builds with sign-in, only a real session suppresses the account tour.
 try{if(JSON.parse(RemindNative.accountInfo?.()||'{}').signedIn===true){launchTourHandled=true;return false;}}catch{}
 startIntro();return true;
}

