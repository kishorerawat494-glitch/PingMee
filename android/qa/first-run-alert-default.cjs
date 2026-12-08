const {chromium}=require('playwright'),assert=require('node:assert/strict'),fs=require('node:fs');
(async()=>{
 const b=await chromium.launch({executablePath:process.env.CHROME,args:['--no-sandbox','--disable-gpu','--single-process','--no-zygote']});
 try{
 const p=await b.newPage({viewport:{width:+process.env.WIDTH||390,height:690},timezoneId:'Asia/Kolkata'});
 p.setDefaultTimeout(4000);
 const html=fs.readFileSync('app/src/main/assets/interface.html','utf8'), errors=[], network=[];
 p.on('pageerror',e=>errors.push(e.message));
 await p.route('**/*',r=>r.request().url()==='https://remindai.invalid/'?r.fulfill({contentType:'text/html',body:html}):(network.push(r.request().url()),r.abort()));
 await p.clock.setFixedTime(new Date('2026-12-06T08:00:00Z'));
 await p.addInitScript(()=>{
   const saved=JSON.parse(localStorage.getItem('pingmee-test-state')||'{}');
   const state={tasks:[],events:[],checklists:[],notifications:false,exact:false,marketLanguage:'hi',marketRegion:'IN',marketNeedsChoice:true,settings:{},...saved};
   window.fixture=state;window.actions=[];window.saves=[];window.rejectSave=false;
   const persist=()=>localStorage.setItem('pingmee-test-state',JSON.stringify(state));
   window.RemindNative={
     accountInfo:()=>JSON.stringify({signedIn:sessionStorage.getItem('signed-in-fixture')==='yes'}),
     state:()=>JSON.stringify(state),screen:()=>{},pilotEnabled:()=>false,
     open:(kind,)=>{
       actions.push(kind);
       if(kind==='notifications'){state.notifications=true;persist();refreshNative();}
       if(kind==='alarms'){state.exact=true;persist();refreshNative();}
     },
     write:(action,payload)=>{
       const d=JSON.parse(payload);
       if(action==='settings'){state.settings=d;persist();return '';}
       if(action==='save'){
         if(rejectSave)return 'Test: save failed';
         saves.push(d);state.tasks.push({...d,id:'t'+saves.length,status:'pending',done:false});persist();return '';
       }
       return 'Unsupported test action.';
     }
   };
 });
 const click=s=>p.locator(s).click(), step=async i=>assert.equal(await p.locator('.intro-progress').getAttribute('data-journey-step'),String(i));
 const snap=async n=>{if(process.env.SHOTS)await p.screenshot({path:process.env.SHOTS+'/'+n+'.png'});};
 await p.goto('https://remindai.invalid/');assert.equal(await p.title(),'PingMee');await step(1);
 await snap('01-Welcome');
 assert.equal(await p.locator('[data-intro=account]').count(),0);await step(1);
 assert.equal(await p.evaluate(()=>fixture.settings.welcomeSeen),undefined);
 assert.deepEqual(await p.evaluate(()=>actions.filter(a=>a==='voice'||a==='notifications'||a==='alarms')),[]);
 await click('[data-intro=next]');await step(5);
 assert.equal(await p.locator('.intro-tour-cards article').count(),3);
 await click('[data-intro=next]');await step(3);
 assert.equal(await p.locator('#introTask').inputValue(),'');
 await click('[data-intro=mic]');assert.equal(await p.evaluate(()=>actions.includes('voice')),true);
 await p.evaluate(()=>window.plannerVoiceResult('पार्सल लेना है','hi-IN',true));
 assert.equal(await p.locator('#introTask').inputValue(),'पार्सल लेना है');
 await click('[data-intro=back]');await step(5);await click('[data-intro=next]');await step(3);
 assert.equal(await p.locator('#introTask').inputValue(),'पार्सल लेना है');await snap('02-First-Reminder');
 assert.equal(await p.locator('#introNotifications').count(),0);
 await p.evaluate(()=>window.rejectSave=true);await click('[form=introReminderForm]');await step(3);assert.match(await p.locator('#introError').innerText(),/save failed/);
 await p.evaluate(()=>window.rejectSave=false);await click('[form=introReminderForm]');await step(4);
 assert.equal(await p.evaluate(()=>actions.filter(a=>a==='notifications-first').length),1);
 assert.equal(await p.evaluate(()=>fixture.notifications),false); // Dismissing/deny never grants it.

 assert.equal(await p.evaluate(()=>saves.length),1);assert.equal(await p.evaluate(()=>fixture.tasks.length),1);await snap('03-Reminder-Saved');
 await click('#introNotifications');await step(4);assert.equal(await p.locator('#introNotifications').count(),0);assert.equal(await p.evaluate(()=>fixture.notifications),true);
 await click('[data-native=alarms]');await step(4);assert.equal(await p.evaluate(()=>fixture.exact),true);
 assert.equal(await p.locator('[data-intro=account], #demoAccount').count(),0);
 await step(4);assert.equal(await p.evaluate(()=>saves.length),1);
 await click('[data-intro=finish]');assert.equal(await p.locator('#phone').getAttribute('data-page'),'Home');
 assert.equal(await p.evaluate(()=>actions.filter(a=>a==='notifications-first').length),1);

 assert.equal(await p.evaluate(()=>fixture.settings.profileCountry),'');assert.equal(await p.evaluate(()=>fixture.settings.uiLocale),'auto');
 await p.evaluate(()=>startIntro(true));await click('[data-intro=next]');await click('[data-intro=next]');await step(3);assert.equal(await p.locator('#introCountry').count(),0);await click('[data-intro=skip]');
 await click('#settingsBtn');assert.equal(await p.locator('#phone').getAttribute('data-page'),'Profile');await snap('05-Demo-Profile');
 await p.reload();await step(1);
 assert.equal(await p.locator('.intro-progress').isHidden(),true);
 assert.equal(await p.locator('.intro-actions [data-intro=skip]').count(),1);
 await click('.intro-actions [data-intro=skip]');
 await p.evaluate(()=>window.refreshNative());assert.equal(await p.locator('.intro-screen').count(),0);
 await p.evaluate(()=>sessionStorage.setItem('signed-in-fixture','yes'));await p.reload();
 assert.equal(await p.locator('.intro-screen').count(),0);
 await p.evaluate(()=>sessionStorage.removeItem('signed-in-fixture'));
 await click('#settingsBtn');
 assert.equal(await p.locator('#openDemoAccount, #demoAccount').count(),0);assert.equal(await p.evaluate(()=>fixture.tasks.length),1);
 await click('#backProfile');assert.equal(await p.locator('#phone').getAttribute('data-page'),'Home');
 await p.evaluate(()=>localStorage.removeItem('pingmee-test-state'));await p.reload();await step(1);await click('[data-intro=skip]');
 assert.equal(await p.evaluate(()=>actions.filter(a=>a==='notifications-first').length),1);

 assert.equal(await p.locator('#phone').getAttribute('data-page'),'Home');assert.equal(await p.evaluate(()=>fixture.tasks.length),0);
 await click('#settingsBtn');await click('#brandHome');assert.equal(await p.locator('#phone').getAttribute('data-page'),'Home');
 assert.deepEqual(errors,[]);assert.deepEqual(network,[]);
 console.log('Completed native-bridge journey: branded welcome, locale/RTL, editable example, back, save failure and success, alert settings only after save, no demo sign-in, persistence and guest skip, no network.');
 }finally{await b.close()}
})().catch(e=>{console.error(e);process.exitCode=1});
