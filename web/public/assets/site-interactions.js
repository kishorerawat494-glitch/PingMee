(() => {
 const drawer=document.querySelector('[data-nav-drawer]');
 if(drawer){
  const trigger=drawer.querySelector('summary');
  drawer.addEventListener('keydown',event=>{
   if(event.key==='Escape' && drawer.open){ drawer.open=false; trigger.focus(); }
  });
  document.addEventListener('click',event=>{if(drawer.open&&!drawer.contains(event.target))drawer.open=false;});
  drawer.addEventListener('click',event=>{if(event.target.closest('a')) drawer.open=false;});
  matchMedia('(min-width: 801px)').addEventListener('change',event=>{if(event.matches)drawer.open=false;});
 }
 const focusWaitlist=()=>{
  if(location.hash!=='#early-access')return;
  document.getElementById('launch-email')?.focus({preventScroll:true});
 };
 addEventListener('pageshow',()=>requestAnimationFrame(focusWaitlist));
 addEventListener('hashchange',()=>requestAnimationFrame(focusWaitlist));
 document.querySelectorAll('[data-launch-link="waitlist"]').forEach(link=>{
  link.addEventListener('click',()=>{
   if(location.hash==='#early-access')focusWaitlist();
  });
 });
 const form=document.querySelector('[data-waitlist]');
 if(form){
  const input=form.elements.email, button=form.querySelector('button'), message=form.querySelector('[role="status"]');
  const labels={validEmail:'Enter a valid email address.',saving:'Saving…',notify:button.textContent,joined:'You’re on the list. We’ll email you about the launch.',joinFail:'Couldn’t save your email right now. Please try again.'};
  const m=key=>window.pingmeeLocale?.message(key)??labels[key];
  let submitted=false,current='';
  const paint=()=>{message.textContent=current?m(current):'';button.textContent=m(submitted?'saving':'notify');};
  window.addEventListener('pingmee:locale',paint);
  const show=(key,type='')=>{current=key;message.dataset.state=type;paint();};
  const warn=()=>{input.setAttribute('aria-invalid','true');show('validEmail','error');};
  button.disabled=false;
  input.addEventListener('invalid',warn);
  input.addEventListener('input',()=>{
   if(input.value && !input.validity.valid)warn();
   else {input.removeAttribute('aria-invalid');show('');}
  });
  form.addEventListener('submit',async event=>{
   event.preventDefault();
   if(submitted||!form.reportValidity())return;
   submitted=true;button.disabled=true;form.setAttribute('aria-busy','true');
   show('');
   try{
    const result=await fetch(form.action,{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({email:input.value.trim(),website:form.elements.website.value,locale:window.pingmeeLocale?.code??document.documentElement.lang}),signal:AbortSignal.timeout(12000)});
    const json=await result.json();
    if(!result.ok||json.ok!==true)throw Error();
    form.reset();input.removeAttribute('aria-invalid');show('joined','success');
   }catch{show('joinFail','error');}
   finally{button.disabled=false;submitted=false;paint();form.removeAttribute('aria-busy');}
  });
 }
 document.querySelectorAll('[data-proof-slot]').forEach(slot=>{
  const wrapper=slot.querySelector('[data-proof-media]'), fallback=slot.querySelector('[data-proof-fallback]'), media=wrapper.querySelector('video,img');
  const fail=()=>{wrapper.hidden=true;fallback.hidden=false;};
  media.addEventListener('error',fail);
  if(media instanceof HTMLImageElement && media.complete && !media.naturalWidth)fail();
  if(media instanceof HTMLVideoElement){
   const motion=matchMedia('(prefers-reduced-motion: reduce)');
   const update=()=>{if(motion.matches)media.pause();else media.play().catch(()=>{});};
   update();motion.addEventListener('change',update);
  }
 });
})();
