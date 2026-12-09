function familyCall(action,args={}){
 const owner=utilityOwner(),binding=familyBinding();
 if(!binding||!owner||owner==='guest')return Promise.reject(new Error('unauthorized'));
 return new Promise((resolve,reject)=>{
  const tag=++familyTag;
  const timer=setTimeout(()=>{familyPending.delete(tag);reject(new Error('unavailable'));},22000);
  familyPending.set(tag,{resolve:value=>utilitySameOwner(owner)&&binding===familyBinding()?resolve(value):reject(new Error('unauthorized')),reject,timer});
  try{RemindNative.familyCall(tag,action,JSON.stringify(args),owner,binding);}catch(e){clearTimeout(timer);familyPending.delete(tag);reject(e);}
 });
}
const familyBinding=()=>{try{return window.RemindNative?.familySessionBinding?.()||'';}catch{return '';}};
const familyText=(en,hi)=>rcopy(en,hi);
const familyButton=(act,label,i='',cls='soft')=>`<button type="button" class="btn ${cls}" data-family-action="${act}" data-family-index="${i}">${esc(label)}</button>`;
function familyPushControl(){
 const state=window.RemindNative?.familyPushStatus?.()||'unavailable';
 if(state==='unavailable')return '';
 const on=state!=='off';
 return `<section class="pcard"><strong>${esc(familyText('Background family notifications','बैकग्राउंड परिवार नोटिफिकेशन'))}</strong><p class="small">${esc(state==='registered'?familyText('Device registered; delivery depends on server setup.','डिवाइस रजिस्टर है; डिलीवरी सर्वर पर निर्भर है।'):on?familyText('Registration pending','रजिस्ट्रेशन बाकी है'):familyText('Off on this device','इस डिवाइस पर बंद है'))}</p>${familyButton(on?'push-off':'push-on',on?familyText('Turn off','बंद करें'):familyText('Enable','चालू करें'))}</section>`;
}
window.familyPushChanged=()=>{if($('familyMessage')&&!$('sheet').hidden)familyHome();};
function familyAvailable(){try{return !!window.RemindNative?.familyConfigured?.();}catch{return false;}}
let familyScreen=0,familyGroups=[],familyRows=[],familyPeople=[],familyGroupId='',familyRowsOwner='',familyScopeOwner='',familyScopeBinding='';
window.familyOwnerChanged=()=>{
 if(!familyScopeOwner||(utilitySameOwner(familyScopeOwner)&&familyScopeBinding===familyBinding()))return;
 ++familyScreen;familyGroups=[];familyRows=[];familyPeople=[];familyGroupId='';familyRowsOwner='';familyScopeOwner='';familyScopeBinding='';
 if($('familyMessage')&&!$('sheet').hidden)familySheet(familyText('Family','परिवार'),`<p class="small">${esc(familyText('Account changed. Reopen Family to continue.','खाता बदल गया। जारी रखने के लिए परिवार फिर खोलें।'))}</p>${familyButton('refresh',familyText('Refresh','रीफ़्रेश करें'))}`);
};
const familyError=e=>({
 denied:familyText('This family action is no longer allowed.','अब यह पारिवारिक कार्रवाई उपलब्ध नहीं है।'),
 unauthorized:familyText('Sign in to use Family.','Family इस्तेमाल करने के लिए लॉग इन करें।'),
 invalid:familyText('Check the information and try again.','जानकारी जाँचकर फिर कोशिश करें।')
})[e?.message]||familyText('Could not connect. Try again.','कनेक्शन नहीं हुआ। फिर कोशिश करें।');
function familySheet(title,inner,root=false){
 familyScopeOwner=utilityOwner();familyScopeBinding=familyBinding();
 const sheet=$('sheet'), panel=$('panel');
 sheetHtml(esc(title),`<div class="family-panel">${inner}<p id="familyMessage" class="message" role="status"></p></div>`);
 sheet.dataset.screen='family-page';
 panel.dataset.view='family-page';
 const head=panel.querySelector('.sheethead'),back=head.querySelector('[data-close]');
 head.classList.add('family-page-header');
 back.innerHTML=layoutIcon(isRtl()?'next':'back');
 back.setAttribute('aria-label',familyText(root?'Back to My Profile':'Back to Family',root?'प्रोफ़ाइल पर वापस':'परिवार पर वापस'));
 if(!root){back.dataset.familyAction='refresh';back.removeAttribute('data-close');}
 panel.querySelector('[data-close],.family-page-header button')?.focus({preventScroll:true});
 panel.scrollTop=0;
 return ++familyScreen;
}
function familyCurrent(epoch){return epoch===familyScreen&&utilitySameOwner(familyScopeOwner)&&familyScopeBinding===familyBinding()&&!!$('familyMessage')&&!$('sheet').hidden;}
function familyMessage(text){if($('familyMessage'))$('familyMessage').textContent=text;}
function familyDate(row){
 try{return new Intl.DateTimeFormat(displayLocale(),{dateStyle:'medium',timeStyle:'short',timeZone:row.time_zone,...clockDisplayOptions()}).format(new Date(row.due_at))+' · '+row.time_zone;}
 catch{return '';}
}
function familyTaskCard(row,i){
 const title=esc(row.title), notes=row.notes?`<p dir="auto" class="small">${esc(row.notes)}</p>`:'';
 const delivery={sync_pending:familyText('Sync pending','सिंक बाकी है'),scheduled:familyText('Reminder set','रिमाइंडर सेट है'),alerts_off:familyText('Alerts off','अलर्ट बंद हैं'),overdue:familyText('Overdue','समय निकल गया')}[row.delivery]||familyText('Delivery not confirmed','डिलीवरी की पुष्टि नहीं हुई');
 const lifecycle={done:familyText('Done','पूरा'),cancelled:familyText('Cancelled','रद्द'),completed:familyText('Completed','पूरा'),dismissed:familyText('Dismissed','हटाया गया'),declined:familyText('Declined','अस्वीकार किया')}[row.status];
 const status=row.status==='active'?delivery:(lifecycle||familyText('Status unavailable','स्थिति उपलब्ध नहीं'));
 const badge=`<p class="ws-family-status" data-delivery="${esc(row.status==='active'?String(row.delivery||'unknown'):'inactive')}">${esc(status)}</p>`;
 return `<article class="pcard family-card"><strong dir="auto">${title}</strong><p class="small">${esc(familyDate(row))}</p>${notes}${badge}
 ${familyButton('info',familyText('Task info','टास्क की जानकारी'),i)}</article>`;
}
const familyNameKey=value=>String(value??'').normalize('NFKC').trim().toLowerCase();
function familyUniqueGroups(groups){
 const seen=new Set();
 return (Array.isArray(groups)?groups:[]).filter(g=>{
  if(!g||typeof g.id!=='string'||!g.id||seen.has(g.id))return false;
  seen.add(g.id);return true;
 });
}
function familyGroupCards(groups){
 const same=new Map();
 for(const g of groups){const k=familyNameKey(g.label);if(!same.has(k))same.set(k,[]);same.get(k).push(g.id);}
 for(const ids of same.values())ids.sort();
 return groups.map((g,i)=>{
  const ids=same.get(familyNameKey(g.label)),rank=ids.indexOf(g.id)+1;
  const role=g.owner?familyText('Owner','समूह के मालिक'):familyText('Member','सदस्य');
  const suffix=ids.length>1?familyText(`Group ${rank} of ${ids.length}`,`समूह ${rank} / ${ids.length}`):'';
  const groupIcon='<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round"><circle cx="9" cy="8" r="2.6"/><path d="M3.5 18v-1.7c0-2.2 2.5-3.5 5.5-3.5s5.5 1.3 5.5 3.5V18m1.5-12.5a2.5 2.5 0 0 1 0 5m.6 2.5c2.1.4 3.9 1.6 3.9 3.3V18"/></svg>';
  return `<button type="button" class="family-group-row" data-family-action="group" data-family-index="${i}">
  <span class="family-group-icon" aria-hidden="true">${groupIcon}</span>
  <span class="family-group-copy"><strong dir="auto">${esc(g.label||familyText('Unnamed family','बेनाम परिवार'))}</strong><span class="family-group-meta"><small class="family-role" data-family-role="${g.owner?'owner':'member'}">${esc(role)}</small>${suffix?`<small class="family-discriminator">${esc(suffix)}</small>`:''}</span></span>
  <span class="family-group-arrow" aria-hidden="true">${layoutIcon(isRtl()?'back':'next')}</span></button>`;
 }).join('');
}
let familyInboxMode='received';
function familyInboxMarkup(){
 const tabs=[['received',familyText('Received','मिले हुए')],['sent',familyText('Sent','भेजे हुए')]];
 const eligible=(row,mode)=>row.direction===mode&&(mode==='sent'||row.status==='active');
 const filtered=familyRows.map((r,i)=>eligible(r,familyInboxMode)?familyTaskCard(r,i):'').join('');
 const empty=familyInboxMode==='sent'?familyText('Reminders you assign will appear here.','आपके दिए रिमाइंडर यहाँ दिखेंगे।'):familyText('Reminders assigned to you will appear here.','आपको दिए गए रिमाइंडर यहाँ दिखेंगे।');
 return `<div class="family-inbox-switch" role="group" aria-label="${esc(familyText('Filter family reminders','परिवार के रिमाइंडर छाँटें'))}">${tabs.map(([id,label])=>`<button type="button" data-family-action="inbox-${id}" aria-pressed="${id===familyInboxMode}"><span>${esc(label)}</span><small class="family-inbox-count">${familyRows.filter(r=>eligible(r,id)).length}</small></button>`).join('')}</div><div class="family-inbox-content" aria-live="polite">${filtered||`<div class="family-empty"><span aria-hidden="true">${layoutIcon('bell')}</span><div><strong>${esc(familyInboxMode==='sent'?familyText('No reminders sent','कोई रिमाइंडर नहीं भेजा'):familyText('No reminders received','कोई रिमाइंडर नहीं मिला'))}</strong><p>${esc(empty)}</p></div></div>`}</div>`;
}
async function familyHome(){
 const owner=utilityOwner(); familyGroups=[];familyRows=[];familyPeople=[];familyRowsOwner='';familyGroupId='';
 const title=familyText('Family','परिवार');
 const epoch=familySheet(title,`<p class="small" role="status">${esc(familyText('Loading…','लोड हो रहा है…'))}</p>`,true);
 try{
  const [groups,rows]=await Promise.all([familyCall('list_groups'),familyCall('list_tasks')]);
  if(!familyCurrent(epoch)||!utilitySameOwner(owner))return;
  familyGroups=familyUniqueGroups(groups);familyRows=Array.isArray(rows)?rows:[];familyRowsOwner=owner;
  familySheet(title,`<div class="family-hub family-mobile-hub">
   <section class="family-section family-group-section" aria-labelledby="familyGroupsHeading">
    <div class="family-section-head"><div><h3 id="familyGroupsHeading">${esc(familyText('Your families','आपके परिवार'))}</h3><p class="small">${esc(familyText('Open a family to see members and its code.','सदस्य और कोड देखने के लिए परिवार खोलें।'))}</p></div>
     <button type="button" data-family-action="refresh" class="family-refresh-icon" aria-label="${esc(familyText('Refresh families','परिवार रीफ़्रेश करें'))}" title="${esc(familyText('Refresh families','परिवार रीफ़्रेश करें'))}"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M20 12a8 8 0 1 1-2.3-5.7L20 8m0-5v5h-5"/></svg></button></div>
    <div class="family-group-list">${familyGroupCards(familyGroups)||`<p class="family-empty">${esc(familyText('Create a family or join with a code.','परिवार बनाएँ या कोड से जुड़ें।'))}</p>`}</div>
    <div class="family-group-links" data-has-groups="${familyGroups.length>0}">
     <button type="button" data-family-action="create" class="family-group-cta">${layoutIcon('plus')}<span>${esc(familyText('Create family','परिवार बनाएँ'))}</span></button>
     <button type="button" data-family-action="join" class="family-group-cta">${layoutIcon(isRtl()?'back':'next')}<span>${esc(familyText('Join with code','कोड से जुड़ें'))}</span></button></div></section>
   <section class="family-section family-inbox" aria-labelledby="familyInboxHeading"><h3 id="familyInboxHeading">${esc(familyText('Reminders','रिमाइंडर'))}</h3><div id="familyInboxSlot">${familyInboxMarkup()}</div></section>
   <details class="family-alerts"><summary>${layoutIcon('bell')}<span>${esc(familyText('Family notifications','परिवार नोटिफ़िकेशन'))}</span></summary><div id="familyPushSlot">${familyPushControl()}</div></details>
   </div>`,true);
 }catch(e){if(familyCurrent(epoch))familySheet(title,`<div class="pcard preview-family-error"><h3>Family couldn’t load</h3><p class="small">${esc(familyError(e))}</p>${familyButton('refresh','Try again','','primary')}</div>`,true);}
}
async function familyGroup(g){
 if(!g||(!utilitySameOwner(familyScopeOwner)||familyScopeBinding!==familyBinding()))return;
 const owner=utilityOwner();familyPeople=[];familyGroupId=g.id;
 const epoch=familySheet(g.label,`<p class="small" role="status">${esc(familyText('Loading…','लोड हो रहा है…'))}</p>`);
 try{
  const people=await familyCall('members',{group_id:g.id});
  if(!familyCurrent(epoch)||!utilitySameOwner(owner))return;
  familyPeople=people;
  familySheet(g.label,`
    ${g.owner?`<section id="familyAddMembers" class="pcard family-invite-card family-code-card"><h3>${esc(familyText('Add members','सदस्य जोड़ें'))}</h3><p class="small">${esc(familyText('Share your family code only with people you trust.','परिवार कोड सिर्फ भरोसेमंद लोगों के साथ शेयर करें।'))}</p><div id="familyInvite" aria-live="polite"></div></section>`:familyButton('leave',familyText('Leave family','परिवार छोड़ें'))}

    <section class="family-section"><h3>${esc(familyText('Members','सदस्य'))}</h3>${people.length?'':`<p class="small">${esc(familyText('No other members yet.','अभी कोई और सदस्य नहीं है।'))}</p>`}
    ${people.map((p,i)=>`<article class="pcard family-card"><strong dir="auto">${esc(p.display_name)}</strong><p class="small">${esc(p.can_assign_to_me?familyText('Can assign to you','आपको रिमाइंडर दे सकते हैं'):familyText('Cannot assign to you','आपको रिमाइंडर नहीं दे सकते'))} · ${esc(p.i_can_assign?familyText('You can assign','आप रिमाइंडर दे सकते हैं'):familyText('You cannot assign','आप रिमाइंडर नहीं दे सकते'))}</p><div class="family-actions">
      ${familyButton(p.can_assign_to_me?'revoke':'allow',p.can_assign_to_me?familyText('Stop assignments','असाइनमेंट रोकें'):familyText('Allow assignments','असाइन करने दें'),i)}
      ${p.i_can_assign?familyButton('compose',familyText('Assign a reminder','रिमाइंडर दें'),i,'primary'):''}${g.owner?familyButton('remove_member',familyText('Remove member','सदस्य हटाएँ'),i):''}</div></article>`).join('')}</section>`);
  if(g.owner)showFamilyCode(g.id,familyScreen);
 }catch(e){if(familyCurrent(epoch))familyMessage(familyError(e));}
}
async function showFamilyCode(group,epoch,rotate=false){
 const slot=$('familyInvite');if(!slot||!familyCurrent(epoch))return;
 if(rotate&&!confirm(familyText('Replace this family code? The previous code will stop working.','कोड बदलें? पुराना कोड फिर काम नहीं करेगा।')))return;
 slot.textContent=familyText('Loading code…','कोड लोड हो रहा है…');
 try{
  const result=await familyCall(rotate?'rotate_code':'code',{group_id:group});
  if(!familyCurrent(epoch)||!slot.isConnected)return;
  if(!result?.ok||!/^[23456789ABCDEFGHJKLMNPQRSTUVWXYZ]{8}$/.test(result.token))throw Error('unavailable');
  slot.innerHTML=`<div class="family-code-info"><label for="selectedFamilyCode">${esc(familyText('Family code','परिवार कोड'))}</label><span class="family-code-badge">${esc(familyText('Does not expire','समाप्त नहीं होता'))}</span><input readonly id="selectedFamilyCode" dir="ltr" value="${esc(result.token)}"></div>${familyButton('copy-code',familyText('Copy family code','कोड कॉपी करें'),'','primary')} ${familyButton('rotate-code',familyText('Replace code','कोड बदलें'))}<p id="familyCodeStatus" role="status"></p>`;
 }catch{if(familyCurrent(epoch)&&slot.isConnected)slot.textContent=familyText('Family code is unavailable. Try again later.','परिवार कोड अभी उपलब्ध नहीं है।');}
}
function familyForm(mode,i){
 if((!utilitySameOwner(familyScopeOwner)||familyScopeBinding!==familyBinding()))return;
 const owner=utilityOwner(),groupId=familyGroupId;
 const person=familyPeople[i], title=mode==='compose'?familyText('Assign a reminder','रिमाइंडर दें'):mode==='create'?familyText('Create family','परिवार बनाएँ'):familyText('Join family','परिवार से जुड़ें');
 const label=mode==='join'?familyText('Family code','परिवार कोड'):mode==='create'?familyText('Family name','परिवार का नाम'):familyText('Reminder title','रिमाइंडर का नाम');
 const zone=Intl.DateTimeFormat().resolvedOptions().timeZone||'UTC';
 const epoch=familySheet(title,`<form id="familyForm" autocomplete="off">
 ${person&&mode==='compose'?`<p class="small">${esc(person.display_name)}</p>`:''}
 <label>${esc(label)}<input id="familyTitle" maxlength="${mode==='join'?8:mode==='create'?50:120}" required dir="auto"></label>
 ${mode==='compose'?`<label>${esc(familyText('Date and time','तारीख और समय'))}<input id="familyDue" type="datetime-local" required><span class="small">${esc(zone)}</span></label><label>${esc(familyText('Notes (optional)','नोट्स (वैकल्पिक)'))}<textarea id="familyNotes" maxlength="1000" dir="auto"></textarea></label>`:''}
 <button class="btn primary" type="submit">${esc(title)}</button></form>`);
 let id=null;
 $('familyForm').onsubmit=async e=>{
  e.preventDefault();const btn=e.submitter||e.currentTarget.querySelector('button'), input=$('familyTitle').value.trim();
  if(!input||!familyCurrent(epoch)||!utilitySameOwner(owner))return;
  if(mode==='compose'&&(!person||!person.i_can_assign||!groupId))return;
  btn.disabled=true;familyMessage('');
  try{
   if(mode==='compose'){
    const wall=$('familyDue').value, due=new Date(wall);
    if(Number.isNaN(due.getTime()))throw new Error('invalid');
    const localDate=new Date(due.getTime()-due.getTimezoneOffset()*60000).toISOString().slice(0,16);
    const offsetsHaveFold=[-120,-90,-60,-30,30,60,90,120].some(n=>{const alt=new Date(due.getTime()+n*60000);return (new Date(alt.getTime()-alt.getTimezoneOffset()*60000)).toISOString().slice(0,16)===wall;});
    if(localDate!==wall||offsetsHaveFold||due.getTime()<=Date.now())throw new Error('invalid');
    id=id||crypto.randomUUID();
    await familyCall('assign',{group_id:groupId,member_id:person.id,id,title:input,notes:$('familyNotes').value,kind:'reminder',due_at:due.toISOString(),time_zone:zone});
   }else if(mode==='create')await familyCall('create_group',{label:input});
   else {const token=input.toUpperCase();if(!/^[23456789ABCDEFGHJKLMNPQRSTUVWXYZ]{8}$/.test(token))throw new Error('invalid');const ack=await familyCall('join_code',{token});if(!ack?.ok){familyMessage(ack?.reason==='try_later'?familyText('Too many tries. Try again in 15 minutes.','15 मिनट बाद फिर कोशिश करें।'):familyText('Could not join with that family code.','इस परिवार कोड से नहीं जुड़ सके।'));btn.disabled=false;return;}}
   if(familyCurrent(epoch))await familyHome();
  }catch(e){if(familyCurrent(epoch)){familyMessage(familyError(e));btn.disabled=false;}}
 };
}
async function familyInfo(row){
 if(!row||!utilitySameOwner(familyRowsOwner))return;
 const owner=utilityOwner();
 const epoch=familySheet(familyText('Task info','टास्क की जानकारी'),`<div id="familyAttribution"></div><strong dir="auto">${esc(row.title)}</strong><p>${esc(familyDate(row))}</p>
  ${row.status!=='active'?'':row.direction==='received'?familyButton('done',familyText('Done','पूरा हुआ'),familyRows.indexOf(row),'primary')+familyButton('decline',familyText('Decline','अस्वीकार करें'),familyRows.indexOf(row)):familyButton('cancel',familyText('Cancel reminder','रिमाइंडर रद्द करें'),familyRows.indexOf(row))+familyButton('reschedule',familyText('Reschedule','समय बदलें'),familyRows.indexOf(row))}
  ${familyButton('refresh',familyText('Back to Family','परिवार पर वापस'))}`);
 try{
  const info=await familyCall('task_info',{id:row.id,task_key:row.task_key});
  if(familyCurrent(epoch)&&utilitySameOwner(owner))$('familyAttribution').textContent=row.direction==='sent'?familyText('You set this reminder.','यह रिमाइंडर आपने लगाया।'):familyText(`Set by ${info.set_by}`,`यह रिमाइंडर ${info.set_by} ने लगाया।`);
 }catch(e){if(familyCurrent(epoch))familyMessage(familyError(e));}
}
function familyConfirm(en,hi){return window.confirm(familyText(en,hi));}
function familyReschedule(row){
 if(!row||row.direction!=='sent'||row.status!=='active'||!utilitySameOwner(familyRowsOwner)||!Number.isSafeInteger(row.revision))return;
 const owner=utilityOwner(),zone=Intl.DateTimeFormat().resolvedOptions().timeZone||'UTC';
 const epoch=familySheet(familyText('Reschedule reminder','रिमाइंडर का समय बदलें'),`<form id="familyReschedule"><strong>${esc(row.title)}</strong><label>${esc(familyText('New date and time','नई तारीख और समय'))}<input id="familyNewDue" type="datetime-local" required><span class="small">${esc(zone)}</span></label><button class="btn primary" type="submit">${esc(familyText('Save time','समय सहेजें'))}</button></form>`);
 $('familyReschedule').onsubmit=async e=>{e.preventDefault();if(!familyCurrent(epoch)||!utilitySameOwner(owner))return;const b=e.submitter||e.currentTarget.querySelector('button');b.disabled=true;
  try{const wall=$('familyNewDue').value,due=new Date(wall);if(Number.isNaN(due.getTime())||due.getTime()<=Date.now())throw new Error('invalid');
   const local=new Date(due.getTime()-due.getTimezoneOffset()*60000).toISOString().slice(0,16);
   const fold=[-120,-90,-60,-30,30,60,90,120].some(n=>{const alt=new Date(due.getTime()+n*60000);return new Date(alt.getTime()-alt.getTimezoneOffset()*60000).toISOString().slice(0,16)===wall;});
   if(local!==wall||fold)throw new Error('invalid');
   await familyCall('reschedule',{id:row.id,task_key:row.task_key,revision:row.revision,due_at:due.toISOString(),time_zone:zone});if(familyCurrent(epoch)&&utilitySameOwner(owner))await familyHome();
  }catch(e){if(familyCurrent(epoch))familyMessage(familyError(e));}finally{b.disabled=false;}
 };
}
async function handleFamilyButton(btn){
 if((!utilitySameOwner(familyScopeOwner)||familyScopeBinding!==familyBinding())){await familyHome();return;}
 const owner=utilityOwner(),act=btn.dataset.familyAction,i=Number(btn.dataset.familyIndex),g=familyGroups.find(it=>it.id===familyGroupId),person=familyPeople[i];
 const epoch=familyScreen;
 if(act==='push-on'||act==='push-off'){RemindNative.familyPushEnable?.(act==='push-on',owner,familyBinding());return;}
 if(act==='copy-code'){
  const field=$('selectedFamilyCode'),status=$('familyCodeStatus');if(!field||!familyCurrent(epoch))return;
  field.focus();field.select();let copied=false;
  try{copied=document.execCommand('copy');}catch{}
  if(status)status.textContent=copied?familyText('Family code copied.','कोड कॉपी हो गया।'):familyText('Code selected. Copy it to share.','कोड चुन लिया गया है।');
  return;
 }
 if(act==='rotate-code')return showFamilyCode(familyGroupId,epoch,true);
 if(act==='inbox-received'||act==='inbox-sent'){
  familyInboxMode=act.slice(6);
  const slot=$('familyInboxSlot');
  if(slot){slot.innerHTML=familyInboxMarkup();slot.querySelector('[aria-pressed=true]')?.focus({preventScroll:true});}
  return;
 }
 if(act==='refresh')return familyHome();
 if(act==='group')return familyGroup(familyGroups[i]);
 if(['create','join','compose'].includes(act))return familyForm(act,i);
 if(act==='info')return familyInfo(familyRows[i]);
 if(act==='reschedule')return familyReschedule(familyRows[i]);
 if(act==='leave'&&(!g||g.owner||!familyConfirm('Leave this family? Active family reminders will be cancelled.','इस परिवार को छोड़ें? सक्रिय पारिवारिक रिमाइंडर रद्द हो जाएँगे।')))return;
 if(act==='remove_member'&&(!g?.owner||!person||!familyConfirm('Remove this member and cancel their active family reminders?','इस सदस्य को हटाएँ और उनके सक्रिय रिमाइंडर रद्द करें?')))return;
 if(act==='allow'&&(!person||!g||!familyConfirm('Allow this person to assign reminders to you?','इस सदस्य को आपको रिमाइंडर देने की अनुमति दें?')))return;
 if(act==='revoke'&&(!person||!g||!familyConfirm('Stop assignments from this person and cancel their active reminders to you?','इस सदस्य के नए और सक्रिय रिमाइंडर रोकें?')))return;
 btn.disabled=true;
 try{
  if(!familyCurrent(epoch)||!utilitySameOwner(owner))return;
  if(act==='allow'||act==='revoke'||act==='remove_member'){
   await familyCall(act,{group_id:g.id,member_id:person.id});if(familyCurrent(epoch))await familyGroup(g);
  }else if(act==='leave'){
   await familyCall(act,{group_id:g.id});if(familyCurrent(epoch))await familyHome();
  }else if(['done','decline','cancel'].includes(act)){
   if(!utilitySameOwner(familyRowsOwner))throw new Error('unauthorized');const row=familyRows[i];if(!row||row.status!=='active'||(act==='cancel'?row.direction!=='sent':row.direction!=='received'))throw new Error('invalid');
   if(!Number.isSafeInteger(row.revision)||row.revision<1)throw new Error('invalid');
   await familyCall(act,{id:row.id,task_key:row.task_key,revision:row.revision});if(familyCurrent(epoch))await familyHome();
  }
 }catch(e){if(familyCurrent(epoch))familyMessage(familyError(e));}finally{btn.disabled=false;}
}
// Native notification taps contain a validated, account-bound cached occurrence, not a task chosen by index.
window.familyOpenFromNative=async()=>{
 let cached;try{const raw=window.RemindNative?.takeFamilyTarget?.();if(!raw)return;cached=JSON.parse(raw);}catch{return;}
 const owner=utilityOwner();if(!owner||!/^([0-9a-f]{64})$/.test(cached.task_key||''))return;
 const epoch=familySheet(familyText('Family reminder','परिवार रिमाइंडर'),`<strong dir="auto">${esc(cached.title)}</strong><p>${esc(familyDate(cached))}</p><p class="small">${esc(familyText('Checking the latest reminder status…','रिमाइंडर की नवीनतम स्थिति जाँची जा रही है…'))}</p>${familyButton('refresh',familyText('Back to Family','परिवार पर वापस'))}`);
 try{
  const rows=await familyCall('get_task',{id:cached.id,task_key:cached.task_key});if(!familyCurrent(epoch)||!utilitySameOwner(owner))return;
  const exact=Array.isArray(rows)&&rows.find(r=>r.id===cached.id&&r.task_key===cached.task_key&&r.direction==='received');
  if(!exact){familySheet(familyText('Family reminder','परिवार रिमाइंडर'),`<p>${esc(familyText('This reminder is no longer available.','यह रिमाइंडर अब उपलब्ध नहीं है।'))}</p>${familyButton('refresh',familyText('Back to Family','परिवार पर वापस'))}`);return;}
  familyRows=rows;familyRowsOwner=owner;await familyInfo(exact);
 }catch(e){if(familyCurrent(epoch)&&utilitySameOwner(owner))familyMessage(familyText('Offline or syncing. This is the last saved reminder; refresh when connected.','ऑफ़लाइन या सिंक जारी है। कनेक्शन मिलने पर रीफ़्रेश करें।'));}
};
