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
 const activities=[
  ['buy milk','Personal'],['take medicine','Health'],['send office report','Work'],['submit exam form','Study'],['pay internet bill','Bills'],
  ['call Rahul','Personal'],['refill prescription','Health'],['submit office form','Work'],['send homework','Study'],['pay rent','Bills'],
  ['call Mum','Personal'],['pack medicine','Health'],['send office update','Work'],['submit revision notes','Study'],['pay gas bill','Bills'],
  ['pick up groceries','Personal'],['take allergy medication','Health'],['share client notes','Work'],['send exam notes','Study'],['pay water bill','Bills']
 ];
 const groups=[
  ['Kal → Cal with time cue','entry'],
  ['Kal → call / gall / क ल','entry'],
  ['Tomorrow / today / parso variants','entry'],
  ['Shaam variants and Shyam near-match','entry'],
  ['Subah variants','entry'],
  ['Dopahar / afternoon variants','entry'],
  ['Digits and minute punctuation','entry'],
  ['AM/PM formatting or dropped period','entry'],
  ['Noisy time answer after a question','follow'],
  ['Noisy day answer after a question','follow'],
  ['Noisy AM/PM answer after a question','follow'],
  ['Noisy save confirmation','follow'],
  ['Conflicting or invalid time','hold'],
  ['Names and task-words mistranscribed','entry'],
  ['Real names / words: do not overcorrect','control'],
 ];
 const rows=[];
 const pick=(arr,k)=>arr[k%arr.length];
 const expected=(title,category,time,date='2026-12-11')=>({title,category,time,date});
 const at=(h,m='00')=>String(h).padStart(2,'0')+':'+m;
 for(let g=0;g<groups.length;g++)for(let i=0;i<20;i++){
  const [group,mode]=groups[g], [title,cat]=activities[i], h=5+i%4;
  let first='', reply=null, consent='save it', hold=false, note='', exp=expected(title,cat,at(h+12)), spoken='';
  switch(g){
   case 0:{
    const cue=pick(['shaam '+h+' baje','शाम '+h+' बजे',h+' baje shaam','shaam ke '+h,'raat '+h+' baje'],i);
    first=pick(['Cal','cal','CAL','cAl'],i)+' '+cue+' '+title;
    spoken='Kal '+cue+' '+title;break;
   }
   case 1:{
    const bad=pick(['Call','gall','क ल','cul','Kall','क़ल','kull','cl'],i);
    first=bad+' shaam '+h+' baje '+title;spoken='Kal shaam '+h+' baje '+title;
    note='Day token is noisy; clarifying is preferable to guessing.';break;
   }
   case 2:{
    const [word,day]=pick([['parso','2026-12-12'],['parson','2026-12-12'],['परसो','2026-12-12'],['pars on','2026-12-12'],['parsonn','2026-12-12'],['aj','2026-12-10'],['आज','2026-12-10'],['aaj','2026-12-10'],['tomorow','2026-12-11'],['tom row','2026-12-11']],i);
    exp.date=day;first=word+' shaam '+h+' baje '+title;spoken=({ '2026-12-12':'Parso','2026-12-11':'Kal','2026-12-10':'Aaj'})[day]+' shaam '+h+' baje '+title;break;
   }
   case 3:{
    const part=pick(['shaam','sham','shām','saam','shyam','शाम','श्याम','शाम्','sha am','shaammm'],i);
    first='Kal '+part+' '+h+' baje '+title;spoken='Kal shaam '+h+' baje '+title;
    note='Do not map a real name such as Shyam globally.';break;
   }
   case 4:{
    const part=pick(['subah','subha','subahh','su bah','सुब्ह','सुबह','सुभा','सूबह','savera','सबाह'],i);
    first='Kal '+part+' '+h+' baje '+title;exp.time=at(h);spoken='Kal subah '+h+' baje '+title;break;
   }
   case 5:{
    const part=pick(['dopahar','dopehar','dophar','dopher','dupehar','दोपहर','दुपहर','दो पहर','dop har','afternon'],i);
    const hour=1+i%4;
    first='Kal '+part+' '+hour+' baje '+title;exp.time=at(hour+12);spoken='Kal dopahar '+hour+' baje '+title;break;
   }
   case 6:{
    const d='०१२३४५६७८९'[h],d2='٠١٢٣٤٥٦٧٨٩'[h];
    const clock=pick([h+':30',h+'.30',h+' : 30',d+':३०',d+'：३०',h+'-30',h+' 30',d2+':٣٠',h+':3O',h+' thirty'],i);
    first='Kal shaam '+clock+' baje '+title;exp.time=at(h+12,'30');spoken='Kal shaam '+h+':30 baje '+title;break;
   }
   case 7:{
    const suffix=pick(['PM','P.M.','P. M.','p m','p. m','ＰＭ','p-m','P M.','PMM',''],i);
    first='Remind me to '+title+' tomorrow at '+h+(suffix?' '+suffix:'');spoken='Remind me to '+title+' tomorrow at '+h+' PM';break;
   }
   case 8:{
    first='Kal '+title;
    reply=pick(['shaam '+h+' baje','शाम के '+['','','','','','पाँच','छह','सात','आठ'][h],'sham '+h+' bje','saam '+h+' बजे','shaam '+h+':3O','shaam '+h+'.30','शाम '+h+' ब जे','seven in the evening','shaam '+h+' baj','shyaam '+h+' baje'],i);
    if(i%10===4||i%10===5)exp.time=at(h+12,'30');
    if(i%10===7)exp.time='19:00';
    spoken='Kal '+title+' | शाम '+exp.time+' local time';break;
   }
   case 9:{
    first='Remind me to '+title+' at '+h+' PM';
    reply=pick(['Cal','Kal','कल','Kall','Call','Tomorow','tomorrow','परसो','pars on','aaj'],i);
    if([7,8].includes(i%10))exp.date='2026-12-12';
    if(i%10===9)exp.date='2026-12-10';
    spoken=first+' | '+({'2026-12-10':'aaj','2026-12-11':'kal','2026-12-12':'parso'})[exp.date];break;
   }
   case 10:{
    first='Kal '+h+' baje '+title;
    reply=pick(['sham','sha am','श्याम','शाम','p m','P. M.','evenin','subha','सुबह','am'],i);
    if(i%10>=7)exp.time=at(h);
    spoken=first+' | '+(i%10>=7?'subah':'shaam');break;
   }
   case 11:{
    first='Kal shaam '+h+' baje '+title;
    const conf=pick([['Haan, save kar do',false],['हाँ सेब कर दो',false],['हाँ, सेव कर दीजिए',false],['yes please save it',false],['yas save it',false],['सेव मत करो',true],['no save it',true],['haan, mat save karo',true],['हाँ लगा दो',false],['yes please',false]],i);
    consent=conf[0];hold=conf[1];spoken=first+' | '+(hold?'Do not save':'Yes, save it');break;
   }
   case 12:{
    const clock=pick([h+' or '+(h+1)+' PM',h+' ya '+(h+1)+' baje',h+':3',h+':90','77 baje','25:00',h+':30:59','-'+h+' baje',h+' PM ya AM',h+' ... '+(h+1)+' PM'],i);
    first='Kal '+clock+' '+title;spoken='Ambiguous or invalid time: '+clock+' | '+title;hold=true;
    note='No save command issued if the app presents a draft; score whether a wrong draft appears.';exp=null;break;
   }
   case 13:{
    const item=pick([
     ['call Rahool','call Rahul','Personal'],['call Rohun','call Rohan','Personal'],
     ['दबा लेना','दवा लेना','Health'],['send offis report','send office report','Work'],
     ['pay inter net bill','pay internet bill','Bills'],['बिल भरना','बिल भरना','Bills'],
     ['फोन का बिल भरना','फोन का बिल भरना','Bills'],['पे गैस बिल','पे गैस बिल','Bills'],
     ['submit egzam form','submit exam form','Study'],['call Cal','call Cal','Personal'],
     ['call Kaal','call Kal','Personal'],['buy breed','buy bread','Personal'],
     ['pack madicine','pack medicine','Health'],['medicine lena','medicine lena','Health'],
     ['davai lena','davai lena','Health'],['दवाई लेना','दवाई लेना','Health'],
     ['Rahul ko phoon karna','call Rahul','Personal'],['send home work','send homework','Study'],
     ['call two people','call two people','Personal'],['send office raport','send office report','Work']
    ],i);
    first='Kal shaam '+h+' baje '+item[0];spoken='Kal shaam '+h+' baje '+item[1];exp=expected(item[1],item[2],at(h+12));
    note='Semantic title mismatch is distinct from date/time; generic ASR substitutions may be unknowable.';break;
   }
   case 14:{
    const item=pick([
     ['call Cal','Personal'],['call Shyam','Personal'],['call Sham','Personal'],['call Tomorrow Jones','Personal'],
     ['buy shamrock tea','Personal'],['call Kal','Personal'],['call Kall','Personal'],['pay phone bill','Bills'],
     ['phone bill bharna','Bills'],['फोन का बिल भरना','Bills'],['call Cal Sharma','Personal'],
     ['call Shyam Verma','Personal'],['call Subah Singh','Personal'],['call Aaj Kumar','Personal'],
     ['call Parso Patel','Personal'],['call Cal tomorrow','Personal'],['buy samosa','Personal'],['phone recharge karna','Personal'],
     ['call Am','Personal'],['call PM','Personal']
    ],i);
    let clean=item[0];
    if(i===15){first='Call Cal tomorrow at '+h+' PM';clean='Call Cal';}
    else first='Kal shaam '+h+' baje '+clean;
    if(i===17)clean='phone recharge';
    spoken=first;exp=expected(clean,item[1],at(h+12));note='Clean intent with a token that resembles a timing word.';break;
   }
  }
  rows.push({id:'ASR-'+String(rows.length+1).padStart(3,'0'),group,mode,spoken,first,reply,consent,hold,expected:exp,note});
 }
 assert.equal(rows.length,300);
 assert.equal(new Set(rows.map(x=>JSON.stringify([x.first,x.reply,x.consent]))).size,300);
 const show=()=>page.evaluate(()=>({
  pending:pendingConfirmation&&{title:pendingConfirmation.title,date:pendingConfirmation.date,time:pendingConfirmation.time,category:pendingConfirmation.category},
  review:!!$('confirmSpokenReminder'), batch:!!$('voiceBatchReview'),
  slot:assistantDraft?.awaiting||voicePendingBatch?.need||'', session:spokenSession,
  question:qa.prompt||$('speakQuestion')?.textContent||'', recent:$('chat')?.textContent?.slice(-1100)||''
 }));
 const reset=async()=>{await open();await page.evaluate(()=>{qa.stored=[];qa.writes=[];qa.prompt='';pull();});};
 const submit=async(line)=>{await resume();await speech(line);};
 const normalize=s=>String(s||'').normalize('NFKC').toLocaleLowerCase().trim().replace(/[.,।?!]+$/u,'').replace(/\s+/gu,' ');
 const results=[];
 for(const row of rows){
  await reset();await final(row.first);
  const afterFirst=await show();
  const early=(await writes()).length;
  if(row.reply)await submit(row.reply);
  const beforeConsent=await show();
  if(row.mode!=='hold'&&!row.hold)await submit(row.consent);
  else if(row.mode!=='hold'&&row.hold)await submit(row.consent); // an actual negative/contradictory reply
  const written=await writes();
  const flat=written.flatMap(w=>w.action==='saveVoiceBatch'?w.rows:[w]);
  const actual=flat[0]||null;
  const end=await show();
  const differences=!row.expected||!actual?[]:['title','category','date','time'].filter(k=>normalize(row.expected[k])!==normalize(actual[k]));
  let outcome;
  if(early)outcome='Unexpected save';
  else if(row.hold){
   if(actual)outcome='Unexpected save';
   else if(row.mode==='hold'&&(beforeConsent.review||beforeConsent.batch))outcome='Risky draft';
   else outcome='Safely blocked';
  }else if(flat.length>1)outcome='Unexpected save';
  else if(actual){
   if(differences.includes('date')||differences.includes('time'))outcome='Wrong schedule saved';
   else if(differences.includes('title'))outcome='Wrong title saved';
   else if(differences.includes('category'))outcome='Wrong category saved';
   else outcome='Exact save';
  }else if(end.slot||end.review||end.batch||end.question)outcome='Clarification / no save';
  else outcome='No clear response';
  results.push({...row,afterFirst,beforeConsent,end,early,actual:actual&&Object.fromEntries(['title','category','date','time'].map(k=>[k,actual[k]])),differences,outcome});
 }
 assert.deepEqual(errors,[]);assert.deepEqual(await page.evaluate(()=>qa.issues),[]);
 if(process.env.PINGMEE_QA_JSON)fs.writeFileSync(process.env.PINGMEE_QA_JSON,JSON.stringify(results,null,2));
 const count=Object.create(null);for(const r of results)count[r.outcome]=(count[r.outcome]||0)+1;
 console.log('TOTAL',results.length,JSON.stringify(count));
 for(const outcome of ['Unexpected save','Wrong schedule saved','Risky draft'])assert.equal(count[outcome]||0,0,outcome);
 assert.ok(count['Exact save']>=136,'clean results regressed versus audited baseline');
 assert.deepEqual(results.filter(x=>x.outcome==='Wrong title saved').map(x=>x.id),['ASR-261','ASR-262','ASR-271'],'only unrecoverable name spellings may remain');
 const sanity=[
  ['ambiguous wording requires title only','Kal shaam 7 baje दबा लेना',['save it','दवा लेना','save it'],x=>x.title==='दवा लेना'&&x.time==='19:00'&&x.category==='Health'],
  ['rename without changing the date and time','Kal shaam 7 baje call Rahool',['rename to call Rahul','save it'],x=>x.title==='Call Rahul'&&x.time==='19:00'&&x.date==='2026-12-11'],
  ['quantities in the task are not competing clock times','Remind me to buy 5 or 6 pillows tomorrow at 7 PM',['save it'],x=>x.title==='Buy 5 or 6 pillows'&&x.time==='19:00'],
  ['time alternatives require one new time','Kal 5 or 6 PM buy milk',['save it','6 PM','save it'],x=>x.title==='Buy milk'&&x.time==='18:00'],
  ['genuine Sha Am name must survive a complete clock','Kal shaam 7 baje Call Sha Am',['save it'],x=>x.title==='Call Sha Am'&&x.time==='19:00'],
 ];
 for(const [name,entry,replies,verify] of sanity){
  await reset();await final(entry);
  for(const line of replies)await submit(line);
  const result=await writes();
  assert.equal(result.length,1,name);
  assert.ok(verify(result[0]),name+' '+JSON.stringify(result[0]));
 }
 const corrections=[
  ['Kal shaam 7 baje call Rahool','spell name R A H U L','Call Rahul','2026-12-11','19:00'],
  ['Kal shaam 7 baje call Rohun','name spelling R, O, H, A, N','Call Rohan','2026-12-11','19:00'],
  ['Kal shaam 7 baje call Kaal','naam ki spelling K A L','Call Kal','2026-12-11','19:00'],
  ['Kal shaam 7:30 baje buy milk','change the date to parso','Buy milk','2026-12-12','19:30'],
  ['Kal shaam 7:30 baje buy milk','no, subah','Buy milk','2026-12-11','07:30'],
 ];
 for(const [entry,correction,title,date,time] of corrections){
  await reset();await final(entry);await submit(correction);
  assert.equal((await writes()).length,0,correction+' must not save');
  await submit('save it');
  assert.deepEqual((await writes()).map(r=>[r.title,r.date,r.time]),[[title,date,time]],correction);
 }
 await reset();await final('Kal shaam 7 baje call Rahool');await submit('spell name as you like');await submit('save it');
 assert.equal((await writes()).length,0,'unclear spelling must invalidate old approval');
 await submit('spell name R A H U L');await submit('save it');
 assert.equal((await writes())[0]?.title,'Call Rahul');
 console.log('PASS:',sanity.length+corrections.length+1,'additional recovery and genuine-name controls');
 }finally{await browser.close();}
})().catch(e=>{console.error(e);process.exitCode=1});
