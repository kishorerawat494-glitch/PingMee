const {chromium}=require('playwright'),assert=require('node:assert/strict'),fs=require('node:fs');
(async()=>{
 const b=await chromium.launch({executablePath:process.env.CHROME,args:['--no-sandbox','--disable-gpu','--single-process','--no-zygote']});
 try{
 const p=await b.newPage({viewport:{width:+process.env.WIDTH||390,height:690},timezoneId:'Asia/Kolkata'});
 const html=fs.readFileSync('app/src/main/assets/interface.html','utf8'), errors=[],network=[];
 assert(!html.includes('Browser demo · microphone off'));
 p.setDefaultTimeout(4000);p.on('pageerror',e=>errors.push(e.message));
 await p.route('**/*',r=>r.request().url()==='https://remindai.invalid/'?r.fulfill({contentType:'text/html',body:html}):(network.push(r.request().url()),r.abort()));
 await p.clock.setFixedTime(new Date('2026-12-09T08:00:00Z'));
 await p.addInitScript(()=>{
   const state={tasks:[],events:[],checklists:[],notifications:false,exact:false,settings:{uiLocale:'en'},...JSON.parse(localStorage.getItem('tour-state')||'{}'),actionBinding:'guest-fixture'};
   window.fixture=state;window.actions=[];window.saves=[];window.rejectSave=false;
   const persist=()=>localStorage.setItem('tour-state',JSON.stringify(state));
   const open=(kind)=>{
    actions.push(kind);
    if(kind==='notifications'){state.notifications=true;persist();refreshNative();}
    if(kind==='alarms'){state.exact=true;persist();refreshNative();}
   };
   window.RemindNative={accountInfo:()=>JSON.stringify({configured:true,signedIn:false}),state:()=>JSON.stringify(state),screen:()=>{},open,
    utilitySessionLeaseV3:()=>state.actionBinding,
    openBound:(a,v,b)=>{if(b===state.actionBinding)open(a);},
    writeBound:(action,payload,binding)=>{
     if(binding!==state.actionBinding)throw Error('wrong fixture binding');
     const d=JSON.parse(payload);
     if(action==='settings'){state.settings=d;persist();return '';}
     if(action==='save'){
      if(rejectSave)return 'Test: save failed';
      saves.push(d);state.tasks.push({...d,id:'t'+saves.length,status:'pending',done:false});
      state.lastSavedAlerts=[{id:'t'+saves.length,status:state.notifications?'exact':'blocked'}];
      persist();return '';
     }
     return 'Unsupported fixture action.';
    }};
 });
 const click=s=>p.locator(s).click(), step=async i=>assert.equal(await p.getByRole('progressbar').getAttribute('aria-valuenow'),String(i));
 const permissions=()=>p.evaluate(()=>actions.filter(a=>/^(notifications|notifications-first|alarms)$/.test(a)));
 await p.goto('https://remindai.invalid/');await step(1);
 assert.equal(await p.locator('.tour-features li').count(),6);
 await click('#openEmailAccount');await p.locator('[data-stage="6"]').waitFor();await click('[data-intro=back]');await step(1);
 await click('[data-intro=next]');await step(2);assert(!await p.evaluate(()=>actions.includes('voice')));assert.deepEqual(await permissions(),[]);
 await click('[data-intro=tour-mic]');assert(await p.evaluate(()=>actions.includes('voice')));
 await p.evaluate(()=>plannerVoiceStatus('Microphone permission is off.','idle'));await step(2);
 await click('[data-intro=tour-mic]');await p.evaluate(()=>plannerVoiceResult('Call Mum tomorrow at 6 PM','en-IN',true));await step(3);
 assert.equal((await p.locator('#introTask').inputValue()).toLowerCase(),'call mum');assert.equal(await p.locator('[name=date]').inputValue(),'2026-12-10');assert.equal(await p.locator('[name=time]').inputValue(),'18:00');
 assert.deepEqual(await p.evaluate(()=>saves),[]);assert.deepEqual(await permissions(),[]);
 await p.evaluate(()=>window.rejectSave=true);await click('[form=introReminderForm]');await step(3);assert.match(await p.locator('#introError').innerText(),/save failed/);
 await p.evaluate(()=>window.rejectSave=false);await click('[form=introReminderForm]');await step(4);
 assert.equal(await p.evaluate(()=>saves.length),1);assert.equal(await p.evaluate(()=>saves[0].alarmMode),true);assert.deepEqual(await permissions(),[]);
 await click('[data-native=notifications]');await step(4);await click('[data-native=alarms]');await step(4);await click('[data-intro=finish]');
 assert.deepEqual(await permissions(),['notifications','alarms']);
 await p.reload();assert.equal(await p.locator('.tour-review').count(),0);
 await p.evaluate(()=>startIntro(true));await step(1);await click('[data-intro=next]');await click('[data-intro=tour-type]');await step(3);
 assert.equal(await p.locator('[name=time]').inputValue(),'');
 await click('[data-intro=skip]');assert.deepEqual(await permissions(),[]);
 await p.evaluate(()=>{localStorage.removeItem('tour-state');});await p.reload();
 await click('[data-intro=next]');await click('[data-intro=tour-mic]');await click('[data-intro=back]');
 await p.evaluate(()=>plannerVoiceResult('This callback is too late','en-IN',true));await step(1);
 assert.equal(await p.evaluate(()=>fixture.tasks.length),0);
 await click('[data-intro=skip]');assert.deepEqual(await permissions(),[]);
 assert.deepEqual(errors,[]);assert.deepEqual(network,[]);
 console.log('Native tour bridge: four steps, real callback only, captured date/time, reviewed save, permission gating, skip, replay, late callback ignored.');
 }finally{await b.close();}
})().catch(e=>{console.error(e);process.exitCode=1});
