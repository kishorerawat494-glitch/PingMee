const {chromium}=require('playwright'),assert=require('node:assert/strict'),fs=require('node:fs');
(async()=>{
 const b=await chromium.launch({executablePath:process.env.CHROME,args:['--no-sandbox','--disable-gpu','--single-process','--no-zygote']});
 try{
 const p=await b.newPage({viewport:{width:390,height:720},timezoneId:'Asia/Kolkata'}), errors=[];
 p.setDefaultTimeout(3500);p.on('pageerror',e=>errors.push(e.message));
 const html=fs.readFileSync('app/src/main/assets/interface.html','utf8');
 await p.route('**/*',r=>r.request().url().startsWith('https://remindai.invalid/')?r.fulfill({contentType:'text/html',body:html}):r.abort());
 await p.addInitScript(()=>{
  window.qa={starts:[],says:[],saved:[],cue:null,settings:{welcomeSeen:true,uiLocale:'en',language:'en-IN',input:'en-IN',inputAuto:true}};
  window.RemindNative={state:()=>JSON.stringify({tasks:[],events:[],settings:qa.settings,notifications:true,exact:true}),screen:()=>{},accountInfo:()=>JSON.stringify({configured:true,signedIn:true}),
  write:(type,payload)=>{const x=JSON.parse(payload);if(type==='settings')qa.settings=x;if(type==='save'){if(qa.conflict){qa.conflict=false;return 'Another reminder is set for that time. Review before saving.';}if(qa.failSave){qa.failSave=false;return 'Could not save reminder.';}qa.saved.push(x);}return '';},
  open:(action,tag)=>{if(action==='voice'){qa.starts.push(tag);queueMicrotask(()=>plannerVoiceStatus('Listening…','listening'));}},
  speak:(text,tag)=>qa.says.push([text,tag]),speakTurn:(id,text,tag)=>{qa.cue=id;qa.says.push([text,tag]);}};
 });
 await p.clock.setFixedTime(new Date('2026-12-06T08:00:00Z'));await p.goto('https://remindai.invalid/');
 const reset=()=>p.evaluate(()=>{if(!$('sheet').hidden)closeSheet();openSheet(()=>assistant(true));});
 const say=(text,tag='en-IN',detected=false)=>p.evaluate(([text,tag,detected])=>plannerVoiceResult(text,tag,detected),[text,tag,detected]);
 const data=()=>p.evaluate(()=>qa);
 const finishReply=()=>p.evaluate(()=>nativeVoiceTurnEnded(qa.cue,true));
 await reset();await say('Kal sham ke 10 baje Rahul ko call karna');
 let got=await data();assert.equal(got.saved.length,1);assert.deepEqual([got.saved[0].date,got.saved[0].time,got.saved[0].title],['2026-12-07','22:00','Call Rahul']);
 assert.equal(got.says[0][1],'hi-IN');assert.equal(got.starts.length,1);await p.locator('#undoSpoken').waitFor();
 await reset();await say('कल 10 बजे राहुल को कॉल करना');
 got=await data();assert.equal(got.saved.length,1);assert.match(got.says.at(-1)[0],/सुबह या शाम/);
 assert.match(await p.locator('#speakQuestion').innerText(),/सुबह या शाम/);
 assert.equal(await p.locator('#chat').isVisible(),false);
 assert.equal(await p.locator('#commandInput').isVisible(),false);
 assert.equal(got.starts.length,2);await finishReply();assert.equal((await data()).starts.at(-1),'auto:en-IN');
 await say('शाम के दस बजे','hi-IN');got=await data();assert.equal(got.saved.length,2);assert.equal(got.saved.at(-1).time,'22:00');assert.equal(got.starts.length,3);
 assert.equal(await p.locator('.assistant-result.is-latest').isVisible(),true);
 assert.equal(await p.locator('#speakQuestion').isVisible(),false);
 await reset();await say('Kal 10 baje Rahul ko call karna');
 await p.locator('#cancelRecording').click();await finishReply();assert.equal((await data()).starts.length,4);assert.equal((await data()).saved.length,2);
 await reset();await say('Rappelle-moi demain à 18 h 30 de récupérer le colis');
 got=await data();assert.equal(got.saved.length,3);assert.equal(got.saved.at(-1).time,'18:30');assert.equal(got.says.at(-1)[1],'fr-FR');
 await reset();await say('Kal 10 baje Rahul ko call karna');
 for(let i=0;i<7;i++){await finishReply();await say('pata nahi','hi-IN');}
 await finishReply();
 await p.evaluate(()=>plannerVoiceStatus('No speech detected.','idle'));
 assert.equal(await p.evaluate(()=>Boolean(assistantDraft&&spokenSession)),true);
 // Several recognition timeouts must keep the same question and draft.
 for(let i=0;i<4;i++){
  assert.equal(await p.locator('#orbStage').getAttribute('data-phase'),'reply');
  assert.match(await p.locator('#speakQuestion').innerText(),/सुबह या शाम/);
  await finishReply();
  await p.evaluate(()=>plannerVoiceStatus('No speech detected.','idle'));
 }
 assert.equal(await p.locator('#orbStage').getAttribute('data-phase'),'paused');
 assert.equal(await p.locator('#cancelRecording').isVisible(),true);
 await p.locator('#voiceMic').click();
 await p.evaluate(()=>{qa.failSave=true;});
 await say('शाम','hi-IN');
 assert.equal((await data()).saved.length,3,'a failed write must not be reported as saved');
 await finishReply();await say('try again','en-IN');
 assert.equal((await data()).saved.at(-1).time,'22:00');
 assert.equal((await data()).saved.length,4);
 await finishReply();assert.equal(await p.evaluate(()=>voiceActive),false);
 await reset();await say('Kal 10 baje Rahul ko call karna');
 await p.locator('#speakTypingToggle').click();
 await p.locator('#commandInput').fill('शाम');
 await p.locator('#commandInput').press('Enter');
 assert.equal((await data()).saved.length,5,'typing a clarification preserves the spoken draft');
 await reset();await say('Kal sham ke 10 baje Rahul ko call karna');
 await reset();await p.evaluate(()=>{qa.conflict=true;});await say('Kal sham ke 10 baje Rahul ko call karna');
 assert.equal(await p.locator('#orbStage').getAttribute('data-phase'),'reply');
 assert.equal(await p.evaluate(()=>assistantDraft.title),'Call Rahul');
 assert.equal((await data()).saved.length,6,'conflict is not reported as a save');
 await finishReply();await say('शाम के 9 बजे','hi-IN');assert.equal((await data()).saved.at(-1).time,'21:00');
 await reset();await p.evaluate(()=>plannerVoiceStatus('Tap to continue.','paused'));
 assert.equal(await p.locator('#orbStage').getAttribute('data-phase'),'paused');
 await p.locator('#speakTypingToggle').click();await p.locator('#commandInput').fill('Kal sham ke 8 baje Rahul ko call karna');await p.locator('#commandInput').press('Enter');
 assert.equal((await data()).saved.at(-1).time,'20:00');
 // Reported phone case: at 12:38 local, only 2 PM remains today.
 await p.clock.setFixedTime(new Date('2026-12-07T07:08:00Z'));
 let before=(await data()).saved.length;
 await reset();await say('aaj 2 baje ka alarm set karo');
 assert.equal((await data()).saved.length,before+1);
 assert.deepEqual([...(await data()).saved.slice(-1).map(x=>[x.date,x.time,x.alarmMode])],[['2026-12-07','14:00',true]]);
 assert.equal(await p.locator('#speakPeriodOptions').isVisible(),false);
 await reset();await say('आज 2 बजे का अलार्म सेट करो','hi-IN');
 assert.equal((await data()).saved.at(-1).time,'14:00');
 // Tomorrow remains ambiguous; reuse the mic input config, not the TTS language.
 await reset();await say('kal 2 baje ka alarm set karo');
 assert.equal(await p.locator('#speakPeriodOptions').isVisible(),true);
 await finishReply();
 assert.equal((await data()).starts.at(-1),'auto:en-IN');
 await say('shaam');
 assert.equal((await data()).saved.at(-1).time,'14:00');
 // Even if the offline language model fails, selecting AM saves the original draft.
 await reset();await say('kal 2 baje ka alarm set karo');await finishReply();
 await p.evaluate(()=>plannerVoiceStatus('Voice language unavailable','language'));
 assert.equal(await p.locator('#speakPeriodOptions').isVisible(),true);
 await p.locator('[data-speak-period=am]').click();
 assert.equal((await data()).saved.at(-1).time,'02:00');
 // If both times passed, don't change the date or silently save.
 await p.clock.setFixedTime(new Date('2026-12-07T09:30:00Z'));
 before=(await data()).saved.length;
 await reset();await say('aaj 2 baje ka alarm set karo');
 assert.equal((await data()).saved.length,before);
 assert.match(await p.locator('#speakQuestion').innerText(),/दोनों समय/);
 await finishReply();await say('kal subah 6 baje');
 assert.deepEqual([...(await data()).saved.slice(-1).map(x=>[x.date,x.time,x.alarmMode])],[['2026-12-08','06:00',true]]);
 // Before both times, or where the instruction is explicitly AM, never infer PM.
 await p.clock.setFixedTime(new Date('2026-12-07T19:30:00Z')); // Dec 8, 1 AM in India
 before=(await data()).saved.length;
 await reset();await say('aaj 2 baje ka alarm set karo');
 assert.equal((await data()).saved.length,before);
 assert.equal(await p.locator('#speakPeriodOptions').isVisible(),true);
 await p.clock.setFixedTime(new Date('2026-12-07T07:08:00Z'));
 await reset();await say('aaj subah 2 baje ka alarm set karo');
 assert.equal((await data()).saved.length,before);
 assert.equal(await p.locator('#speakPeriodOptions').isVisible(),false);
 assert.deepEqual(errors,[]);console.log('Hinglish 10 PM, Hindi number words, mic waits for playback, cancel, French text fallback and automatic save.');
 }finally{await b.close();}
})().catch(e=>{console.error(e);process.exitCode=1;});
