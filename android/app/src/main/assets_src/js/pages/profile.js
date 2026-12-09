function profileInfoCard(){
 const d=ownDetails();
 const detail=(label,value,fallback,field='')=>`<div class="profile-data-row"><dt>${esc(label)}</dt><dd ${value?'':'data-empty'}>
 ${value?`<bdi>${esc(value)}</bdi>`:field?`<button type="button" class="profile-field-action" data-profile-field="${field}" aria-label="${esc(fallback)}">${esc(fallback)}</button>`:`<bdi>${esc(fallback)}</bdi>`}</dd></div>`;
 return `<section class="profile-card profile-person" aria-labelledby="profileDetailsTitle"><div class="profile-headline">
 <h3 id="profileDetailsTitle">${esc(rcopy('Personal details','व्यक्तिगत जानकारी'))}</h3><button type="button" class="btn soft detail-action" id="editProfile">${layoutIcon('edit')}${esc(ui2(2))}</button></div>
 <dl>${detail(profileFullName(),d.name,rcopy('Add name','नाम जोड़ें'),'profileName')}${db.offlineRelease?'':detail(tCopy('Email address'),d.email,'—')}${detail(profilePhoneLabel(),d.phone,rcopy('Optional','वैकल्पिक'))}${detail(regionText(languageCode,1),validCountry(d.country)?countryDisplay(d.country):'',rcopy('Select country','देश चुनें'),'profileCountry')}${detail(profileZoneLabel(),d.zone,'—')}</dl></section>`;
}
function profileAvatar(cls){
 const photo=activeProfilePhoto();if(photo)return `<span aria-hidden="true" class="${cls} has-profile-photo"><img class="profile-photo-image" src="${esc(photo)}" width="48" height="48" decoding="async" alt=""></span>`;
 const name=ownDetails().name;
 const first=word=>typeof Intl.Segmenter==='function'?new Intl.Segmenter(undefined,{granularity:'grapheme'}).segment(word)[Symbol.iterator]().next().value.segment:Array.from(word)[0];
 const initials=name?name.split(/\s+/u).slice(0,2).map(first).map(x=>x.toLocaleUpperCase()).join(''):'';
 return `<span aria-hidden="true" class="${cls}">${initials?esc(initials):layoutIcon('user')}</span>`;
}
function profileBack(id){return `<button type="button" class="profile-back" id="${id}" aria-label="${esc(tCopy('Back'))}">${layoutIcon(isRtl()?'next':'back')}</button>`;}
let familyTag=0;
const familyPending=new Map();
window.familyResult=(tag,res,error)=>{
 const w=familyPending.get(tag);if(!w)return;
 familyPending.delete(tag);clearTimeout(w.timer);
 error?w.reject(new Error(error)):w.resolve(res?.data);
};
function profileSetupPrompt(){
 const d=ownDetails();
 const missing=!d.name?'profileName':!validCountry(d.country)?'profileCountry':'';
 if(!missing)return '';
 const location=missing==='profileCountry';
 const title=location?rcopy('Set your country','अपना देश चुनें'):rcopy('Add your name','अपना नाम जोड़ें');
 const detail=location?rcopy('Use the right regional defaults.','अपने क्षेत्र के हिसाब से सेटिंग्स पाएँ।'):rcopy('Make your profile easier to recognise.','अपनी प्रोफ़ाइल को पहचानना आसान बनाएँ।');
 return `<button type="button" class="profile-setup" data-profile-field="${missing}">
  <span class="profile-row-icon" aria-hidden="true">${layoutIcon(location?'language':'user')}</span>
  <span><strong>${esc(title)}</strong><small>${esc(detail)}</small></span>
  <span class="profile-setup-arrow" aria-hidden="true">${layoutIcon(isRtl()?'back':'next')}</span>
 </button>`;
}

