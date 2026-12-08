const {chromium}=require('playwright'),assert=require('node:assert/strict'),fs=require('node:fs');
(async()=>{
 const b=await chromium.launch({executablePath:process.env.CHROME,args:['--no-sandbox','--disable-gpu','--single-process','--no-zygote']});
 try{
  const p=await b.newPage({viewport:{width:390,height:820},timezoneId:'Asia/Kolkata'}),errors=[];
  await p.clock.setFixedTime(new Date('2026-12-06T08:00:00Z'));
  const html=fs.readFileSync('app/src/main/assets/interface.html','utf8');p.on('pageerror',e=>errors.push(e.message));
  await p.route('https://remindai.invalid/**',r=>r.fulfill({contentType:'text/html',body:html}));
  await p.addInitScript(()=>{
   window.fixture={tasks:[],events:[],checklists:[],notifications:true,exact:true,offlineRelease:true,alarmModeSupported:true,lastSavedAlerts:[],settings:{welcomeSeen:true,uiLocale:'en'}};
   window.writes=[];window.calls=[];window.outcomes=[];
   window.RemindNative={state:()=>JSON.stringify(fixture),screen:()=>{},open:(...args)=>calls.push(args),accountInfo:()=>'{}',supportsVoiceSession:()=>true,write:(action,body)=>{writes.push([action,JSON.parse(body)]);fixture.lastSavedAlerts=outcomes;return '';}};
  });
  await p.goto('https://remindai.invalid/');
  await p.locator('#settingsBtn').click();
  assert.equal(await p.locator('.profile-links').count(),0);
  assert.equal(await p.locator('#profileSettingsToggle').count(),1);
  await p.evaluate(()=>{go('Tasks');openSheet(()=>assistant(false));outcomes=[{id:'7',status:'blocked'}];});
  assert.equal(await p.evaluate(()=>alarmIntent('Set a 6 AM alarm tomorrow')),true);
  assert.equal(await p.evaluate(()=>alarmIntent('Remind me to test my smoke alarm')),false);
  assert.equal(await p.evaluate(()=>alarmIntent('Buy an alarm clock')),false);
  assert.equal(await p.evaluate(()=>alarmIntent('Remind me to set an alarm')),false);
  assert.equal(await p.evaluate(()=>alarmIntent('कल सुबह छह बजे का अलार्म करो')),true);
  assert.equal(await p.evaluate(()=>handlePlanOrAlarm('Set an alarm tomorrow at 6 am',false)),true);
  await p.locator('#confirmSpokenReminder').click();
  assert.equal(await p.evaluate(()=>writes.at(-1)[1].alarmMode),true);
  assert.match(await p.locator('.assistant-result .result-meta').innerText(),/Alert not scheduled: notifications are blocked/);
  await p.locator('.assistant-result [data-native=alert-channel]').click();
  assert.deepEqual(await p.evaluate(()=>calls.at(-1)),['alert-channel','7']);
  await p.evaluate(()=>{closeSheet();openSheet(()=>assistant(false));outcomes=[{id:'8',status:'alarm-clock'},{id:'9',status:'inexact',display:'alarm-channel-low'}];voicePendingBatch={rows:[batchCandidate('Set an alarm tomorrow at 6 am','','',false),batchCandidate('Remind me to call Rahul tomorrow at 10 am','','',false)]};nextVoiceBatch();});
  assert.deepEqual(await p.evaluate(()=>writes.at(-1)[1].rows.map(r=>r.alarmMode)),[true,true]);
  const rows=p.locator('.voice-batch-summary li');
  assert.match(await rows.nth(1).innerText(),/low priority/);
  assert.equal(await p.locator('.voice-batch-summary [data-native=alert-channel]').count(),1);
  assert.match(await rows.nth(0).innerText(),/Alert scheduled\./);
  assert.match(await rows.nth(1).innerText(),/Alert scheduled with approximate timing/);
  await p.evaluate(()=>{closeSheet();openSheet(()=>taskForm({title:'Read book',date:'2026-12-07',time:'12:00'}));outcomes=[{id:'10',status:'failed'}];});
  await p.locator('#reviewForm button[type=submit]').click();
  assert.match(await p.locator('.feedback').innerText(),/Reminder saved\. Alert not scheduled/);
  assert.deepEqual(errors,[]);
  console.log('Spoken single/batch alarm intent, normal reminders, per-item scheduling results, Settings deduplication and native alert route verified.');
 }finally{await b.close();}
})().catch(e=>{console.error(e);process.exitCode=1;});
