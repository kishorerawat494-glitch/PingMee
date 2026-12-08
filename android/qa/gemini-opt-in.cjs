const {chromium}=require('playwright'),assert=require('node:assert/strict'),fs=require('node:fs');
(async()=>{
 const b=await chromium.launch({executablePath:process.env.CHROME,args:['--no-sandbox','--disable-gpu','--single-process','--no-zygote']});
 try{
  const p=await b.newPage({viewport:{width:390,height:690},timezoneId:'Asia/Kolkata'}),errors=[];
  p.setDefaultTimeout(4000);p.on('pageerror',e=>errors.push(e.message));
  const html=fs.readFileSync('app/src/main/assets/interface.html','utf8');
  await p.route('**/*',r=>r.request().url().startsWith('https://remindai.invalid/')?r.fulfill({contentType:'text/html',body:html}):r.abort());
  await p.clock.setFixedTime(new Date('2026-12-06T08:00:00Z'));
  await p.addInitScript(()=>{
   window.accountSignedIn=true;
   window.calls=[];window.writes=[];
   window.RemindNative={
     state:()=>JSON.stringify({tasks:[],events:[],checklists:[],notifications:true,exact:true,settings:{uiLocale:'en'}}),
     screen:()=>{},open:()=>{},accountInfo:()=>JSON.stringify({configured:true,signedIn:window.accountSignedIn}),pilotEnabled:()=>window.accountSignedIn,
     pilotRequest:(tag,payload)=>{calls.push(JSON.parse(payload));setTimeout(()=>nativePilotResult(tag,{status:'ready',draft:{title:'Water the plants',date:'2026-12-07',time:'08:00',notes:null}},null),0);},
     pilotVoiceTranslate:target=>{calls.push({voiceTarget:target});setTimeout(()=>voiceTranslationCaption('Bonjour, test vocal.'),0);},
     pilotTranslate:(tag,text,target)=>{calls.push({text,target});setTimeout(()=>nativeTranslationResult(tag,{text:'Je récupère le colis demain.',target},null),0);},
     write:(action,data)=>{writes.push([action,JSON.parse(data)]);return '';}
   };
  });
  await p.goto('https://remindai.invalid/');
  await p.locator('#settingsBtn').click();await p.locator('.profile-footer [data-page=Settings]').click();assert.equal(await p.locator('#geminiAuto').isChecked(),false);assert.equal(await p.getByText('Connect Gemini',{exact:true}).count(),0);
  await p.locator('#backSettings').click();await p.evaluate(()=>openSheet(()=>assistant(false)));
  await p.locator('#commandInput').fill('Call Rahul tomorrow at 6:00 am');await p.locator('#commandForm button').click();
  assert.equal(await p.locator('#confirmSpokenReminder').count(),1);
  assert.equal(await p.evaluate(()=>calls.length),0);
  await p.locator('#panel [data-close]').click();await p.evaluate(()=>openSheet(()=>assistant(false)));
  const typed='Before I leave tomorrow, make sure I water the plants around breakfast.';
  await p.locator('#commandInput').fill(typed);await p.locator('#askGemini').click();
  await p.locator('#confirmSpokenReminder').waitFor();
  assert.deepEqual(await p.evaluate(()=>calls),[[typed]]);
  assert.equal(await p.evaluate(()=>writes.filter(w=>w[0]==='save').length),0);
  await p.locator('#confirmSpokenReminder').click();
  assert.equal(await p.evaluate(()=>writes.filter(w=>w[0]==='save').length),1);
  await p.locator('#panel [data-close]').click();await p.evaluate(()=>openSheet(()=>assistant(false)));
  await p.locator('#commandInput').fill('I will pick up the parcel tomorrow.');
  await p.locator('#geminiTarget').selectOption('fr');await p.locator('#translateGemini').click();
  await p.getByText('Je récupère le colis demain.',{exact:true}).waitFor();
  assert.deepEqual(await p.evaluate(()=>calls.at(-1)),{text:'I will pick up the parcel tomorrow.',target:'fr'});
  assert.equal(await p.locator('#confirmSpokenReminder').count(),0);
  assert.equal(await p.evaluate(()=>writes.filter(w=>w[0]==='save').length),1);

  await p.locator('#translateGeminiVoice').click();
  await p.getByText('Bonjour, test vocal.',{exact:true}).waitFor();
  assert.deepEqual(await p.evaluate(()=>calls.at(-1)),{voiceTarget:'fr'});
  assert.equal(await p.evaluate(()=>writes.filter(w=>w[0]==='save').length),1);
  await p.locator('#panel [data-close]').click();
  await p.evaluate(()=>window.accountSignedIn=false);
  await p.evaluate(()=>openSheet(()=>assistant(false)));
  assert.equal(await p.locator('#askGemini,#translateGemini,#translateGeminiVoice').count(),0);
  await p.locator('#panel [data-close]').click();
  await p.evaluate(()=>{page='Settings';render();});
  await p.getByText('Sign in to use Gemini. Reminders still work offline.',{exact:true}).waitFor();
  assert.equal(await p.locator('#geminiAuto').count(),0);
  assert.deepEqual(errors,[]);
  console.log('Gemini opt-in: offline Send never calls Gemini, explicit tap sends only selected text, no save before review.');
 }finally{await b.close();}
})().catch(e=>{console.error(e);process.exitCode=1;});
