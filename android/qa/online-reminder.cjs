const {chromium}=require('playwright'),assert=require('node:assert/strict'),fs=require('node:fs');
(async()=>{
 const b=await chromium.launch({executablePath:process.env.CHROME,args:['--no-sandbox','--disable-gpu','--single-process','--no-zygote']});
 try{
 const p=await b.newPage({viewport:{width:390,height:720},timezoneId:'Asia/Kolkata'}),errors=[];
 p.on('pageerror',e=>errors.push(e.message));p.setDefaultTimeout(3000);
 const html=fs.readFileSync('app/src/main/assets/interface.html','utf8');
 await p.route('**/*',r=>r.request().url().startsWith('https://remindai.invalid/')?r.fulfill({contentType:'text/html',body:html}):r.abort());
 await p.addInitScript(()=>{
  window.qa={calls:[],saved:[],batches:[],sign:true,settings:{welcomeSeen:true,uiLocale:'en',language:'en-IN',input:'en-IN',inputAuto:true,onlineReminderHelp:true}};
  window.RemindNative={state:()=>JSON.stringify({tasks:[],events:[],settings:qa.settings,notifications:true,exact:true}),screen:()=>{},accountInfo:()=>JSON.stringify({configured:true,signedIn:qa.sign}),
  write:(type,payload)=>{if(type==='save')qa.saved.push(JSON.parse(payload));if(type==='saveVoiceBatch')qa.batches.push(JSON.parse(payload));return '';},
  open:(action)=>{if(action==='voice')queueMicrotask(()=>plannerVoiceStatus('Listening…','listening'));},
  speak:()=>{},speakTurn:id=>qa.cue=id,liveEnabled:()=>true,onlineReminderTurn:(id,text)=>qa.calls.push({id,text:JSON.parse(text)})};
 });
 await p.clock.setFixedTime(new Date('2026-12-07T07:08:00Z'));await p.goto('https://remindai.invalid/');
 const reset=()=>p.evaluate(()=>{if(!$('sheet').hidden)closeSheet();openSheet(()=>assistant(true));});
 const say=(text,tag='en-IN')=>p.evaluate(([v,t])=>plannerVoiceResult(v,t,true),[text,tag]);
 const respond=value=>p.evaluate(v=>onlineReminderResult(qa.calls.at(-1).id,v),value);
 await reset();await say('aaj 2 baje ka alarm set karo','hi-IN');
 assert.equal(await p.evaluate(()=>qa.saved.length),0,'the alarm must wait for the online turn');
 assert.match(await p.evaluate(()=>qa.calls.at(-1).text.request),/2 baje/);
 await respond({instruction:'Set an alarm today at 3 PM'});
 assert.deepEqual(await p.evaluate(()=>[qa.saved.at(-1).time,qa.saved.at(-1).alarmMode]),['14:00',true],'model output cannot change the requested time or alarm type');
 await reset();await say('Can you help me keep track of the paperwork');
 assert.match(await p.evaluate(()=>qa.calls.at(-1).text.request),/paperwork/);
 assert.equal(await p.evaluate(()=>qa.saved.length),1);
 await respond({question:'When should I remind you about the paperwork?'});
 await p.getByText('When should I remind you about the paperwork?').filter({visible:true}).waitFor();
 await p.evaluate(()=>nativeVoiceTurnEnded(qa.cue,true));
 await say('Tomorrow at 5 PM');assert.match(await p.evaluate(()=>qa.calls.at(-1).text.reply),/5 PM/);
 await respond({instruction:'Remind me to finish the paperwork tomorrow at 5 PM'});
 assert.equal(await p.evaluate(()=>qa.saved.at(-1).time),'17:00');
 assert.equal(await p.evaluate(()=>qa.saved.length),2);
 await reset();await say('Remind me to pack the bag tomorrow');await respond(null);
 assert.equal(await p.evaluate(()=>assistantDraft.title),'Pack the bag');
 assert.equal(await p.evaluate(()=>qa.saved.length),2);
 await reset();await say('There is some paperwork pending');
 await p.locator('#cancelRecording').click();await respond({instruction:'Call Mom tomorrow at 5 PM'});
 assert.equal(await p.evaluate(()=>qa.saved.length),2,'late online response after Cancel cannot write');
 await reset();await say('Remind me to submit the draft tomorrow at 5 PM');
 assert.equal(await p.evaluate(()=>qa.saved.length),2);
 await respond({instruction:'Remind me to submit the draft tomorrow at 5 PM'});
 assert.equal(await p.evaluate(()=>qa.saved.length),3,'clear normal reminder also waits for provider');
 await reset();await say('Set an alarm tomorrow at 6');
 await respond({instruction:'Set an alarm tomorrow at 6'});
 await p.evaluate(()=>nativeVoiceTurnEnded(qa.cue,true));await say('morning');
 assert.equal(await p.evaluate(()=>qa.calls.at(-1).text.reply||qa.calls.at(-1).text.request),'morning');
 assert.match(await p.evaluate(()=>qa.calls.at(-1).text.deviceFollowup),/Morning or evening/);
 await respond({instruction:'Set an alarm tomorrow at 9 PM'});
 assert.equal(await p.evaluate(()=>qa.saved.at(-1).time),'06:00','explicit follow-up is authoritative');
 await reset();
 await p.evaluate(()=>plannerVoiceSessionResult('Wake me tomorrow at 6 AM and then call Rahul tomorrow at 10 AM','en-IN',true));
 assert.equal(await p.evaluate(()=>qa.calls.at(-1).text.hint),'batch');
 assert.equal(await p.evaluate(()=>qa.batches.length),0,'batch must wait for provider');
 await respond(null);
 assert.equal(await p.evaluate(()=>qa.batches.at(-1).rows.length),2);
 await p.evaluate(()=>qa.sign=false);
 const before=await p.evaluate(()=>qa.calls.length);
 await reset();await say('Remind me to pack the bag tomorrow');
 assert.equal(await p.evaluate(()=>qa.calls.length),before,'signed out uses local flow only');
 assert.deepEqual(errors,[]);
 console.log('Gemini center-mic bridge: consent, clarification, successful local write, offline fallback, cancellation, and signed-out guard passed.');
 }finally{await b.close();}
})().catch(e=>{console.error(e);process.exitCode=1;});
