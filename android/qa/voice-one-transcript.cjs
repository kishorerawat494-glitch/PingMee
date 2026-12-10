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
    speakTurn(id,text){qa.cue=id;qa.prompt=text;qa.prompts?.push(text);},speakAssistant(){},speak(){},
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
 const cases=[["Hinglish: 2 tasks same time","Kal shaam 7 baje Rahul ko call karna aur kal shaam 7 baje dawa lena","hi-IN","save it",[["Call Rahul","2026-12-11","19:00"],["Dawa lena","2026-12-11","19:00"]]],["Hinglish: 3 tasks, different times","Kal subah 8 baje dawa lena aur phir kal dopahar 2 baje Rahul ko call karna aur phir kal shaam 7 baje bijli ka bill bharna","hi-IN","save it",[["Dawa lena","2026-12-11","08:00"],["Call Rahul","2026-12-11","14:00"],["Bijli ka bill bharna","2026-12-11","19:00"]]],["Hindi: 3 tasks, same time","कल शाम 7 बजे दवा लेना; कल शाम 7 बजे राहुल को कॉल करना; कल शाम 7 बजे बिल भरना","hi-IN","हाँ सेव कर दो",[["दवा लेना","2026-12-11","19:00"],["Call राहुल","2026-12-11","19:00"],["बिल भरना","2026-12-11","19:00"]]],["English: continuous ASR-style, no punctuation","Tomorrow at 8 AM take medicine tomorrow at 2 PM call Mum tomorrow at 7 PM pay the electricity bill","en-IN","save it",[["Take medicine","2026-12-11","08:00"],["Call Mum","2026-12-11","14:00"],["Pay the electricity bill","2026-12-11","19:00"]]],["English: 3 tasks with explicit same-time links","Remind me to call Mum tomorrow at 7 PM and then tomorrow at the same time take medicine and then tomorrow at the same time pay rent","en-IN","save it",[["Call Mum","2026-12-11","19:00"],["Take medicine","2026-12-11","19:00"],["Pay rent","2026-12-11","19:00"]]],["Tamil: 3 tasks, explicit clauses","நாளை 18:05 மருந்து எடுத்துக்கொள்ள நினைவூட்டு; நாளை 19:10 அம்மாவை அழைக்க நினைவூட்டு; நாளை 21:15 தண்ணீர் குடிக்க நினைவூட்டு","en-IN","சேமி",[["மருந்து எடுத்துக்கொள்ள","2026-12-11","18:05"],["அம்மாவை அழைக்க","2026-12-11","19:10"],["தண்ணீர் குடிக்க","2026-12-11","21:15"]]],["French: 3 tasks, explicit clauses","Rappelle-moi de prendre le médicament demain à 18:05; Rappelle-moi de appeler maman demain à 19:10; Rappelle-moi de payer le loyer demain à 21:15","en-IN","enregistre",[["prendre le médicament","2026-12-11","18:05"],["appeler maman","2026-12-11","19:10"],["payer le loyer","2026-12-11","21:15"]]],["Hinglish: third time missing, do not assume","Kal shaam 6 baje dawa lena aur phir kal shaam 7 baje Rahul ko call karna aur phir kal bill bharna","hi-IN","save it",[]]];
 const get=()=>page.evaluate(()=>({review:[...($('voiceBatchReview')?.querySelectorAll('li')||[])].map(x=>[...x.querySelectorAll('input,select')].map(e=>e.value)),slot:voicePendingBatch?.need||'',prompt:qa.prompt,prompts:qa.prompts||[],single:pendingConfirmation&&[pendingConfirmation.title,pendingConfirmation.date,pendingConfirmation.time],writes:qa.writes.map(w=>({action:w.action,rows:(w.rows||[w]).map(r=>[r.title,r.date,r.time,r.category])}))}));
 cases.push(
  ['Single Hinglish reminder, complete','Kal shaam 7 baje Rahul ko call karna','hi-IN','haan save kar do',[['Call Rahul','2026-12-11','19:00']]],
  ['Single English reminder, complete','Remind me to submit the report tomorrow at 8:15 PM','en-IN','save it',[['Submit the report','2026-12-11','20:15']]]
 );
 const norm=r=>r.map(x=>x.normalize('NFKC').toLowerCase().trim());
 for(const [label,entry,tag,confirm,wanted] of cases){
  await open();await page.evaluate(()=>{qa.stored=[];qa.writes=[];qa.prompt='';qa.prompts=[];pull();});
  await page.evaluate(([text,tag])=>plannerVoiceSessionResult(text,tag,false),[entry,tag]);
  const first=await get();
  await page.evaluate(()=>nativeVoiceTurnEnded(qa.cue,true));
  await page.evaluate(([text,tag])=>plannerVoiceResult(text,tag,false),[confirm,tag]);
  const last=await get();
  const actual=last.writes.flatMap(w=>w.rows);
  const exact=JSON.stringify(actual.map(x=>norm(x.slice(0,3))))===JSON.stringify(wanted.map(norm));
  console.log(JSON.stringify({label,expected:wanted,first,last,exact}));
  assert.equal(first.writes.length,0,label+' writes before confirmation');
  assert.equal(first.prompts.length,1,label+' should ask exactly once on the initial turn');
  assert.ok(exact,label+' saved unexpected reminder details');
  if(wanted.length){
   assert.equal(last.writes.length,1,label+' uses one save');
   if(wanted.length>1)assert.equal(first.review.length,wanted.length,label+' should show the full review immediately');
   else assert.ok(first.single,label+' should show the single review immediately');
  }else{
   assert.equal(first.slot,'time');
   assert.match(first.prompt,/Bill bharna/i);
   assert.equal(last.writes.length,0);
   for(const reply of ['Kal shaam 8 baje','save it']){
    await page.evaluate(()=>nativeVoiceTurnEnded(qa.cue,true));
    await page.evaluate(text=>plannerVoiceResult(text,'hi-IN',false),reply);
   }
   assert.deepEqual((await get()).writes[0]?.rows.map(r=>r.slice(0,3)),[
    ['Dawa lena','2026-12-11','18:00'],['Call Rahul','2026-12-11','19:00'],['Bill bharna','2026-12-11','20:00']
   ]);
  }
 }
 console.log(cases.length+' one-transcript cases passed');
 assert.deepEqual(errors,[]);assert.deepEqual(await page.evaluate(()=>qa.issues),[]);
 }finally{await browser.close();}
})().catch(e=>{console.error(e);process.exitCode=1});
