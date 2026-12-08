const {chromium}=require('playwright'),assert=require('node:assert/strict'),fs=require('node:fs');
(async()=>{
 const b=await chromium.launch({executablePath:process.env.CHROME,args:['--no-sandbox','--disable-gpu','--disable-software-rasterizer','--single-process','--no-zygote']});
 const src=fs.readFileSync('app/src/main/assets/interface.html','utf8').replace("if(isPreview){voiceIdle('HTML preview: type below to try the conversation.');return;}","if(isPreview&&!window.testMic){voiceIdle('HTML preview: type below to try the conversation.');return;}");
 try{
 const p=await b.newPage({viewport:{width:+process.env.WIDTH||390,height:815},timezoneId:'Asia/Kolkata'});
 p.setDefaultTimeout(4200);
 await p.clock.setFixedTime(new Date('2026-12-06T08:30:00Z'));
 await p.route('**/*',r=>r.request().url()==='https://remindai.invalid/'?r.fulfill({contentType:'text/html',body:src}):r.abort());
 await p.goto('https://remindai.invalid/');
 const click=x=>p.locator(x).click(), state=()=>p.evaluate(()=>JSON.parse(RemindNative.state()));
 const ask=async t=>{await click('#addBtn');await p.locator('#commandInput').fill(t);await click('#commandForm button');};
 const base=await state();
 await ask('Kal ke liye birthday ka event banaa do ka ko');
 await p.locator('#eventForm').waitFor();
 assert.equal(await p.locator('#eventTitle').inputValue(),'');
 assert.equal(await p.locator('#eventDate').inputValue(),'2026-12-07');
 assert.equal(await p.locator('#eventTime').inputValue(),'');
 assert.equal(await p.locator('#eventType').inputValue(),'Birthday');
 await click('#eventForm button[type=submit]');
 assert.deepEqual((await state()).events,base.events);
 assert.deepEqual((await state()).tasks,base.tasks);
 await click('[data-close]');
 await p.evaluate(()=>{
   window.testMic=true;window.cloudCalls=0;RemindNative.pilotEnabled=()=>true;
   RemindNative.pilotRequest=()=>{cloudCalls++;};
   RemindNative.open=(a)=>{if(a==='voice')queueMicrotask(()=>plannerVoiceStatus('Listening','listening'));if(a==='voice-finish')queueMicrotask(()=>plannerVoiceResult('Kal shaam 5 baje Riya ka birthday event bana do'));};
 });
 await click('#addBtn');
 await p.locator('#orbStage[data-phase=listening]').waitFor();
 await click('#voiceCancel');
 assert.equal(await p.locator('#eventTitle').inputValue(),'Riya’s birthday');
 assert.equal(await p.locator('#eventDate').inputValue(),'2026-12-07');
 assert.equal(await p.locator('#eventTime').inputValue(),'17:00');
 assert.equal(await p.locator('#eventRepeat').inputValue(),'Once');
 assert.ok(await p.locator('#panel').evaluate(x=>x.scrollWidth<=x.clientWidth+1));
 assert.equal(await p.evaluate(()=>cloudCalls),0);
 assert.deepEqual((await state()).events,base.events);
 await p.locator('#eventNotes').fill('Bring a card');
 if(process.env.SHOTS)await p.screenshot({path:process.env.SHOTS+'/Event-Review.png'});
 await click('#eventForm button[type=submit]');
 await p.locator('#eventForm').waitFor({state:'hidden'});
 if(process.env.SHOTS){await p.addStyleTag({content:'.preview-note{display:none!important}'});await p.screenshot({path:process.env.SHOTS+'/Event-Saved.png'});}
 const final=await state();
 assert.equal(final.events.length,base.events.length+1);
 assert.ok(final.events.some(e=>e.title==='Riya’s birthday'&&e.type==='Birthday'&&e.date==='2026-12-07'&&e.time==='17:00'&&e.notes==='Bring a card'));
 assert.deepEqual(final.tasks,base.tasks);
 await p.reload();assert.equal((await state()).events.length,final.events.length);
 await ask('Hello set karo');assert.match(await p.locator('#chat').innerText(),/What should I remind you about/);
 assert.equal(await p.locator('#confirmSpokenReminder').count(),0);await click('#addBtn');
 await ask('Remind me to buy a birthday gift tomorrow at 5 PM');assert.equal(await p.locator('#eventForm').count(),0);await p.locator('#confirmSpokenReminder').waitFor();await click('#addBtn');
 await ask('Parso dopahar 2 baje demo quotation bhejna, note mein GST include karna.');
 assert.match(await p.locator('.result-fields').innerText(),/2:00 PM/);
 assert.equal(await p.locator('.pilot-note').textContent(),'GST include karna');
 assert.deepEqual((await state()).tasks,base.tasks);
 console.log('Verified: exact reported wording opens an unsaved, incomplete Birthday form; complete spoken request saves one Event after review, no duplicate Task/no cloud call; greeting rejected; gift remains a reminder; offline parso, dopahar and separate notes work.');
 }finally{await b.close()}
})().catch(e=>{console.error(e);process.exit(1)});
