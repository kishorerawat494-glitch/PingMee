const {chromium}=require('playwright'),assert=require('node:assert/strict'),fs=require('node:fs');
(async()=>{
 const b=await chromium.launch({executablePath:process.env.CHROME,args:['--no-sandbox','--disable-gpu','--single-process','--no-zygote']});
 try{
  const p=await b.newPage({viewport:{width:390,height:820},timezoneId:'Asia/Kolkata'}),errors=[];
  const html=fs.readFileSync('app/src/main/assets/interface.html','utf8');p.on('pageerror',e=>errors.push(e.message));
  await p.clock.setFixedTime(new Date('2026-12-06T08:00:00Z'));
  await p.route('https://remindai.invalid/**',r=>r.fulfill({contentType:'text/html',body:html}));
  await p.addInitScript(()=>{
   window.writes=[];window.calls=[];window.outcomes=[];
   window.fixture={tasks:[],events:[],checklists:[],notifications:true,exact:true,alarmModeSupported:true,alarmFullScreen:false,settings:{welcomeSeen:true,uiLocale:'en'}};
   window.RemindNative={state:()=>JSON.stringify(fixture),open:x=>calls.push(x),screen:()=>{},accountInfo:()=>'{"signedIn":true}',write:(a,x)=>{writes.push([a,JSON.parse(x)]);if(a==='save')fixture.lastSavedAlerts=outcomes;return '';}};
  });
  await p.goto('https://remindai.invalid/');
  const open=()=>p.evaluate(()=>openSheet(()=>taskForm({title:'Test alarm',date:'2026-12-07',time:'09:00'})));
  await open();
  assert.equal(await p.locator('#alarmMode').isChecked(),true);
  await p.locator('[data-native=alarm-full-screen]').click();assert.ok(await p.evaluate(()=>calls.includes('alarm-full-screen')));
  await p.evaluate(()=>outcomes=[{id:'7',status:'alarm-clock',display:'full-screen-permission'}]);
  await p.locator('#reviewForm button[type=submit]').click();
  assert.equal(await p.evaluate(()=>writes.find(x=>x[0]==='save')[1].alarmMode),true);
  await p.getByText(/Full-screen access is off/).waitFor();
  await p.getByRole('button',{name:'Allow full-screen alarms'}).click();
  assert.equal(await p.evaluate(()=>calls.filter(a=>a==='alarm-full-screen').length),2);
  await p.evaluate(()=>{fixture.alarmFullScreen=true;outcomes=[{id:'7',status:'exact',display:'standard'}];pull();});
  await open();assert.equal(await p.locator('#reviewForm [data-native=alarm-full-screen]').count(),0);
  await p.locator('#alarmMode').uncheck();
  await p.locator('#reviewForm button[type=submit]').click();
  assert.equal(await p.evaluate(()=>writes.filter(x=>x[0]==='save').at(-1)[1].alarmMode),false);
  await p.evaluate(()=>openSheet(()=>taskForm({id:'22',title:'Existing reminder',date:'2026-12-07',time:'09:00',alarmMode:false})));
  assert.equal(await p.locator('#alarmMode').isChecked(),false);
  assert.equal(await p.evaluate(()=>alarmDisplayNote({status:'blocked',display:'full-screen-permission'})),'');
  assert.equal(await p.evaluate(()=>alarmDisplayNote({status:'exact',display:'full-screen-permission'})),'');
  assert.match(await p.evaluate(()=>alarmDisplayNote({status:'inexact',display:'alarm-channel-low'})),/low priority/);
  assert.deepEqual(errors,[]);
  console.log('New reminders default to Alarm mode, preserve opt-out and only links full-screen settings when unavailable.');
 }finally{await b.close();}
})().catch(e=>{console.error(e);process.exitCode=1;});
