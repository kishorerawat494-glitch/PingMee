const { chromium } = require('playwright');
const assert = require('node:assert/strict');
const fs = require('node:fs');
(async () => {
 const browser = await chromium.launch({ executablePath: process.env.CHROME, args: ['--no-sandbox','--disable-gpu','--no-zygote'] });
 try {
  const page = await browser.newPage({viewport:{width:360,height:680},timezoneId:'Asia/Kolkata'});
  const errors=[]; page.on('pageerror',e=>errors.push(e.message));page.setDefaultTimeout(2600);
  const html=fs.readFileSync(process.env.PINGMEE_TEST_UI||'app/src/main/assets/interface.html','utf8');
  await page.route('https://remindai.invalid/**',r=>r.fulfill({contentType:'text/html',body:html}));
  await page.addInitScript(()=>{
   const owner='demo-owner', lease='demo-lease';
   window.qa={writes:[],stored:[],prompt:"",cue:0,starts:[],issues:[], owner,voiceLease:'session-one'};
   window.RemindNative={
    state:()=>JSON.stringify({tasks:qa.stored,events:[],checklists:[],settings:{welcomeSeen:true,uiLocale:'en',input:'en-IN',inputAuto:true,voice:true,onlineReminderHelp:false},actionBinding:lease,notifications:true,exact:true,offlineRelease:false}),
    accountInfo:()=>JSON.stringify({configured:true,signedIn:true,email:'demo@example.test'}),
    voiceOwner:()=>qa.owner, voiceSession:()=>qa.voiceLease, utilityOwner:()=>qa.owner, utilitySessionLeaseV3:()=>lease,
    screen(){}, open(){}, supportsVoiceSession:()=>true,
    openBound(action,language,binding){ if(['voice','voice-session'].includes(action)){if(binding!==lease)qa.issues.push('binding');qa.starts.push(action);queueMicrotask(()=>plannerVoiceStatus('Listening…','listening'));} },
    speakTurn(id,text){qa.cue=id;qa.prompt=text;},speakAssistant(){},speak(){},
    writeBound(action,payload,binding){const p=JSON.parse(payload);if(action==='save'||action==='saveVoiceBatch'){if(binding!==lease||p.owner!==qa.owner||p.lease!==qa.voiceLease)qa.issues.push('wrong lease');const rows=action==='saveVoiceBatch'?p.rows:[p];
      const key=r=>r.date+'T'+r.time+'|'+r.category+'|'+r.title.trim().toLowerCase();
      const seen=new Set(qa.stored.map(key));
      for(const r of rows){if(seen.has(key(r)))return 'A reminder with the same title, category and time already exists.';seen.add(key(r));}
      qa.writes.push({action,...p});qa.stored.push(...rows.map((r,i)=>({...r,id:String(qa.stored.length+i+1),done:false})));}return '';},
   };
  });
  await page.clock.setFixedTime(new Date('2026-12-10T07:08:00Z'));
  await page.goto('https://remindai.invalid/');
  const open=()=>page.evaluate(()=>{if(!$('sheet').hidden)closeSheet();openSheet(()=>assistant(true));});
  const final=v=>page.evaluate(v=>plannerVoiceSessionResult(v,'en-IN',false),v);
  const speech=v=>page.evaluate(v=>plannerVoiceResult(v,'en-IN',false),v);
  const resume=()=>page.evaluate(()=>nativeVoiceTurnEnded(qa.cue,true));
  const writes=()=>page.evaluate(()=>qa.writes);
 const failures=[];let count=0;
 const test=async(name,fn)=>{count++;try{await fn();console.log("PASS",name);}catch(e){failures.push(name);console.error("FAIL",name,e.message);}};
 const cases=[
 ['HI complete','कल शाम सात बजे डॉक्टर को कॉल करना',['हाँ सेव कर दो'],['19:00']],
 ['Hinglish complete','Kal shaam 7 baje doctor ko call karna',['haan save kar do'],['19:00']],
 ['EN complete','Remind me to pick up milk tomorrow at 8 PM',['yes save it'],['20:00']],
 ['HI missing time','कल डॉक्टर को कॉल करना',['शाम सात बजे','सेव करो'],['19:00']],
 ['HI time shorthand','कल डॉक्टर को कॉल करना',['शाम के सात','सेव करो'],['19:00']],
 ['EN time shorthand','Remind me to call Mum tomorrow',['seven in the evening','save it'],['19:00']],
 ['Hinglish period only','Kal 7 baje doctor ko call karna',['shaam','set kar do'],['19:00']],
 ['EN missing day','Remind me to pay rent at 6 PM',['tomorrow','confirm'],['18:00']],
 ['HI comma confirmation','कल शाम 7 बजे दवा लेना',['हाँ, सेव कर दो'],['19:00']],
 ['EN polite confirmation','Remind me to send the report tomorrow at 8 PM',['Yes, please save it'],['20:00']],
 ['HI colloquial confirmation','कल शाम 7 बजे दवा लेना',['हाँ लगा दो'],['19:00']],
 ['HI voice correction','कल शाम 7 बजे दवा लेना',['नहीं, शाम 8 बजे','सेव करो'],['20:00']],
 ['Hinglish cancel','Kal shaam 7 baje doctor ko call karna',['rehne do'],[]],
 ['Hinglish batch','Kal subah 9 baje Rahul ko call karna and then kal shaam 6 baje payment karna',['yes save it'],['09:00','18:00']],
 ['HI today PM inference','aaj 2 baje ka alarm set karo',['हाँ सेव कर दो'],['14:00']],
 ['HI no premature save','कल शाम 7 बजे दवा लेना',[],[]],
 ['Hindi digits','कल सुबह ९ बजे पानी पीना',['हाँ सेव कर दो'],['09:00']],
 ['24-hour time','Remind me to water plants tomorrow at 20:30',['confirm'],['20:30']],
 ['Relative minutes','Remind me to check the oven in 10 minutes',['yes save it'],['12:48']],
 ['Relative Hindi minutes','10 मिनट में पानी पीना',['सेव करो'],['12:48']],
 ['English asks for AM or PM','Remind me to practise tomorrow at 7',['morning','save it'],['07:00']],
 ['Short Hindi number then period','कल दवा लेना',['सात','सुबह','सेव करो'],['07:00']],
 ['Short English number then period','Remind me to check the oven tomorrow',['eight','evening','save it'],['20:00']],
 ['Evening period with digit','Kal chai banana',['shaam ko 7','haan'],['19:00']],
 ['Hinglish time correction','Kal 7 PM ko Rahul ko call karna',['No, 8 PM','haan'],['20:00']],
 ['English change to','Remind me to buy groceries tomorrow at 7 PM',['change it to 8:30 PM','save it'],['20:30']],
 ['English make it','Remind me to read tomorrow at 7 PM',['make it 9 PM','save it'],['21:00']],
 ['English instead','Remind me to call Mum tomorrow at 7 PM',['6 PM instead','save it'],['18:00']],
 ['English explicit date and time correction','Remind me to call Mum today at 6 PM',['no, tomorrow at 8 PM','save it'],['20:00']],
 ['Hindi explicit day and time correction','आज शाम 6 बजे दवा लेना',['नहीं, कल सुबह 8 बजे','सेव करो'],['08:00']],
 ['English just no does not save','Remind me to bring a book tomorrow at 7 PM',['no','save it'],[]],
 ['English unrelated reply never auto-saves','Remind me to shop tomorrow at 7 PM',['tell me the weather'],[]],
 ['English cancel','Remind me to shop tomorrow at 7 PM',['cancel'],[]],
 ['Hindi cancel','कल शाम 7 बजे दवा लेना',['रद्द करो'],[]],
 ['Hinglish internal comma','Kal shaam 7 baje delivery check karna',['Haan, set kar do'],['19:00']],
 ['English yes please','Remind me to read tomorrow at 7 PM',['Yes please.'],['19:00']],
 ];
 const reset=async()=>{await page.evaluate(()=>{qa.stored=[];qa.writes=[];pull();});await open();};
 const submit=async(line)=>{await resume();await speech(line);};
 for(const [name,entry,replies,expected] of cases){
   await test(name,async()=>{
    await reset();await final(entry);
    for(const line of replies)await submit(line);
    const actual=(await writes()).flatMap(w=>w.action==='saveVoiceBatch'?w.rows.map(r=>r.time):[w.time]);
    assert.deepEqual(actual,expected,name);
   });
 }
 await test('independent saves share a time, Health displayed first',async()=>{ await reset();
 await final('Kal shaam 7 baje Rahul ko call karna');
 await submit('haan save kar do');
 await open();
 await final('Kal shaam 7 baje dawa lena');
 await submit('हाँ, लगा दो');
 assert.deepEqual((await writes()).map(w=>[w.category,w.time]),[['Personal','19:00'],['Health','19:00']]);
 assert.deepEqual(await page.evaluate(()=>tasks.map(t=>t.category)),['Health','Personal']);
 });
 await test('exact duplicate blocked',async()=>{
 await open();
 await final('Kal shaam 7 baje dawa lena');
 await submit('save it');
 assert.equal((await writes()).length,2,'exact same-time duplicate blocked');
 });
 await test('single voice batch accepts overlapping mixed categories',async()=>{
 await reset();
 await final('Kal shaam 7 baje Rahul ko call karna and then kal shaam 7 baje dawa lena');
 await submit('yes, please save it');
 assert.deepEqual((await writes())[0].rows.map(x=>[x.category,x.time]),[['Personal','19:00'],['Health','19:00']]);
 });
 await test('overlap of different titles in the same category',async()=>{
 await reset();
 await final('Kal shaam 7 baje Rahul ko call karna and then kal shaam 7 baje Rohan ko call karna');
 await submit('save it');
 assert.deepEqual((await writes())[0].rows.map(x=>[x.category,x.time]),[['Personal','19:00'],['Personal','19:00']]);
 });
 await test('same title and time allowed in two explicitly different categories',async()=>{
 await reset();
 await final('Kal shaam 7 baje Rahul ko call karna and then kal shaam 7 baje Rohan ko call karna');
 await page.locator('#voiceBatchReview input[aria-label="title 2"]').fill('Call Rahul');
 await page.locator('#voiceBatchReview select[aria-label="category 2"]').selectOption('Work');
 await page.locator('#voiceBatchReview button').first().click();
 await page.locator('#voiceBatchReview button').first().click();
 assert.deepEqual((await writes())[0].rows.map(x=>[x.title,x.category,x.time]),[['Call Rahul','Personal','19:00'],['Call Rahul','Work','19:00']]);
 });
 await test('ambiguous correction blocks the old draft and asks for clarification',async()=>{
 await reset();
 await final('Remind me to pay rent tomorrow at 7 PM');
 await submit('no, 8');
 await submit('save it');
 assert.equal((await writes()).length,0,'unclear 8 cannot save the old time');
 await submit('evening');
 assert.match(await page.evaluate(()=>qa.prompt),/8:00\s*PM/i);
 await submit('yes save it');
 assert.equal((await writes())[0].time,'20:00');
 });

 await test('partial text cannot save',async()=>{
   await reset();await page.evaluate(()=>plannerVoiceSessionPartial('Kal shaam 7 baje dawa lena'));
   assert.equal((await writes()).length,0);
   assert.equal(await page.locator('#confirmSpokenReminder').count(),0);
 });
 await test('late final callback cannot repeat a save',async()=>{
   await reset();await final('Kal shaam 7 baje Rahul ko call karna');await submit('save it');
   await speech('save it');assert.equal((await writes()).length,1);
 });
 await test('account change invalidates the displayed confirmation',async()=>{
   await reset();await final('Kal shaam 7 baje Rahul ko call karna');
   await page.evaluate(()=>qa.voiceLease='session-two');
   await page.locator('#confirmSpokenReminder').click();assert.equal((await writes()).length,0);
   await page.evaluate(()=>qa.voiceLease='session-one');
 });
 await test('changed batch cannot save the previous version by voice',async()=>{
   await reset();await final('Kal shaam 7 baje Rahul ko call karna and then kal shaam 7 baje dawa lena');
   await submit('no, 8 PM');await submit('save it');assert.equal((await writes()).length,0);
 });
 await test('batch follow-up reopens listening after an unrelated answer',async()=>{
   await reset();await final('Kal shaam 7 baje Rahul ko call karna and then kal shaam 7 baje dawa lena');
   const cue=await page.evaluate(()=>qa.cue);
   await submit('tell me the weather');
   assert.ok((await page.evaluate(()=>qa.cue))>cue,'speak a new prompt');
   assert.equal((await writes()).length,0);
   await submit('save it');
   assert.equal((await writes()).length,1);
 });
 await test('cancel removes the batch review and prevents later confirmation',async()=>{
   await reset();await final('Kal shaam 7 baje Rahul ko call karna and then kal shaam 7 baje dawa lena');
   assert.equal(await page.locator('#voiceBatchReview').count(),1);
   await submit('cancel');
   assert.equal(await page.locator('#voiceBatchReview').count(),0);
   await submit('save it');assert.equal((await writes()).length,0);
 });
 await test('same-time urgent precedes regular in non-health categories',async()=>{
   await reset();await page.evaluate(()=>{
     qa.stored=[{id:'1',title:'Call',category:'Personal',priority:'medium',date:'2026-12-11',time:'19:00',done:false},{id:'2',title:'Deadline',category:'Work',priority:'urgent',date:'2026-12-11',time:'19:00',done:false}];pull();
   });
   assert.deepEqual(await page.evaluate(()=>tasks.map(t=>t.title)),['Deadline','Call']);
 });
 await test('health at another time does not jump the schedule',async()=>{
   await reset();await page.evaluate(()=>{
     qa.stored=[{id:'1',title:'Call',category:'Personal',priority:'medium',date:'2026-12-11',time:'18:00',done:false},{id:'2',title:'Take medicine',category:'Health',priority:'medium',date:'2026-12-11',time:'19:00',done:false}];pull();
   });
   assert.deepEqual(await page.evaluate(()=>tasks.map(t=>t.title)),['Call','Take medicine']);
 });
 await test('spoken prompt reads the scheduled time',async()=>{
   await reset();await final('कल शाम 7:30 बजे दवा लेना');
   assert.match(await page.evaluate(()=>qa.prompt),/शाम 7 बजकर 30 मिनट/);
 });
 await test('partial follow-up does not silently confirm',async()=>{
   await reset();await final('Kal shaam 7 baje Rahul ko call karna');await resume();
   await page.evaluate(()=>plannerVoicePartial('haan save kar do'));
   assert.equal((await writes()).length,0);
   await speech('haan save kar do');assert.equal((await writes()).length,1);
 });
 assert.equal(count,52,'The planned matrix must contain exactly 52 scenarios');
 const direct=[
  ['HI medicine, words without baje','कल शाम के सात दवा लेना','19:00'],
  ['HI name after the clock','कल सुबह 9 बजे राहुल को कॉल करना','09:00'],
  ['HI clock after the task','कल दूध लेना शाम को 6 बजे','18:00'],
  ['Hinglish independent date and time','Kal subah saat baje newspaper padhna','07:00'],
  ['English inline words and period','Remind me to call Mum tomorrow at seven in the evening','19:00'],
  ['English words followed by PM','Remind me to water plants tomorrow at eight PM','20:00'],
 ];
 for(const [name,entry,time] of direct)await test('No redundant question: '+name,async()=>{
  await reset();await final(entry);
  assert.equal(await page.evaluate(()=>pendingConfirmation?.time),time);
  assert.equal(await page.evaluate(()=>assistantDraft?.awaiting),undefined);
  assert.equal((await writes()).length,0);
  await submit('save it');assert.equal((await writes())[0].time,time);
 });
 await test('one utterance schedules shared time once for two distinct tasks',async()=>{
  await reset();await final('Kal shaam 7 baje dawa lena aur Rahul ko call karna');
  assert.equal(await page.locator('#voiceBatchReview input[type=time]').count(),2);
  await submit('save it');
  assert.deepEqual((await writes())[0].rows.map(x=>[x.category,x.time]),[['Health','19:00'],['Personal','19:00']]);
 });
 await test('one utterance asks only the second task’s missing time',async()=>{
  await reset();await final('Kal shaam 7 baje dawa lena and then Rahul ko call karna');
  assert.equal(await page.evaluate(()=>voicePendingBatch?.need),'time');
  assert.equal(await page.evaluate(()=>voicePendingBatch?.i),1);
  await submit('shaam 8 baje');
  await submit('save it');
  assert.deepEqual((await writes())[0].rows.map(x=>x.time),['19:00','20:00']);
 });
 await test('and inside a task title does not split it',async()=>{
  await reset();await final('Remind me to buy milk and bread tomorrow at 7 PM');
  assert.equal(await page.locator('#voiceBatchReview').count(),0);
  assert.match(await page.evaluate(()=>pendingConfirmation?.title),/milk and bread/i);
  await submit('save it');assert.equal((await writes()).length,1);
 });
 await test('recognizer no-match asks to repeat without saving a partial',async()=>{
  await reset();await final('Kal dawa lena');await resume();
  await page.evaluate(()=>{plannerVoicePartial('shaam ke');plannerVoiceStatus('Didn’t hear anything.');});
  assert.equal((await writes()).length,0);
  assert.equal(await page.evaluate(()=>assistantDraft?.awaiting),'time');
  assert.match(await page.evaluate(()=>qa.prompt),/पूरा जवाब|full reply/);
  await submit('shaam 7 baje');await submit('save it');
  assert.equal((await writes())[0].time,'19:00');
 });
 assert.equal(count,62,'52 core cases and 10 focused follow-ups');
 console.log('RESULT: '+(count-failures.length)+'/'+count+' passed');
 assert.deepEqual(failures,[]);
 assert.deepEqual(await page.evaluate(()=>qa.issues),[]);
 assert.deepEqual(errors,[]);
 }finally{await browser.close();}
})().catch(e=>{console.error(e);process.exitCode=1});
