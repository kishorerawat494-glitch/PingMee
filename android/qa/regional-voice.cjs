const {chromium}=require('playwright'),assert=require('node:assert/strict'),fs=require('node:fs');
(async()=>{
 const b=await chromium.launch({executablePath:process.env.CHROME,args:['--no-sandbox','--disable-gpu','--disable-software-rasterizer','--single-process','--no-zygote']});
 try {
 const p=await b.newPage({viewport:{width:+process.env.WIDTH||390,height:825},timezoneId:'Asia/Kolkata'});
 p.setDefaultTimeout(4400);
 const source=fs.readFileSync('app/src/main/assets/interface.html','utf8').replace("if(isPreview){voiceIdle();voiceQuestion", "if(isPreview&&!window.testMic){voiceIdle();voiceQuestion");
 await p.clock.setFixedTime(new Date('2026-12-06T08:30:00Z'));
 let network=[],errors=[];
 p.on('pageerror',e=>errors.push(e.message));
 await p.route('**/*',r=>r.request().url()==='https://remindai.invalid/'?r.fulfill({contentType:'text/html',body:source}):(network.push(r.request().url()),r.abort()));
 await p.goto('https://remindai.invalid/');
 await p.addStyleTag({content:'.preview-note{display:none!important}'});
 const click=x=>p.locator(x).click(), state=()=>p.evaluate(()=>JSON.parse(RemindNative.state()));
 const base=await state();
 await p.evaluate(()=>{
  window.testMic=true;window.nativeArgs=[];window.say=[];window.pilotCalls=[];
  RemindNative.speak=(text,lang)=>say.push({text,lang});
  RemindNative.open=(act,arg)=>{if(act==='voice'){nativeArgs.push(arg);queueMicrotask(()=>{
     plannerVoiceLanguage('hi-IN','auto');plannerVoiceStatus('Listening','listening');
  });}};
 });
 const setVisit=async (phrase,code)=>{
  await p.evaluate(()=>openSheet(()=>assistant(false)));assert.equal(await p.locator('#inlineVoiceLanguage').inputValue(),'auto');
  await click('#voiceMic');await p.locator('#orbStage[data-phase=listening]').waitFor();
  assert.equal(await p.evaluate(()=>nativeArgs.at(-1)),'auto:en-IN');
  await p.evaluate(([text,tag])=>{plannerVoiceLanguage(tag,'detected');plannerVoicePartial(text);},[phrase,code]);
  assert.notEqual(await p.locator('#voiceLanguageStatus').innerText(),'');
  await p.evaluate(([text,tag])=>plannerVoiceResult(text,tag,true),[phrase,code]);
 };
 const samples=[
 ['bn-IN','আগামীকাল সকাল ৭টায় ওষুধ খাওয়ার কথা মনে করিয়ে দাও','ওষুধ খাওয়ার কথা'],
 ['ta-IN','நாளை காலை 7 மணிக்கு மருந்து எடுத்துக்கொள்ள நினைவூட்டு','மருந்து எடுத்துக்கொள்ள'],
 ['te-IN','రేపు ఉదయం 7 గంటలకు మందు తీసుకోవాలని గుర్తు చేయి','మందు తీసుకోవాలని'],
 ['mr-IN','उद्या सकाळी ७ वाजता औषध घ्यायची आठवण करून दे','औषध घ्यायची'],
 ['gu-IN','કાલે સવારે ૭ વાગ્યે દવા લેવાનું યાદ અપાવજો','દવા લેવાનું'],
 ['kn-IN','ನಾಳೆ ಬೆಳಿಗ್ಗೆ 7 ಗಂಟೆಗೆ ಔಷಧಿ ತೆಗೆದುಕೊಳ್ಳಲು ನೆನಪಿಸು','ಔಷಧಿ ತೆಗೆದುಕೊಳ್ಳಲು']
 ];
 for(const [tag,phrase,title] of samples){
   await setVisit(phrase,tag);
   assert.equal(await p.locator('.result-main strong').textContent(),title,tag);
   assert.match(await p.locator('.result-fields').innerText(),/7:00 AM/);
   assert.match(await p.locator('.result-fields').innerText(),/Tomorrow/);
   assert.equal(await p.evaluate(()=>say.at(-1).lang),tag);
   assert.deepEqual((await state()).tasks,base.tasks);
   if(tag==='ta-IN'){
    if(process.env.SHOTS)await p.screenshot({path:process.env.SHOTS+'/Tamil-Confirmation.png'});
    await click('#confirmSpokenReminder');
    assert.ok((await state()).tasks.some(x=>x.title===title&&x.date==='2026-12-07'&&x.time==='07:00'));
    await click('#undoSpoken');
   }
   await click('#panel [data-close]');
 }
 await setVisit('நாளை 7 மணிக்கு மருந்து எடுத்துக்கொள்ள நினைவூட்டு','ta-IN');
 assert.match(await p.locator('#speakQuestion').innerText(),/காலையா/);
 assert.equal(await p.locator('#confirmSpokenReminder').count(),0);
 await click('#speakTypingToggle');await p.locator('#commandInput').fill('காலை');await click('#commandForm button');
 assert.match(await p.locator('.result-fields').innerText(),/7:00 AM/);
 await click('#panel [data-close]');
 await p.evaluate(()=>{RemindNative.pilotEnabled=()=>true;RemindNative.pilotRequest=(tag,turns)=>pilotCalls.push({tag,turns:JSON.parse(turns)});});
 await setVisit('നാളെ രാവിലെ ഏഴ് മണിക്ക് വീട്ടിൽ വിളിക്കാൻ ഓർമ്മിപ്പിക്കൂ','ml-IN');
 assert.equal(await p.evaluate(()=>pilotCalls.length),0);assert.equal(await p.locator('#askGemini').count(),0);
 assert.match(await p.locator('#commandInput').inputValue(),/നാളെ/);
 assert.equal(await p.locator('html').getAttribute('lang'),'en');
 await click('#panel [data-close]');
 await p.evaluate(()=>{RemindNative.pilotEnabled=()=>false;});
 await setVisit('ਫੇਰ ਦੇਖਦੇ ਹਾਂ','pa-IN');
 assert.equal(await p.locator('#commandInput').inputValue(),'ਫੇਰ ਦੇਖਦੇ ਹਾਂ');
 assert.equal(await p.locator('#confirmSpokenReminder').count(),0);
 await click('#panel [data-close]');
 await p.evaluate(()=>openSheet(()=>assistant(false)));await p.locator('#inlineVoiceLanguage').selectOption('hi-IN');await click('#voiceMic');
 assert.equal(await p.evaluate(()=>nativeArgs.at(-1)),'hi-IN');
 assert.deepEqual((await state()).tasks,base.tasks);
 assert.deepEqual(network,[]);assert.deepEqual(errors,[]);
 console.log('Six regional offline examples, Tamil follow-up/undo, no legacy online controls, editable unsupported text, Auto and manual route with UI locale unchanged.');
 }finally{await b.close();}
})().catch(e=>{console.error(e);process.exit(1)});