function profilePage(){
 const signedIn=authState().signedIn===true;
 const familyIcon=`<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round"><circle cx="9" cy="8" r="2.6"/><path d="M3.8 18v-1.5c0-2.2 2.3-3.7 5.2-3.7s5.2 1.5 5.2 3.7V18M15.5 5.5a2.5 2.5 0 0 1 0 5m1.1 3.1c2.4.5 3.6 1.7 3.6 3.1V18"/></svg>`;
 return `<div class="profile-refresh profile-v2"><div class="page-head profile-head">${profileBack('backProfile')}${heading(languageCode==='en'?'My Profile':ui2(0),'')}${signedIn?authEntryButtons():''}</div>
 ${accountCard(!signedIn)}${signedIn?profileSetupPrompt():''}
 ${signedIn&&db.personalSyncNeedsReview?`<button type="button" class="profile-review-link" id="reviewPersonalSync">${esc(rcopy('Review reminder changes','रिमाइंडर में हुए बदलाव देखें'))}</button>`:''}
 <section class="profile-footer">
 ${familyAvailable()?`<button type="button" class="profile-link" id="openFamily">
 <span class="profile-row-icon" aria-hidden="true">${familyIcon}</span><span class="profile-row-label">${esc(familyText('Family','परिवार'))}</span>
 <span class="profile-disclosure" aria-hidden="true"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="${isRtl()?'m14 6-6 6 6 6':'m10 6 6 6-6 6'}"/></svg></span></button>`:''}
 <button type="button" class="profile-link" id="openAppGuide"><span class="profile-row-icon" aria-hidden="true">${layoutIcon('plan')}</span><span class="profile-row-label">${esc(rcopy('How to use PingMee','PingMee कैसे इस्तेमाल करें'))}</span><span class="profile-disclosure" aria-hidden="true"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"><path d="${isRtl()?'m14 6-6 6 6 6':'m10 6 6 6-6 6'}"/></svg></span></button>
 <button type="button" class="profile-link" id="profileSettingsToggle" aria-expanded="${profileSettingsOpen}" aria-controls="profileSettingsPanel"><span class="profile-row-icon" aria-hidden="true">${layoutIcon('profileSettings')}</span><span class="profile-row-label">${esc(ui2(10))}</span><span class="profile-settings-chevron" aria-hidden="true"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor"><path d="m6 9 6 6 6-6"/></svg></span></button>
 ${profileSettingsPanel()}</section></div>`;
}
function profileSettingsPanel(){
 const tools=(db.alarmVoiceAvailable?`<button class="btn soft" type="button" data-native="alarm-voice-preview">${esc(rcopy('Preview alarm voice','अलार्म की आवाज़ सुनें','Прослушать голос будильника'))}</button><button class="btn soft" type="button" data-native="alarm-voice-stop">${esc(rcopy('Stop','रोकें','Остановить'))}</button>`:'');
 return `<div id="profileSettingsPanel" class="settings-stack" role="region" aria-labelledby="profileSettingsToggle" ${profileSettingsOpen?'':'hidden'}>
  <section class="settings-alerts pcard" aria-labelledby="settingsAlertsHeading"><h3 id="settingsAlertsHeading">${esc(ui2(1))}</h3>
  ${permissionStrip(true)||`<p class="small">${esc(rcopy('Alerts are on.','अलर्ट चालू हैं।'))}</p>`}
  ${tools?`<div class="settings-alert-actions">${tools}</div>`:''}</section>
  <section class="settings-preferences" aria-label="${esc(rcopy('Language and voice','भाषा और आवाज़'))}">${refSettingsLinks()}</section>
  ${authState().signedIn&&db.personalArchiveAvailable?`<button type="button" class="profile-review-link" id="profileRecoverReminders">${esc(rcopy('Recover a previous reminder','पुराना रिमाइंडर वापस लाएँ'))}</button>`:''}
  ${`<button type="button" class="profile-link region-link" id="openRegionalSettings"><span class="profile-row-icon" aria-hidden="true">${layoutIcon('language')}</span><span class="profile-row-label">${esc(rcopy('Locale & currency','क्षेत्र और मुद्रा'))}<small>${esc(rcopy('Regional formats and default currency','क्षेत्रीय फ़ॉर्मैट और डिफ़ॉल्ट मुद्रा'))}</small></span><span aria-hidden="true">${layoutIcon(isRtl()?'back':'next')}</span></button>`}
  ${feedbackSettingsCard()}</div>`;
}
function toggleProfileSettings(){
 const btn=$('profileSettingsToggle'), panel=$('profileSettingsPanel');
 if(!btn||!panel)return;
 profileSettingsOpen=!profileSettingsOpen;
 btn.setAttribute('aria-expanded',String(profileSettingsOpen));
 panel.hidden=!profileSettingsOpen;
}
function appGuideSheet(){
 const steps=[
  ['mic',rcopy('1. Tap the Speak Orb','1. स्पीक ऑर्ब दबाएँ'),rcopy('Tap the center mic orb once. It stays active and asks follow-ups until your reminder is saved, or say “cancel”.','नीचे बीच वाला माइक ऑर्ब दबाएँ। यह तब तक सक्रिय रहता है जब तक रिमाइंडर सेव न हो जाए (या “रद्द करो” बोलें)।')],
  ['tasks',rcopy('2. Today & Tasks','2. आज के काम और लिस्ट'),rcopy('See what is due today, tick off completed reminders, or filter by Upcoming and Important.','आज के काम देखें, एक टैप में पूरा करें, या Upcoming और Important फ़िल्टर चुनें।')],
  ['events',rcopy('3. Birthdays & Events','3. जन्मदिन और इवेंट'),rcopy('Save yearly birthdays and occasions in Events so you get reminded ahead of time.','Events टैब में जन्मदिन और खास तारीखें सेव करें ताकि समय से पहले याद दिलाया जाए।')],
  ['user',rcopy('4. Account & Family Sync','4. खाता और परिवार सिंक'),rcopy('Sign in with Google or Email to sync your profile and share reminders with family.','प्रोफ़ाइल सिंक करने और परिवार के साथ रिमाइंडर साझा करने के लिए Google या ईमेल से लॉग इन करें।')]
 ];
 sheetHtml(rcopy('How to use PingMee','PingMee कैसे इस्तेमाल करें'),`<div class="guide-list">${steps.map(([ic,title,desc])=>`<article class="guide-step"><span class="guide-step-icon" aria-hidden="true">${layoutIcon(ic)}</span><div><h4>${esc(title)}</h4><p>${esc(desc)}</p></div></article>`).join('')}</div><div class="buttons"><button type="button" class="btn art-primary" id="guideTrySpeak">${layoutIcon('mic')}${esc(rcopy('Try Speak Orb','स्पीक ऑर्ब आज़माएँ'))}</button><button type="button" class="btn soft" id="replayAppTour">${esc(introText(23))}</button></div>`);
}
function editProfile(){
 const a=authState();if(!isPreview&&(!a.profileBinding||db.profileDetails?._binding!==a.profileBinding)){notify(tCopy('Account changed. Reopen your profile.'));return;}
 const d=ownDetails();
 const field=(id,label,control)=>`<div class="profile-edit-field"><label for="${id}">${esc(label)}</label>${control}</div>`;
 sheetHtml(ui2(2),`<form id="profileForm"><input type="hidden" name="profileBinding" value="${esc(authState().profileBinding||'')}">
 ${field('profileName',profileFullName(),`<input id="profileName" name="name" dir="auto" maxlength="60" autocomplete="name" value="${esc(d.name)}">`)}
 ${d.email?field('profileEmail',tCopy('Email address'),`<input id="profileEmail" type="email" value="${esc(d.email)}" readonly>`):''}
 ${field('profilePhone',rcopy('Phone number (optional)','फ़ोन नंबर (वैकल्पिक)'),`<input id="profilePhone" name="phone" type="tel" dir="ltr" maxlength="30" autocomplete="tel" value="${esc(d.phone)}">`)}
 ${field('profileCountry',regionText(languageCode,1),`<select id="profileCountry" name="country" autocomplete="country">${countryOptions(languageCode,d.country)}</select>`)}
 <p id="profileFeedback" class="message" role="alert"></p><div class="buttons"><button class="btn detail-action" type="submit">${layoutIcon('check')}${esc(tCopy('Save'))}</button></div></form>`);
}
function notificationPage(){
 const unseen=new Set(unreadAlertRows().map(notificationKey)), list=notificationRows().filter(t=>notificationFilter==='all'||notificationFilter==='unread'&&unseen.has(notificationKey(t))||t.status===notificationFilter), grouped=new Map();
 for(const row of list){if(!grouped.has(row.date))grouped.set(row.date,[]);grouped.get(row.date).push(row);}
 return `<div class="page-head notification-head"><button type="button" class="profile-back" id="backNotifications" aria-label="${esc(tCopy('Back'))}">${layoutIcon(isRtl()?'next':'back')}</button>${heading(languageCode==='en'?'Notification Centre':ui2(1),'')}</div>
 ${notificationRows().length?`<div class="filterbar notification-filter" aria-label="${esc(ui2(1))}">${[['all','All'],['unread','Unread'],['missed','Missed'],['notified','Alert sent']].map(([k,l])=>`<button data-notification-filter="${k}" aria-pressed="${k===notificationFilter}">${esc(tCopy(l))}${k==='all'?' ('+new Intl.NumberFormat(displayLocale()).format(notificationRows().length)+')':''}</button>`).join('')}</div>`:''}
 ${unseen.size?`<div class="notification-actions"><button type="button" id="readAllAlerts" class="btn soft detail-action">${layoutIcon('check')}${esc(ui2(5))}</button></div>`:''}
 ${list.length?[...grouped].map(([date,items])=>`<section class="notification-group"><h3>${esc(date===days(0)?tCopy('Today'):date===days(-1)?relativeDay(-1):dateLabel(date))}</h3>${items.map(t=>`<div class="notification-row"><button class="home-task-text has-task-icon" type="button" data-notification-open="${esc(t.id)}">${taskIcon(t)}<span class="task-copy"><strong dir="auto">${esc(t.title)}</strong><span>${esc(dateLabel(t.date)+' · '+timeLabel(t.time)+' · '+tCopy(t.status==='missed'?'Missed':'Alert sent'))}</span></span></button><button class="home-task-check" type="button" data-done-task="${esc(t.id)}" aria-label="${esc(tCopy('Done')+': '+t.title)}">${layoutIcon('check')}</button>${unseen.has(notificationKey(t))?'<span class="unread-mini" aria-hidden="true"></span>':''}</div>`).join('')}</section>`).join(''):`<div class="notification-empty">${layoutIcon('bell')}<p>${esc(ui2(4))}</p></div>`}`;
}

