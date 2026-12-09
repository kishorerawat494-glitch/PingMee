const {chromium}=require('playwright'),assert=require('node:assert/strict'),fs=require('node:fs');
(async()=>{
 const b=await chromium.launch({executablePath:process.env.CHROME,args:['--no-sandbox','--disable-gpu','--single-process','--no-zygote']});
 try{
  const p=await b.newPage({viewport:{width:360,height:700},timezoneId:'Asia/Kolkata'}),errors=[],net=[];
  const html=fs.readFileSync('app/src/main/assets/interface.html','utf8');p.on('pageerror',e=>errors.push(e.message));
  await p.route('**/*',r=>r.request().url().startsWith('https://pingmee-test.invalid/')?r.fulfill({body:html,contentType:'text/html'}):(net.push(r.request().url()),r.abort()));
  await p.clock.setFixedTime(new Date('2026-12-06T08:00:00Z'));
  await p.addInitScript(()=>{
   window.calls=[];
   const state={tasks:[],events:[],checklists:[],settings:{uiLocale:'en'},notifications:false,exact:false,offlineRelease:true,actionBinding:'offline-fixture',alarmModeSupported:true,alarmFullScreen:false,
    ...JSON.parse(localStorage.getItem('test-android-store')||'{}')};
   const persist=()=>localStorage.setItem('test-android-store',JSON.stringify(state));
   window.mockState=state;
   window.RemindNative={state:()=>JSON.stringify(state),screen:()=>{},accountInfo:()=>'{"configured":false,"signedIn":false}',pilotEnabled:()=>false,open:a=>calls.push(a),openBound:a=>calls.push(a),utilitySessionLeaseV3:()=> 'offline-fixture',
    writeBound:(a,p)=>{const d=JSON.parse(p);if(a==='settings')state.settings=d;
     if(a==='save')state.tasks.push({...d,id:String(state.tasks.length+1),status:'pending',done:false});
     if(a==='done')state.tasks.find(t=>t.id===d.id).done=true;
     persist();return '';}};
  });
  await p.goto('https://pingmee-test.invalid/');
  await p.locator('.tour-review').waitFor();
  assert.equal(await p.locator('[data-auth-entry]').count(),0);
  await p.locator('[data-intro=skip]').click();
  assert.equal(await p.locator('#phone').getAttribute('data-page'),'Home');
  assert.ok(!await p.evaluate(()=>calls.includes('notifications-first')));
  await p.reload();assert.equal(await p.locator('.tour-review').count(),0);
  await p.evaluate(()=>go('Settings'));
  assert.equal(await p.locator('#testBackgroundAlert,[data-auth-entry],#geminiAuto').count(),0);
  assert.equal(await p.getByText('Gemini assistance',{exact:true}).count(),0);
  await p.evaluate(()=>openSheet(()=>taskForm({title:'Test reminder',date:'2026-12-07',time:'09:00'})));
  assert.equal(await p.locator('#alarmMode').isChecked(),true);
  await p.locator('#alarmMode').check();await p.locator('#reviewForm button[type=submit]').click();
  assert.equal(await p.evaluate(()=>mockState.tasks[0].alarmMode),true);
  await p.reload();assert.equal(await p.locator('.tour-review').count(),0);
  assert.equal(await p.evaluate(()=>mockState.tasks.length),1);
  await p.evaluate(()=>localStorage.removeItem('test-android-store'));await p.reload();
  await p.getByRole('heading',{name:'Say it. We’ll remind you.'}).waitFor();
  assert.equal(await p.getByRole('progressbar').getAttribute('aria-valuenow'),'1');
  await p.locator('[data-intro=next]').click();
  await p.locator('[data-intro=tour-type]').click();
  await p.getByRole('heading',{name:'Your words, one clear reminder'}).waitFor();
  assert.equal(await p.getByRole('progressbar').getAttribute('aria-valuenow'),'3');
  await p.locator('#introTask').fill('Read a book');
  await p.locator('#introReminderForm [name=date]').fill('2026-12-07');
  await p.locator('#introReminderForm [name=time]').fill('18:00');
  await p.locator('[form=introReminderForm]').click();
  assert.equal(await p.getByRole('progressbar').getAttribute('aria-valuenow'),'4');
  assert.ok(await p.locator('[data-native=notifications]').last().isVisible());
  assert.ok(!await p.evaluate(()=>calls.includes('notifications-first')));
  await p.locator('[data-intro=finish]').click();
  assert.equal(await p.locator('#phone').getAttribute('data-page'),'Home');
  assert.equal(await p.evaluate(()=>mockState.tasks[0].title),'Read a book');
  assert.deepEqual(net,[]);assert.deepEqual(errors,[]);
 }finally{await b.close();}
})().then(()=>console.log('Offline candidate: first-use prompt, no sign-in/online/demo controls, once-only welcome, local save and reload, optional Alarm mode.')).catch(e=>{console.error(e);process.exitCode=1});
