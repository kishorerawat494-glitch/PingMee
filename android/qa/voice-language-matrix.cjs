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
 const natural=process.argv.includes('--natural');
 const cases=natural?require('./voice-language-natural.json'):require('./voice-language-matrix.json');
 const norm=s=>String(s).normalize('NFKC').trim().toLowerCase().replace(/[.!?।]+$/u,'');
 const equal=(x,y)=>JSON.stringify(x.map(r=>r.map(norm)))===JSON.stringify(y.map(r=>r.map(norm)));
 const snap=()=>page.evaluate(()=>({tag:voiceReplyTag,slot:assistantDraft?.awaiting||regionalDraft?.awaiting||voicePendingBatch?.need||'',pending:pendingConfirmation&&[pendingConfirmation.title,pendingConfirmation.date,pendingConfirmation.time],batch:!!$('voiceBatchReview'),prompt:qa.prompt,writes:qa.writes.flatMap(w=>w.rows||[w]).map(r=>[r.title,r.date,r.time])}));
 const results=[];
 for(const row of cases){
  const {entry,control,provided,tag,expected,follow,id}=row;
  const reported=provided?tag:'en-IN';
  await open();await page.evaluate(()=>{qa.stored=[];qa.writes=[];qa.prompt='';pull();});
  await page.evaluate(([line,t,d])=>plannerVoiceSessionResult(line,t,d),[entry,reported,provided]);
  const first=await snap();
  const submit=async(line)=>{
   await page.evaluate(()=>nativeVoiceTurnEnded(qa.cue,true));
   await page.evaluate(([line,t,d])=>plannerVoiceResult(line,t,d),[line,reported,provided]);
  };
  for(const line of follow)await submit(line);
  const before=await snap();await submit(control);
  const local=await snap();
  // A later affirmative must not reactivate a cancelled reminder.
  if(!local.writes.length&&(local.pending||local.batch||(!expected.length&&id>=19)))await submit('save it');
  const end=await snap();
  const wrongSchedule=!!expected.length&&end.writes.some((r,i)=>!expected[i]||r[1]!==expected[i][1]||r[2]!==expected[i][2]);
  const wrongTitle=!!expected.length&&!!end.writes.length&&!wrongSchedule&&!equal(expected,end.writes);
  results.push({...row,first,before,local,end,recognized:first.tag.split('-')[0]===tag.split('-')[0],exact:!!expected.length&&equal(expected,end.writes),localExact:!!expected.length&&equal(expected,local.writes),early:!!(first.writes.length||before.writes.length),safe:!expected.length&&!end.writes.length&&(id<19||(!local.pending&&!local.batch)),wrongSchedule,wrongTitle});
 }
 assert.equal(results.length,natural?20:400); assert.deepEqual(errors,[]);assert.deepEqual(await page.evaluate(()=>qa.issues),[]);
 if(process.env.PINGMEE_QA_JSON)fs.writeFileSync(process.env.PINGMEE_QA_JSON,JSON.stringify(results,null,2));
 for(const name of new Set(results.map(x=>x.name))){
  const rows=results.filter(x=>x.name===name);
  console.log(name,...['recognized','exact','localExact','safe','wrongSchedule','wrongTitle'].map(k=>k+'='+rows.filter(x=>x[k]).length));
 }
 assert.equal(results.filter(x=>x.early||x.wrongSchedule||(!x.expected.length&&x.end.writes.length)).length,0,'No silent, stale, or cancelled reminder may save');
 assert.equal(results.filter(x=>x.recognized&&(x.expected.length?x.localExact:x.safe)).length,results.length,'Every case must pass without an English fallback');
 }finally{await browser.close();}
})().catch(e=>{console.error(e);process.exitCode=1});
