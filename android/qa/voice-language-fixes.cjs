const {chromium}=require('playwright'),assert=require('node:assert/strict'),fs=require('node:fs');
(async()=>{
 const b=await chromium.launch({executablePath:process.env.CHROME,args:['--no-sandbox','--disable-gpu','--single-process','--no-zygote']});
 try{
 const p=await b.newPage({viewport:{width:390,height:725},timezoneId:'Asia/Kolkata'}),errors=[];
 p.setDefaultTimeout(3500);p.on('pageerror',x=>errors.push(x.message));
 const html=fs.readFileSync('app/src/main/assets/interface.html','utf8');
 await p.route('**/*',r=>r.request().url().startsWith('https://remindai.invalid/')?r.fulfill({contentType:'text/html',body:html}):r.abort());
 await p.clock.setFixedTime(new Date('2026-12-06T08:00:00Z'));
 await p.goto('https://remindai.invalid/');
 const check=await p.evaluate(()=>{
  const cases=['6:00 a.m','6:00 A.M bataya to','6:00 a. m.','6:00 p.m.','6:00','6:00 AM'];
  return cases.map(q=>{const f=assistantSlots(q,true);return [f.hour,f.minute,f.period];});
 });
 assert.deepEqual(check,[[6,0,'am'],[6,0,'am'],[6,0,'am'],[6,0,'pm'],[6,0,null],[6,0,'am']]);
 for(const [lang,phrase,title,time] of [
 ['fr','Rappelle-moi demain à 6 h du matin de prendre mon traitement','de prendre mon traitement','06:00'],
 ['es','Recuérdame mañana a las 18:30 entregar el paquete','entregar el paquete','18:30'],
 ['de','Erinnere mich morgen um 18:30 Uhr das Paket abzuholen','das Paket abzuholen','18:30'],
 ['pt','Lembre-me amanhã às 18:30 de buscar o pacote','de buscar o pacote','18:30'],
 ['id','Ingatkan saya besok pukul 18:30 ambil paket','ambil paket','18:30']]){
  const got=await p.evaluate(([lang,phrase])=>{const lex=REGIONAL_VOICE[lang],f=parseRegionalSlots(phrase,lex);return [regionalLexicon(phrase,lex.tag),f.title,f.date,[f.hour,f.minute].map(n=>String(n).padStart(2,'0')).join(':'),f.conflict];},[lang,phrase]);
  assert.deepEqual(got,[lang,title,'2026-12-07',time,false]);
 }
 await p.evaluate(()=>openSheet(()=>assistant(false)));
 const input=p.locator('#commandInput'), send=p.locator('#commandForm button');
 await send.click();assert.equal(await p.locator('#commandInput').getAttribute('required'),null);
 const ask=async q=>{await input.fill(q);await send.click();};
 await ask('hello yah batao kal ke liye ek');await ask('6:00 a.m');await ask('6:00 A.M bataya to');
 assert.doesNotMatch(await p.locator('#chat').innerText(),/Morning or evening/i);
 assert.equal(await p.evaluate(()=>assistantDraft.period),'am');
 assert.equal(await p.locator('#confirmSpokenReminder').count(),0);
 await ask('Call Rahul');assert.equal(await p.locator('#confirmSpokenReminder').count(),1);
 await p.locator('#panel [data-close]').click();await p.evaluate(()=>openSheet(()=>assistant(false)));
 await p.locator('#inlineVoiceLanguage').selectOption('fr-FR');assert.equal(await p.locator('#voiceLanguageStatus').innerText(),'Français');
 await ask('Rappelle-moi demain à 18 h 30 de récupérer le colis');assert.equal(await p.locator('#confirmSpokenReminder').count(),1);
 assert.deepEqual(errors,[]);console.log('Dotted AM/PM and screenshot exchange, five language reminder parsers, French mic label, and no empty-form tooltip.');
 }finally{await b.close();}
})().catch(e=>{console.error(e);process.exitCode=1});
