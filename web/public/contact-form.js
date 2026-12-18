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
 const setRequired=(field,text)=>field.setCustomValidity(field.value.trim() ? '' : text);
 for (const field of [name,message]) field.addEventListener('input',()=>field.setCustomValidity(''));
 let pending=false;
 form.addEventListener('submit',async event=>{
  event.preventDefault();
  if (pending) return;
  status.textContent='';
  error.textContent='';
  setRequired(name,'Enter your name.');
  setRequired(message,'Enter your message.');
  if (!form.reportValidity()) return;
  const data=new FormData(form);
  const payload=Object.fromEntries(['name','email','topic','message','website'].map(key=>[key,String(data.get(key)||'').trim()]));
  pending=true;
  button.disabled=true;
  button.textContent='Sending…';
  form.setAttribute('aria-busy','true');
  const controls=Array.from(form.querySelectorAll('input,select,textarea'));
  for (const control of controls) control.disabled=true;
  const controller=new AbortController();
  const timer=setTimeout(()=>controller.abort(),12000);
  let announcement;
  try {
   const response=await fetch(form.action,{method:'POST',headers:{'Content-Type':'application/json','Accept':'application/json',Authorization:'Bearer '+form.dataset.formKey,apikey:form.dataset.formKey},body:JSON.stringify(payload),signal:controller.signal});
   const result=await response.json().catch(()=>null);
   if (!response.ok||result?.ok!==true){
    if(response.status===429) announcement='Too many attempts. Please wait and try again, or use the email links on this page.';
    else if(response.status===400||response.status===422) announcement='Check your details and try again, or use the email links on this page.';
    else announcement='We couldn’t confirm your message was sent. Try again or use the email links on this page.';
   } else {
    form.reset();
   }
  } catch {
   announcement='We couldn’t confirm your message was sent. Check your connection or use the email links on this page.';
  } finally {
   clearTimeout(timer);
   pending=false;
   form.removeAttribute('aria-busy');
   for (const control of controls) control.disabled=false;
   button.disabled=false;
   button.textContent='Send message';
   // Restore keyboard position only if disabling the controls dropped focus.
   if (document.activeElement===document.body) button.focus({preventScroll:true});
  }
  if(announcement) error.textContent=announcement;
  else status.textContent='Message received. Thanks for getting in touch.';
 });
 button.disabled=false;
})();
