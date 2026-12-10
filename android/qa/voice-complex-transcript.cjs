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
const cases=[["Hinglish decimal clocks","hi-IN","Kal subah 8.15 baje dawa lena aur phir kal dopahar 2:30 baje Rahul ko call karna aur phir kal shaam 7.45 baje bill bharna",["save it"],"",[["Dawa lena",11,"08:15"],["Call Rahul",11,"14:30"],["Bill bharna",11,"19:45"]]],["English chain across days","en-IN","Tomorrow at 7 PM call Mum and then the day after tomorrow at the same time take medicine and then the day after tomorrow at the same time pay rent",["save it"],"",[["Call Mum",11,"19:00"],["Take medicine",12,"19:00"],["Pay rent",12,"19:00"]]],["First two share time, third own time","en-IN","Tomorrow at 7 PM take medicine and then tomorrow at the same time call Mum; tomorrow at 8:15 PM pay rent",["save it"],"",[["Take medicine",11,"19:00"],["Call Mum",11,"19:00"],["Pay rent",11,"20:15"]]],["Hindi numeral scripts, shared time","hi-IN","कल शाम ७ बजे दवा लेना; कल शाम ७ बजे राहुल को कॉल करना; कल शाम ७ बजे बिल भरना",["हाँ सेव कर दो"],"",[["दवा लेना",11,"19:00"],["Call राहुल",11,"19:00"],["बिल भरना",11,"19:00"]]],["English no punctuation","en-IN","Tomorrow at 8:10 AM take medicine tomorrow at 2:20 PM call Mum tomorrow at 7:30 PM pay the electricity bill",["save it"],"",[["Take medicine",11,"08:10"],["Call Mum",11,"14:20"],["Pay the electricity bill",11,"19:30"]]],["French spoken connective without punctuation","en-IN","Rappelle-moi de prendre le médicament demain à 18h05 et puis rappelle-moi de appeler maman demain à 19h10 et puis rappelle-moi de payer le loyer après-demain à 21h15",["enregistre"],"",[["prendre le médicament",11,"18:05"],["appeler maman",11,"19:10"],["payer le loyer",12,"21:15"]]],["Japanese numerals with three clauses","en-IN","明日の午後7時30分に薬を飲むようにリマインドして; 明日の午後8時に母に電話するようにリマインドして; 明後日の午後9時に薬を飲むようにリマインドして",["保存して"],"",[["薬を飲む",11,"19:30"],["母に電話する",11,"20:00"],["薬を飲む",12,"21:00"]]],["Spanish afternoon and mixed dates","en-IN","Recuérdame tomar la medicina mañana a las 7 de la tarde; Recuérdame llamar a mamá mañana a las 19:15; Recuérdame pagar el alquiler pasado mañana a las 20:30",["guárdalo"],"",[["tomar la medicina",11,"19:00"],["llamar a mamá",11,"19:15"],["pagar el alquiler",12,"20:30"]]],["Quantities do not become alarm times","en-IN","Tomorrow at 8 AM buy 5 or 6 pillows; tomorrow at 2 PM call Mum; tomorrow at 7 PM pay rent",["save it"],"",[["Buy 5 or 6 pillows",11,"08:00"],["Call Mum",11,"14:00"],["Pay rent",11,"19:00"]]],["Missing third time, one focused question","hi-IN","Kal shaam 6 baje dawa lena aur phir kal shaam 7 baje Rahul ko call karna aur phir kal bill bharna",["8 PM","save it"],"time",[["Dawa lena",11,"18:00"],["Call Rahul",11,"19:00"],["Bill bharna",11,"20:00"]]],["Missing middle time, keep third untouched","en-IN","Tomorrow at 6 PM take medicine; remind me to call Mum tomorrow; tomorrow at 9 PM pay rent",["7:30 PM","save it"],"time",[["Take medicine",11,"18:00"],["Call Mum",11,"19:30"],["Pay rent",11,"21:00"]]],["Middle AM or PM only","en-IN","Tomorrow at 6 PM take medicine; remind me to call Mum tomorrow at 7; tomorrow at 9 PM pay rent",["PM","save it"],"period",[["Take medicine",11,"18:00"],["Call Mum",11,"19:00"],["Pay rent",11,"21:00"]]],["Conflicting alternative in first task should not write","en-IN","Tomorrow at 6 or 7 PM take medicine; tomorrow at 8 PM call Mum; tomorrow at 9 PM pay rent",["save it"],"hold",[]],["Third clock invalid must not partially save","en-IN","Tomorrow at 6 PM take medicine; tomorrow at 8 PM call Mum; tomorrow at 25:90 pay rent",["save it"],"hold",[]],["Duplicate tasks blocked","en-IN","Tomorrow at 7 PM call Mum; tomorrow at 7 PM call Mum; tomorrow at 8 PM pay rent",["save it"],"hold",[]],["Cancel whole batch before write","hi-IN","Kal shaam 6 baje dawa lena aur phir kal shaam 7 baje Rahul ko call karna aur phir kal shaam 8 baje bill bharna",["rehne do","save it"],"cancel",[]],["Cancel French batch before write","en-IN","Rappelle-moi de prendre le médicament demain à 18:05; Rappelle-moi de appeler maman demain à 19:10; Rappelle-moi de payer le loyer demain à 21:15",["annule","enregistre"],"cancel",[]],["Voice correction should not save stale batch","en-IN","Tomorrow at 6 PM take medicine; tomorrow at 7 PM call Mum; tomorrow at 8 PM pay rent",["no, change call Mum to 9 PM","save it"],"hold",[]],["Single task date correction keeps minute","en-IN","Remind me to call Mum tomorrow at 7:17 PM",["the day after tomorrow","save it"],"single",[["Call Mum",12,"19:17"]]],["Single spelled replacement, then revised time","hi-IN","Kal shaam 7 baje call Rahool",["spell name R A H U L","no, 8:25 PM","save it"],"single",[["Call Rahul",11,"20:25"]]]];
const snap=()=>page.evaluate(()=>({review:!!$('voiceBatchReview'),slot:voicePendingBatch?.need||assistantDraft?.awaiting||regionalDraft?.awaiting||'',dialogs:[...qa.prompts],pending:pendingConfirmation?.title||'',writes:qa.writes.flatMap(w=>w.rows||[w]).map(r=>[r.title,r.date,r.time,r.category])}));
const n=s=>String(s).normalize('NFKC').toLowerCase().trim();
const results=[];
for(const [label,tag,entry,replies,mode,raw] of cases){
 await open();await page.evaluate(()=>{qa.stored=[];qa.writes=[];qa.prompt='';qa.prompts=[];pull();});
 await page.evaluate(([x,t])=>plannerVoiceSessionResult(x,t,false),[entry,tag]);
 const first=await snap(); const turns=[];
 for(const reply of replies){
  await page.evaluate(()=>nativeVoiceTurnEnded(qa.cue,true));
  await page.evaluate(([x,t])=>plannerVoiceResult(x,t,false),[reply,tag]);
  turns.push(await snap());
 }
 const end=await snap();const wanted=raw.map(([x,d,t])=>[x,'2026-12-'+d,t]);
 const exact=JSON.stringify(wanted.map(r=>r.map(n)))===JSON.stringify(end.writes.map(r=>r.slice(0,3).map(n)));
 const behavior=!mode?first.review&&first.dialogs.length===1 : mode==='single'?!!first.pending&&first.dialogs.length===1 : ['time','period'].includes(mode)?first.slot===mode&&first.dialogs.length===1 : mode==='cancel'?!end.review&&!end.pending : true;
 const unauthorized=first.writes.length||turns.slice(0,-1).some(x=>x.writes.length);
 const pass=exact&&behavior&&!unauthorized;
 results.push({label,entry,replies,mode,wanted,first,end,turns,exact,behavior,unauthorized,pass});
 console.log(pass?'PASS':'FAIL',label,'first=',first.slot||first.pending,'result=',JSON.stringify(end.writes),'prompt=',end.dialogs.at(-1));
}
assert.equal(results.length,20);assert.deepEqual(errors,[]);assert.deepEqual(await page.evaluate(()=>qa.issues),[]);
if(process.env.PINGMEE_QA_JSON)fs.writeFileSync(process.env.PINGMEE_QA_JSON,JSON.stringify(results,null,2));
console.log('RESULT',results.filter(x=>x.pass).length,results.length);
assert.deepEqual(results.filter(x=>!x.pass).map(x=>x.label),[]);
}finally{await browser.close();}
})().catch(e=>{console.error(e);process.exitCode=1});
