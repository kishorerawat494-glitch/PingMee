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
 // 8 scenario groups × 6 contexts × 5 reminders. Six cultures of wording are
 // intentionally rotated within groups, not just permutations of the same utterance.
 const byCategory=[
  {category:'Personal', en:['buy milk','call Rahul','pick up groceries','call Mum','buy fruit','call Rohan'],hi:['दूध खरीदना','राहुल को कॉल करना','सब्ज़ी खरीदना','माँ को कॉल करना','फल खरीदना','रोहन को कॉल करना']},
  {category:'Health',en:['take medicine','refill prescription','pack medicine','take allergy medication','collect medicine','take medication'],hi:['दवा लेना','डॉक्टर की पर्ची लेना','दवा रखना','दवाई लेना','दवा खरीदना','दवा ले आना']},
  {category:'Work',en:['send office report','call office client','submit office form','send office update','call client','submit office report'],hi:['ऑफिस रिपोर्ट भेजना','ऑफिस में कॉल करना','ऑफिस फॉर्म जमा करना','ऑफिस का अपडेट भेजना','ऑफिस को कॉल करना','ऑफिस रिपोर्ट जमा करना']},
  {category:'Study',en:['submit exam form','send homework','submit revision notes','buy exam guide','send exam notes','submit homework'],hi:['परीक्षा फॉर्म जमा करना','होमवर्क भेजना','परीक्षा नोट्स जमा करना','परीक्षा की किताब खरीदना','परीक्षा नोट्स भेजना','होमवर्क जमा करना']},
  {category:'Bills',en:['pay electricity bill','pay internet bill','pay gas bill','pay rent','pay water bill','pay phone bill'],hi:['बिजली बिल भरना','इंटरनेट बिल भरना','गैस बिल भरना','किराया भरना','पानी का बिल भरना','फोन का बिल भरना']},
 ];
 const groupNames=['every task shares the time','different times','two days','English words for time','Hindi words or digits for time','last task needs only time','change one row before confirming','repeat and priority'];
 const cap=s=>s[0].toLocaleUpperCase()+s.slice(1);
 const title=s=>{
  const call=s.match(/^(.+?)\s+को\s+कॉल\s+करना$/u);
  const enCall=s.match(/^call (.+)$/i);
  return call||enCall?'Call '+(call||enCall)[1].split(' ').map(cap).join(' '):cap(s.replace(/\s+करना$/u,''));
 };
 const pad=n=>String(n).padStart(2,'0');
 const hoursEN=['','one','two','three','four','five','six','seven','eight','nine','ten','eleven','twelve'];
 const hoursHI=['','एक','दो','तीन','चार','पाँच','छह','सात','आठ','नौ','दस','ग्यारह','बारह'];
 const localDigits=s=>String(s).replace(/\d/g,n=>'०१२३४५६७८९'[Number(n)]);
 const reset=async()=>{await page.evaluate(()=>{qa.stored=[];qa.writes=[];pull();});await open();};
 const submit=async(line)=>{await resume();await speech(line);};
 const log=[];
 let planned=0;const failedGroups=[];
 for(let group=0;group<groupNames.length;group++)for(let variant=0;variant<6;variant++){
  const slots=[];
  const rotation=(group+variant)%5;
  for(let pos=0;pos<5;pos++){
   const data=byCategory[(pos+rotation)%5], selection=(variant+group)%6;
   const useHi=group===4||((pos+variant+group)%3===0&&group!==3&&group!==5&&group!==7);
   const useHinglish=!useHi&&group!==3&&group!==5&&group!==7&&(pos+variant)%3===1;
   const disp=(group===0?7:5+pos)+(variant%2);
   const period=group===3&&pos%2===0?'am':'pm';
   const minute=group<=2&&group!==0&&pos%2===1?30:0;
   const afterTomorrow=group===2&&pos%2===1;
   const {category}=data, label=useHi?data.hi[selection]:data.en[selection];
   const date=afterTomorrow?'2026-12-12':'2026-12-11';
   const time=pad(disp+(period==='pm'?12:0))+':'+pad(minute);
   const repeat=group===7&&pos%2===0?'daily':'none';
   const priority=group===7?(pos===0?'urgent':pos===2?'high':pos===4?'low':'medium'):'medium';
   const prep=repeat==='daily'?'daily ':'';
   const importance=({urgent:'urgent ',high:'high priority ',low:'low priority '})[priority]||'';
   const enClock=group===3?'at '+hoursEN[disp]+' in the '+(period==='am'?'morning':'evening'):'at '+disp+(minute?':30':'')+' '+period.toUpperCase();
   const hiClock=group===4?(pos%2?'शाम '+hoursHI[disp]+' बजे':'शाम के '+hoursHI[disp]):'शाम '+localDigits(disp)+(minute?':३०':'')+' बजे';
   const words=useHi?(afterTomorrow?'परसों':'कल')+' '+hiClock+' '+label:
    useHinglish?(afterTomorrow?'Parso':'Kal')+' shaam '+disp+(minute?':30':'')+' baje '+label:
    'Remind me to '+label+' '+(afterTomorrow?'day after tomorrow':'tomorrow')+' '+enClock+' '+prep+importance;
   slots.push({words:words.trim(),title:title(label),category,date,time,repeat,priority});
  }
  planned+=slots.length;
  const expected=slots.map(({words,...row})=>row);
  const turns=slots.map(x=>x.words);
  if(group===5)turns[4]='Remind me to '+slots[4].title;
  const request=turns.join(group===5?' and then ':'; ');
  const id='Group '+(group+1)+', context '+(variant+1)+': '+groupNames[group];
  try{
   await reset();await final(request);
   assert.equal((await writes()).length,0,'not saved before confirmation');
   if(group===5){
    assert.deepEqual(await page.evaluate(()=>[voicePendingBatch?.i,voicePendingBatch?.need]),[4,'time']);
    await submit((9+(variant%2))+' PM');
    expected[4].time=pad(21+(variant%2))+':00';
   }
   assert.equal(await page.locator('#voiceBatchReview input[type=time]').count(),5,'five-item review');
   if(group===6){
    await page.locator('#voiceBatchReview input[aria-label="time 3"]').fill('22:15');
    await page.locator('#voiceBatchReview button').first().click();
    assert.equal((await writes()).length,0,'editing requires fresh confirmation');
    expected[2].time='22:15';
    await page.locator('#voiceBatchReview button').first().click();
   } else await submit(['save it','हाँ, सेव कर दो','Haan, set kar do','Yes, please save it','confirm','हाँ लगा दो'][variant]);
   const captured=await writes();
   assert.equal(captured.length,1,'one atomic batch save');
   assert.equal(captured[0].action,'saveVoiceBatch');
   const rows=captured[0].rows.map(({title,category,date,time,repeat,priority})=>({title,category,date,time,repeat,priority}));
   for(let i=0;i<5;i++)log.push({id,request,task:i+1,pass:JSON.stringify(rows[i])===JSON.stringify(expected[i]),expected:expected[i],actual:rows[i]});
   assert.deepEqual(rows,expected);
   if(group===0){
    assert.equal(new Set(rows.map(x=>x.time)).size,1);
    assert.equal(await page.evaluate(()=>tasks[0].category),'Health');
   }
   await speech('save it');
   assert.equal((await writes()).length,1,'late duplicate callback ignored');
   console.log('PASS',id);
  }catch(e){
   failedGroups.push(id);
   const detail=await page.evaluate(()=>({question:$('speakQuestion')?.textContent,need:voicePendingBatch?.need,current:voicePendingBatch?.i,review:!!$('voiceBatchReview'),confirmation:pendingConfirmation?.title}));
   console.error('FAIL',id, e.message,JSON.stringify(detail));
   if(!log.some(r=>r.id===id))for(let i=0;i<5;i++)log.push({id,request,task:i+1,pass:false,expected:expected[i],error:e.message,detail});
  }
 }
 assert.equal(planned,240);
 assert.equal(log.length,240);
 if(process.env.PINGMEE_QA_JSON)fs.writeFileSync(process.env.PINGMEE_QA_JSON,JSON.stringify(log,null,2));
 const pass=log.filter(r=>r.pass).length;
 console.log('RESULT:',pass+'/'+planned,'individual tasks matched title, date, time, category, repeat and priority');
 assert.equal(pass,planned);
 assert.deepEqual(failedGroups,[]);
 assert.deepEqual(await page.evaluate(()=>qa.issues),[]);
 assert.deepEqual(errors,[]);
 }finally{await browser.close();}
})().catch(e=>{console.error(e);process.exitCode=1});
