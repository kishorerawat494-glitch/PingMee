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
   window.fixture={tasks:[],events:[],checklists:[],notifications:true,exact:true,alarmModeSupported:true,alarmFullScreen:false,settings:{welcomeSeen:true,uiLocale:'en'}};
   window.RemindNative={state:()=>JSON.stringify(fixture),open:x=>calls.push(x),screen:()=>{},accountInfo:()=>'{"signedIn":true}',write:(a,x)=>{writes.push([a,JSON.parse(x)]);return '';}};
  });
  await p.goto('https://remindai.invalid/');
  const open=()=>p.evaluate(()=>openSheet(()=>taskForm({title:'Test alarm',date:'2026-12-07',time:'09:00'})));
  await open();
  assert.equal(await p.locator('#alarmMode').isChecked(),false);
  await p.locator('[data-native=alarm-full-screen]').click();assert.ok(await p.evaluate(()=>calls.includes('alarm-full-screen')));
  await p.locator('#alarmMode').check();
  await p.locator('#reviewForm button[type=submit]').click();
  assert.equal(await p.evaluate(()=>writes.find(x=>x[0]==='save')[1].alarmMode),true);
  await p.evaluate(()=>{fixture.alarmFullScreen=true;pull();});
  await open();assert.equal(await p.locator('[data-native=alarm-full-screen]').count(),0);
  await p.locator('#reviewForm button[type=submit]').click();
  assert.equal(await p.evaluate(()=>writes.filter(x=>x[0]==='save').at(-1)[1].alarmMode),false);
  assert.deepEqual(errors,[]);
  console.log('Alarm mode is opt-in, preserves normal reminders and only links full-screen settings when unavailable.');
 }finally{await b.close();}
})().catch(e=>{console.error(e);process.exitCode=1;});
