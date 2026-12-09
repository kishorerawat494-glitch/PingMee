const { chromium } = require('playwright');
const assert = require('node:assert/strict');
const fs = require('node:fs');
(async () => {
 const browser = await chromium.launch({ executablePath: process.env.CHROME, args: ['--no-sandbox','--disable-gpu','--single-process','--no-zygote'] });
 try {
  const page = await browser.newPage({viewport:{width:360,height:680},timezoneId:'Asia/Kolkata'});
  const errors=[]; page.on('pageerror',e=>errors.push(e.message));page.setDefaultTimeout(2600);
  const html=fs.readFileSync(process.env.PINGMEE_TEST_UI||'app/src/main/assets/interface.html','utf8');
  await page.route('https://remindai.invalid/**',r=>r.fulfill({contentType:'text/html',body:html}));
  await page.addInitScript(()=>{
   const owner='demo-owner', lease='demo-lease';
   window.qa={writes:[],cue:0,starts:[],issues:[], owner,voiceLease:'session-one'};
   window.RemindNative={
    state:()=>JSON.stringify({tasks:[],events:[],checklists:[],settings:{welcomeSeen:true,uiLocale:'en',input:'en-IN',inputAuto:true,voice:true,onlineReminderHelp:false},actionBinding:lease,notifications:true,exact:true,offlineRelease:false}),
    accountInfo:()=>JSON.stringify({configured:true,signedIn:true,email:'demo@example.test'}),
    voiceOwner:()=>qa.owner, voiceSession:()=>qa.voiceLease, utilityOwner:()=>qa.owner, utilitySessionLeaseV3:()=>lease,
    screen(){}, open(){}, supportsVoiceSession:()=>true,
    openBound(action,language,binding){ if(['voice','voice-session'].includes(action)){if(binding!==lease)qa.issues.push('binding');qa.starts.push(action);queueMicrotask(()=>plannerVoiceStatus('Listening…','listening'));} },
    speakTurn(id){qa.cue=id;},speakAssistant(){},speak(){},
    writeBound(action,payload,binding){const p=JSON.parse(payload);if(action==='save'||action==='saveVoiceBatch'){if(binding!==lease||p.owner!==qa.owner||p.lease!==qa.voiceLease)qa.issues.push('wrong lease');qa.writes.push({action,...p});}return '';},
   };
  });
  await page.clock.setFixedTime(new Date('2026-12-10T07:08:00Z'));
  await page.goto('https://remindai.invalid/');
  const open=()=>page.evaluate(()=>{if(!$('sheet').hidden)closeSheet();openSheet(()=>assistant(true));});
  const final=v=>page.evaluate(v=>plannerVoiceSessionResult(v,'en-IN',false),v);
  const speech=v=>page.evaluate(v=>plannerVoiceResult(v,'en-IN',false),v);
  const resume=()=>page.evaluate(()=>nativeVoiceTurnEnded(qa.cue,true));
  const writes=()=>page.evaluate(()=>qa.writes);
  await open();
  await page.evaluate(()=>plannerVoiceSessionPartial('Kal shaam 7 baje doctor ko call karna'));
  assert.equal(await writes().then(a=>a.length),0,'partial text must never save');
  await final('Kal shaam 7 baje doctor ko call karna');
  await page.locator('#confirmSpokenReminder').waitFor({state:'visible'});
  assert.equal(await writes().then(a=>a.length),0,'review must not silently save');
  await resume();await speech('not today');
  assert.equal(await writes().then(a=>a.length),0);
  assert.equal(await page.locator('#confirmSpokenReminder').isVisible(),true,'unrecognized response keeps review');
  await resume();await speech('हाँ सेव कर दो');
  assert.equal(await writes().then(a=>a.length),1);
  assert.equal((await writes())[0].time,'19:00');
  await speech('save it');
  assert.equal(await writes().then(a=>a.length),1,'a late callback cannot save twice');
  await open();await final('aaj 2 baje ka alarm set karo');
  await page.locator('#confirmSpokenReminder').click();
  assert.equal((await writes()).at(-1).time,'14:00');
  await open();await final('Kal subah 9 baje Rahul ko call karna and then kal shaam 6 baje payment karna');
  await page.locator('#voiceBatchReview').waitFor({state:'visible'});
  await resume();await speech('yes save it');
  assert.equal((await writes()).at(-1).action,'saveVoiceBatch');
  assert.deepEqual((await writes()).at(-1).rows.map(x=>x.time),['09:00','18:00']);
  await open();await final('Remind me to pick up milk tomorrow at 8 PM');
  await page.locator('#confirmSpokenReminder').waitFor({state:'visible'});
  await page.evaluate(()=>{qa.voiceLease='session-two';});
  await page.locator('#confirmSpokenReminder').click();
  assert.equal(await writes().then(a=>a.length),3,'stale-account review must never save');
  assert.deepEqual(await page.evaluate(()=>qa.issues),[]);
  assert.deepEqual(errors,[]);
  console.log('Speak confirmation: native-style callbacks, visible card, unknown response, voice + tap saves, batch, duplicate and stale session passed.');
 }finally{await browser.close();}
})().catch(e=>{console.error(e);process.exitCode=1});
