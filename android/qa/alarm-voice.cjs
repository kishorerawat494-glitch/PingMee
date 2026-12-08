const {chromium}=require('playwright'),assert=require('node:assert/strict'),fs=require('node:fs');
(async()=>{
 const b=await chromium.launch({executablePath:process.env.CHROME,args:['--no-sandbox','--disable-gpu','--single-process','--no-zygote']});
 try{
  const p=await b.newPage({viewport:{width:390,height:820},timezoneId:'Asia/Kolkata'}),errors=[];
  const html=fs.readFileSync('app/src/main/assets/interface.html','utf8');p.on('pageerror',e=>errors.push(e.message));
  await p.clock.setFixedTime(new Date('2026-12-06T08:00:00Z'));
  await p.route('https://remindai.invalid/**',r=>r.fulfill({contentType:'text/html',body:html}));
  await p.addInitScript(()=>{
   window.writes=[];window.calls=[];
   window.fixture={tasks:[],events:[],checklists:[],notifications:true,exact:true,alarmModeSupported:true,alarmVoiceAvailable:true,alarmFullScreen:false,settings:{welcomeSeen:true,uiLocale:'en'}};
   window.RemindNative={state:()=>JSON.stringify(fixture),open:x=>calls.push(x),screen:()=>{},accountInfo:()=>'{"signedIn":true}',write:(a,x)=>{writes.push([a,JSON.parse(x)]);return '';}};
  });
  await p.goto('https://remindai.invalid/');
  const open=()=>p.evaluate(()=>openSheet(()=>taskForm({title:'Test alarm',date:'2026-12-07',time:'09:00'})));
  await open();
  assert.equal(await p.locator('#alarmMode').isChecked(),true);
  await p.locator('[data-native=alarm-full-screen]').click();assert.ok(await p.evaluate(()=>calls.includes('alarm-full-screen')));
  await p.locator('#alarmMode').uncheck();
  assert.equal(await p.locator('#alarmVoice').isVisible(),false);
  await p.locator('#alarmMode').check();
  await p.locator('#alarmVoice').selectOption('voice');
  assert.equal(await p.locator('#alarmSpokenType').isChecked(),false);
  await p.locator('#alarmSpokenType').check();
  await p.locator('#reviewForm button[type=submit]').click();
  assert.equal(await p.evaluate(()=>writes.find(x=>x[0]==='save')[1].alarmMode),true);
  assert.equal(await p.evaluate(()=>writes.find(x=>x[0]==='save')[1].alarmVoice),'voice');
  assert.equal(await p.evaluate(()=>writes.find(x=>x[0]==='save')[1].alarmSpokenType),true);
  await p.evaluate(()=>{fixture.alarmFullScreen=true;pull();});
  await open();assert.equal(await p.locator('[data-native=alarm-full-screen]').count(),0);
  await p.locator('#alarmMode').uncheck();
  await p.locator('#reviewForm button[type=submit]').click();
  assert.equal(await p.evaluate(()=>writes.filter(x=>x[0]==='save').at(-1)[1].alarmMode),false);
  await p.evaluate(()=>{page='Profile';profileSettingsOpen=true;render();});
  assert.equal(await p.locator('[data-native=alarm-diagnostics]').count(),0);
  await p.locator('[data-native=alarm-voice-preview]').click();
  await p.locator('[data-native=alarm-voice-stop]').click();
  assert.ok(await p.evaluate(()=>!calls.includes('alarm-diagnostics')&&calls.includes('alarm-voice-preview')&&calls.includes('alarm-voice-stop')));
  await p.evaluate(()=>{fixture.alarmVoiceAvailable=false;pull();render();});
  assert.equal(await p.locator('[data-native=alarm-voice-preview]').count(),0);
  assert.deepEqual(errors,[]);
  console.log('Voice-only sends its selection; diagnostics hidden and preview routes to Android; unsupported preview is hidden.');
 }finally{await b.close();}
})().catch(e=>{console.error(e);process.exitCode=1;});
