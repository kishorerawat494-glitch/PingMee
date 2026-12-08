const {chromium}=require('playwright'),assert=require('node:assert/strict'),fs=require('node:fs');
(async()=>{
 const b=await chromium.launch({executablePath:process.env.CHROME,args:['--no-sandbox','--disable-gpu','--single-process','--no-zygote']});
 try{
  const p=await b.newPage({viewport:{width:390,height:690},timezoneId:'Asia/Kolkata'}), errors=[];
  p.setDefaultTimeout(4000);p.on('pageerror',e=>errors.push(e.message));await p.clock.setFixedTime(new Date('2026-12-06T08:00:00Z'));
  const html=fs.readFileSync('app/src/main/assets/interface.html','utf8');
  await p.route('**/*',r=>r.request().url()==='https://remindai.invalid/'?r.fulfill({contentType:'text/html',body:html}):r.abort());
  await p.addInitScript(()=>{
   window.calls=[];window.writes=[];
   const state={tasks:[],events:[],checklists:[],notifications:true,exact:true,settings:{uiLocale:'en'}};
   window.RemindNative={state:()=>JSON.stringify(state),screen:()=>{},open:()=>{},accountInfo:()=>JSON.stringify({signedIn:true}),pilotEnabled:()=>true,
     plan:()=>JSON.stringify({kind:'unsupported'}),
     pilotRequest:()=>{throw Error('Unexpected manual route');},
     pilotAutoRequest:(tag,turns)=>{calls.push(JSON.parse(turns));setTimeout(()=>nativePilotResult(tag,calls.length===1?{status:'clarify',question:'What time?'}:{status:'ready',draft:{title:'Buy milk',date:'2026-12-07',time:'08:00',notes:null}},null),0);},
     write:(action,data)=>{writes.push(action);if(action==='settings')state.settings=JSON.parse(data);return '';},
   };
  });
  await p.goto('https://remindai.invalid/');
  const open=()=>p.evaluate(()=>openSheet(()=>assistant(false)));
  const close=()=>p.locator('#panel [data-close]').click();
  const ask=async t=>{await p.locator('#commandInput').fill(t);await p.locator('#commandForm button').click();};
  await open();await ask('明日牛乳を買うことを忘れないようにして');assert.equal(await p.evaluate(()=>calls.length),0);await close();
  await p.locator('#settingsBtn').click();await p.locator('.profile-footer [data-page=Settings]').click();assert.equal(await p.locator('#geminiAuto').isChecked(),false);
  await p.locator('#geminiAuto').check();await p.locator('#backSettings').click();
  await open();await ask('Call Rahul tomorrow at 6 am');
  await p.locator('#confirmSpokenReminder').waitFor();assert.equal(await p.evaluate(()=>calls.length),0);await close();
  await open();assert.equal(await p.locator('#askGemini').count(),0);
  await ask('明日牛乳を買うことを忘れないようにして');await p.getByText('What time?',{exact:true}).waitFor();
  await ask('08:00 AM');await p.locator('#confirmSpokenReminder').waitFor();
  assert.deepEqual(await p.evaluate(()=>calls.at(-1)),['明日牛乳を買うことを忘れないようにして','08:00 AM']);
  assert.equal(await p.evaluate(()=>writes.filter(x=>x==='save').length),0);
  assert.deepEqual(errors,[]);
  console.log('Automatic help: explicit opt-in, common requests offline, unsupported request and clarification route to Gemini, no automatic save.');
 }finally{await b.close();}
})().catch(e=>{console.error(e);process.exitCode=1;});
