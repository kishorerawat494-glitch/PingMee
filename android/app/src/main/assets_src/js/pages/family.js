function familyCall(action,args={}){
 return new Promise((resolve,reject)=>{
  const tag=++familyTag;
  const timer=setTimeout(()=>{familyPending.delete(tag);reject(new Error('unavailable'));},22000);
  familyPending.set(tag,{resolve,reject,timer});
  RemindNative.familyCall(tag,action,JSON.stringify(args));
 });
}
const familyText=(en,hi)=>rcopy(en,hi);
const familyButton=(act,label,i='',cls='soft')=>`<button type="button" class="btn ${cls}" data-family-action="${act}" data-family-index="${i}">${esc(label)}</button>`;
function familyAvailable(){try{return !!window.RemindNative?.familyConfigured?.();}catch{return false;}}
let familyScreen=0,familyGroups=[],familyRows=[],familyPeople=[],familyGroupId='';
const familyError=e=>({
 denied:familyText('This family action is no longer allowed.','अब यह पारिवारिक कार्रवाई उपलब्ध नहीं है।'),
 unauthorized:familyText('Sign in to use Family.','Family इस्तेमाल करने के लिए लॉग इन करें।'),
 invalid:familyText('Check the information and try again.','जानकारी जाँचकर फिर कोशिश करें।')
})[e?.message]||familyText('Could not connect. Try again.','कनेक्शन नहीं हुआ। फिर कोशिश करें।');
function familySheet(title,inner){
 sheetHtml(esc(title),`<div class="family-panel">${inner}<p id="familyMessage" class="message" role="status"></p></div>`);
 return ++familyScreen;
}
function familyLoadError(title,error,retry){
 const message=familyError(error);
 const controls=error?.message==='unauthorized'
  ?`<button type="button" class="btn primary" data-auth-entry="signin">${esc(familyText('Sign in','लॉग इन करें'))}</button>`
  :`<button type="button" class="btn primary" id="retryFamilyLoad">${esc(familyText('Try again','फिर कोशिश करें'))}</button>`;
 familySheet(title,`<section class="pcard family-load-error"><h3>${esc(familyText('Family couldn’t load','परिवार की जानकारी नहीं खुली'))}</h3>
 <p class="small" role="alert">${esc(message)}</p>${controls}</section>`);
 if($('retryFamilyLoad'))$('retryFamilyLoad').onclick=retry;
}
function familyCurrent(epoch){return epoch===familyScreen&&!!$('familyMessage')&&!$('sheet').hidden;}
function familyMessage(text){if($('familyMessage'))$('familyMessage').textContent=text;}
function familyDate(row){
 try{return new Intl.DateTimeFormat(displayLocale(),{dateStyle:'medium',timeStyle:'short',timeZone:row.time_zone}).format(new Date(row.due_at))+' · '+row.time_zone;}
 catch{return '';}
}
function familyTaskCard(row,i){
 const title=esc(row.title), notes=row.notes?`<p dir="auto" class="small">${esc(row.notes)}</p>`:'';
 const status={sync_pending:'Sync pending',scheduled:'Reminder set',alerts_off:'Alerts off',overdue:'Overdue'}[row.delivery]||'';
 const badge=row.direction==='sent'?`<p class="small">${esc(row.status==='active'?status:row.status[0].toUpperCase()+row.status.slice(1))}</p>`:'';
 return `<article class="pcard family-card"><strong dir="auto">${title}</strong><p class="small">${esc(familyDate(row))}</p>${notes}${badge}
 ${familyButton('info',familyText('Task info','टास्क की जानकारी'),i)}</article>`;
}
async function familyHome(target=''){
 const title=familyText('Family','परिवार');
 const epoch=familySheet(title,`<p class="small">${esc(familyText('Loading…','लोड हो रहा है…'))}</p>`);
 try{
  const [groups,rows]=await Promise.all([familyCall('list_groups'),familyCall('list_tasks')]);
  if(!familyCurrent(epoch))return;
  familyGroups=groups;familyRows=rows;
  if(typeof target==='string'&&target){
   const row=rows.find(r=>r.direction==='received'&&r.task_key===target);
   if(row)return familyInfo(row);
  }
  const incoming=rows.map((r,i)=>r.direction==='received'&&r.status==='active'?familyTaskCard(r,i):'').join('');
  const sent=rows.map((r,i)=>r.direction==='sent'?familyTaskCard(r,i):'').join('');
  familySheet(title,`<section><h3>${esc(familyText('Your families','आपके परिवार'))}</h3>
  ${groups.map((g,i)=>`<article class="pcard family-card"><strong dir="auto">${esc(g.label)}</strong>
    <div class="family-actions">${g.owner?familyButton('add-members',familyText('Add members','सदस्य जोड़ें'),i,'primary'):''}
    ${familyButton('group',familyText('View members','सदस्य देखें'),i)}</div></article>`).join('')||`<p class="small">${esc(familyText('Create a family to invite people, or join with an invite code.','लोगों को जोड़ने के लिए परिवार बनाएँ या कोड से जुड़ें।'))}</p>`}
  <div class="family-actions">${familyButton('create',groups.length?familyText('Create another family','और परिवार बनाएँ'):familyText('Create family','परिवार बनाएँ'))}${familyButton('join',familyText('Join family','परिवार से जुड़ें'))}</div></section>
  <section><h3>${esc(familyText('Received','मिले हुए टास्क'))}</h3>${incoming||`<p class="small">${esc(familyText('No tasks assigned to you.','आपको कोई टास्क नहीं दिया गया है।'))}</p>`}</section>
  ${sent?`<section><h3>${esc(familyText('Sent','भेजे हुए टास्क'))}</h3>${sent}</section>`:''}
  ${familyButton('refresh',familyText('Refresh','रीफ़्रेश करें'))}`);
 }catch(e){if(familyCurrent(epoch))familyLoadError(title,e,familyHome);}
}
async function familyGroup(g,inviteFirst=false){
 if(!g)return;
 familyGroupId=g.id;
 const epoch=familySheet(g.label,familyButton('refresh',familyText('Back to Family','परिवार पर वापस')));
 try{
  const people=await familyCall('members',{group_id:g.id});
  if(!familyCurrent(epoch))return;
  familyPeople=people;
  familySheet(g.label,`${familyButton('refresh',familyText('Back to Family','परिवार पर वापस'))}
    ${g.owner?`<section id="familyAddMembers"><h3>${esc(familyText('Add members','सदस्य जोड़ें'))}</h3>
      <p class="small">${esc(familyText('Generate an invite code, then share it with the person you want to add.','कोड बनाएँ और जिसे जोड़ना है उसे भेजें।'))}</p>
      ${familyButton('invite',familyText('Generate invite code','निमंत्रण कोड बनाएँ'))}
      <div id="familyInvite"></div></section>`:''}
    ${people.map((p,i)=>`<article class="pcard family-card"><strong dir="auto">${esc(p.display_name)}</strong><div class="family-actions">
      ${familyButton(p.can_assign_to_me?'revoke':'allow',p.can_assign_to_me?familyText('Stop assignments','असाइनमेंट रोकें'):familyText('Allow assignments','असाइन करने दें'),i)}
      ${p.i_can_assign?familyButton('compose',familyText('Assign a reminder','रिमाइंडर दें'),i,'primary'):''}</div></article>`).join('')}`);
  if(inviteFirst)$('familyAddMembers')?.querySelector('button')?.focus();
 }catch(e){if(familyCurrent(epoch))familyLoadError(g.label,e,()=>familyGroup(g,inviteFirst));}
}
function familyForm(mode,i){
 const person=familyPeople[i], title=mode==='compose'?familyText('Assign a reminder','रिमाइंडर दें'):mode==='create'?familyText('Create family','परिवार बनाएँ'):familyText('Join family','परिवार से जुड़ें');
 const label=mode==='join'?familyText('Invite code','निमंत्रण कोड'):mode==='create'?familyText('Family name','परिवार का नाम'):familyText('Reminder title','रिमाइंडर का नाम');
 const zone=Intl.DateTimeFormat().resolvedOptions().timeZone||'UTC';
 const epoch=familySheet(title,`<form id="familyForm" autocomplete="off">
 ${person&&mode==='compose'?`<p class="small">${esc(person.display_name)}</p>`:''}
 <label>${esc(label)}<input id="familyTitle" maxlength="${mode==='join'?8:mode==='create'?50:120}" required dir="auto"></label>
 ${mode==='compose'?`<label>${esc(familyText('Date and time','तारीख और समय'))}<input id="familyDue" type="datetime-local" required><span class="small">${esc(zone)}</span></label><label>${esc(familyText('Notes (optional)','नोट्स (वैकल्पिक)'))}<textarea id="familyNotes" maxlength="1000" dir="auto"></textarea></label>`:''}
 <button class="btn primary" type="submit">${esc(title)}</button></form>`);
 let id=null;
 $('familyForm').onsubmit=async e=>{
  e.preventDefault();const btn=e.submitter||e.currentTarget.querySelector('button'), input=$('familyTitle').value.trim();
  if(!input)return;
  btn.disabled=true;familyMessage('');
  try{
   if(mode==='compose'){
    const wall=$('familyDue').value, due=new Date(wall);
    if(Number.isNaN(due.getTime()))throw new Error('invalid');
    const localDate=new Date(due.getTime()-due.getTimezoneOffset()*60000).toISOString().slice(0,16);
    const offsetsHaveFold=[-120,-90,-60,-30,30,60,90,120].some(n=>{const alt=new Date(due.getTime()+n*60000);return (new Date(alt.getTime()-alt.getTimezoneOffset()*60000)).toISOString().slice(0,16)===wall;});
    if(localDate!==wall||offsetsHaveFold||due.getTime()<=Date.now())throw new Error('invalid');
    id=id||crypto.randomUUID();
    await familyCall('assign',{group_id:familyGroupId,member_id:person.id,id,title:input,notes:$('familyNotes').value,kind:'reminder',due_at:due.toISOString(),time_zone:zone});
   }else if(mode==='create')await familyCall('create_group',{label:input});
   else {
    const joined=await familyCall('join',{token:input});
    if(!joined?.ok){
     if(familyCurrent(epoch))familyMessage(joined?.reason==='try_later'?familyText('Too many tries. Try again in 15 minutes.','बहुत बार कोशिश हुई। 15 मिनट बाद फिर कोशिश करें।'):familyText('This invite code is invalid, expired, or already used.','यह कोड गलत, समाप्त या पहले से इस्तेमाल किया हुआ है।'));
     btn.disabled=false;
     return;
    }
   }
   if(familyCurrent(epoch))await familyHome();
  }catch(e){if(familyCurrent(epoch)){familyMessage(familyError(e));btn.disabled=false;}}
 };
}
async function familyInfo(row){
 if(!row)return;
 const epoch=familySheet(familyText('Task info','टास्क की जानकारी'),`<div id="familyAttribution"></div><strong dir="auto">${esc(row.title)}</strong><p>${esc(familyDate(row))}</p>
  ${row.status!=='active'?'':row.direction==='received'?familyButton('done',familyText('Done','पूरा हुआ'),familyRows.indexOf(row),'primary')+familyButton('decline',familyText('Decline','अस्वीकार करें'),familyRows.indexOf(row)):familyButton('cancel',familyText('Cancel reminder','रिमाइंडर रद्द करें'),familyRows.indexOf(row))}
  ${familyButton('refresh',familyText('Back to Family','परिवार पर वापस'))}`);
 try{
  const info=await familyCall('task_info',{id:row.id,task_key:row.task_key});
  if(familyCurrent(epoch))$('familyAttribution').textContent=row.direction==='sent'?familyText('You set this reminder.','यह रिमाइंडर आपने लगाया।'):familyText(`Set by ${info.set_by}`,`यह रिमाइंडर ${info.set_by} ने लगाया।`);
 }catch(e){if(familyCurrent(epoch))familyMessage(familyError(e));}
}
async function handleFamilyButton(btn){
 const act=btn.dataset.familyAction,i=Number(btn.dataset.familyIndex),g=familyGroups.find(it=>it.id===familyGroupId);
 const epoch=familyScreen;
 if(act==='refresh')return familyHome();
 if(act==='group'||act==='add-members')return familyGroup(familyGroups[i],act==='add-members');
 if(['create','join','compose'].includes(act))return familyForm(act,i);
 if(act==='info')return familyInfo(familyRows[i]);
 btn.disabled=true;
 try{
  if(act==='invite'){
   const inv=await familyCall('invite',{group_id:familyGroupId});
   if(!inv?.ok||!inv.token){
    if(familyCurrent(epoch))familyMessage(familyText('Could not create another invite. Try again later.','अभी नया निमंत्रण नहीं बन सका। बाद में फिर कोशिश करें।'));
    return;
   }
   if(familyCurrent(epoch)&&$('familyInvite'))$('familyInvite').innerHTML=`<label>${esc(familyText('Invite code · valid for 24 hours','निमंत्रण कोड · 24 घंटे तक मान्य'))}<input readonly dir="ltr" value="${esc(inv.token)}"></label>`;
  }else if(act==='allow'||act==='revoke'){
   await familyCall(act,{group_id:familyGroupId,member_id:familyPeople[i].id});
   if(familyCurrent(epoch))await familyGroup(g);
  }else{
   const row=familyRows[i];await familyCall(act,{id:row.id,task_key:row.task_key});
   if(familyCurrent(epoch))await familyHome();
  }
 }catch(e){if(familyCurrent(epoch))familyMessage(familyError(e));}
 finally{btn.disabled=false;}
}
