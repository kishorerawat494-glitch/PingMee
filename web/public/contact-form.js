(() => {
 'use strict';
 const form=document.querySelector('[data-pingmee-contact]');
 if (!(form instanceof HTMLFormElement)) return;
 const button=form.querySelector('button[type="submit"]');
 const status=form.querySelector('[data-contact-status]');
 const error=form.querySelector('[data-contact-error]');
 if (!button||!status||!error) return;
 const name=form.elements.namedItem('name');
 const message=form.elements.namedItem('message');
 const labels={
  enterName:'Enter your name.',enterMessage:'Enter your message.',sending:'Sending…',contactSubmit:'Send message',
  contactRate:'Too many attempts. Please wait and try again, or use the email links on this page.',
  contactValidate:'Check your details and try again, or use the email links on this page.',
  contactFail:'We couldn’t confirm your message was sent. Try again or use the email links on this page.',
  contactOffline:'We couldn’t confirm your message was sent. Check your connection or use the email links on this page.',
  contactSuccess:'Message received. Thanks for getting in touch.',
 };
 const m=key=>window.pingmeeLocale?.message(key)??labels[key];
 let current='';
 function paint(){
  button.textContent=m(pending?'sending':'contactSubmit');
  status.textContent=current==='contactSuccess'?m(current):'';
  error.textContent=current&&current!=='contactSuccess'?m(current):'';
 }
 const setRequired=(field,text)=>field.setCustomValidity(field.value.trim() ? '' : text);
 for (const field of [name,message]) field.addEventListener('input',()=>field.setCustomValidity(''));
 let pending=false;
 form.addEventListener('submit',async event=>{
  event.preventDefault();
  if (pending) return;
  current='';paint();
  setRequired(name,m('enterName'));
  setRequired(message,m('enterMessage'));
  if (!form.reportValidity()) return;
  const data=new FormData(form);
  const payload=Object.fromEntries(['name','email','topic','message','website'].map(key=>[key,String(data.get(key)||'').trim()]));
  payload.locale=window.pingmeeLocale?.code??document.documentElement.lang;
  pending=true;
  button.disabled=true;paint();
  form.setAttribute('aria-busy','true');
  const controls=Array.from(form.querySelectorAll('input,select,textarea'));
  for (const control of controls) control.disabled=true;
  const controller=new AbortController();
  const timer=setTimeout(()=>controller.abort(),12000);
  let announcement;
  try {
   const response=await fetch(form.action,{method:'POST',headers:{'Content-Type':'application/json','Accept':'application/json'},body:JSON.stringify(payload),signal:controller.signal});
   const result=await response.json().catch(()=>null);
   if (!response.ok||result?.ok!==true){
    if(response.status===429) announcement='contactRate';
    else if([400,422].includes(response.status)) announcement='contactValidate';
    else announcement='contactFail';
   } else {
    form.reset();
   }
  } catch {
   announcement='contactOffline';
  } finally {
   clearTimeout(timer);
   pending=false;
   form.removeAttribute('aria-busy');
   for (const control of controls) control.disabled=false;
   button.disabled=false;
   // Restore keyboard position only if disabling the controls dropped focus.
   if (document.activeElement===document.body) button.focus({preventScroll:true});
  }
  current=announcement||'contactSuccess';paint();
 });
 button.disabled=false;
 window.addEventListener('pingmee:locale',()=>{name.setCustomValidity('');message.setCustomValidity('');paint();});
})();
