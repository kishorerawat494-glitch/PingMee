const {chromium}=require('playwright'),assert=require('node:assert/strict'),fs=require('node:fs');
(async()=>{
 const b=await chromium.launch({executablePath:process.env.CHROME,args:['--no-sandbox','--disable-gpu','--single-process','--no-zygote']});
 try{
  const p=await b.newPage({viewport:{width:390,height:800},timezoneId:'Asia/Kolkata'});p.setDefaultTimeout(4000);
  const html=fs.readFileSync('app/src/main/assets/interface.html','utf8'),errors=[];
  p.on('pageerror',e=>errors.push(e.message));await p.clock.setFixedTime(new Date('2026-12-06T08:00:00Z'));
  await p.route('https://remindai.invalid/**',r=>r.fulfill({contentType:'text/html',body:html}));
  await p.addInitScript(()=>{
   const q=new URL(location.href).searchParams;window.calls=[];
   window.appFixture={tasks:[],events:[],checklists:[],notifications:true,exact:true,settings:{uiLocale:q.get('lang')||'en',theme:q.get('theme')||'light',voice:true,rate:0.95,input:'en-IN',inputAuto:true,language:'en-IN'}};
   window.RemindNative={state:()=>JSON.stringify(appFixture),screen:()=>{},voices:tag=>queueMicrotask(()=>window.nativeVoiceList?.(tag,[])),open:(...a)=>calls.push(a),speak:(...a)=>calls.push(['speak',...a]),accountInfo:()=>JSON.stringify({signedIn:true}),write:(act,s)=>{if(act==='settings')appFixture.settings=JSON.parse(s);return '';}};
  });
  for(const [width,lang,theme] of [[390,'en','light'],[320,'hi','light'],[390,'ar','dark'],[440,'en','dark']]){
   await p.setViewportSize({width,height:820});await p.goto('https://remindai.invalid/?lang='+lang+'&theme='+theme);
   const cards=p.locator('.home-board [data-brief-metric]'), rect=await cards.evaluateAll(xs=>xs.map(x=>[x.offsetTop,x.offsetWidth]));
   assert.equal(rect.length,4);assert.equal(rect[0][0],rect[1][0]);assert.equal(rect[2][0],rect[3][0]);assert.ok(rect[2][0]>rect[0][0]);
   assert.ok(rect.every(r=>Math.abs(r[1]-rect[0][1])<=1));
   if(lang==='en'&&theme==='light'&&process.env.SHOTS){await p.evaluate(()=>document.fonts.ready);await p.screenshot({path:process.env.SHOTS+'/PingMee_Home_2x2.png'});}
   await p.locator('#settingsBtn').click();await p.locator('.profile-footer [data-page=Settings]').click();await p.locator('[data-ref-pref=Voice]').click();
   assert.equal(await p.locator('.voice-block').count(),2);
   for(const id of ['voiceInput','voiceLang','voiceChoice','voicePlay','voiceStop']){
    const box=await p.locator('#'+id).boundingBox();assert.ok(box.height>=44&&box.width>=44,id);
   }
   assert.equal(await p.locator('#voiceRateValue').innerText(),'0.95×');
   if(lang==='en'&&theme==='light'&&process.env.SHOTS){await p.evaluate(()=>document.fonts.ready);await p.screenshot({path:process.env.SHOTS+'/PingMee_Voice_Settings.png'});}
   await p.locator('#voiceReplies').uncheck();assert.equal(await p.evaluate(()=>appFixture.settings.voice),false);
   await p.locator('#voiceInput').selectOption('hi-IN');assert.equal(await p.evaluate(()=>appFixture.settings.input), 'hi-IN');
   await p.locator('#voiceLang').selectOption('hi-IN');assert.equal(await p.evaluate(()=>appFixture.settings.language), 'hi-IN');
   await p.locator('#voiceRate').fill('1.15');assert.equal(await p.locator('#voiceRateValue').innerText(),'1.15×');
   assert.equal(await p.locator('#voiceRate').evaluate(e=>e.style.getPropertyValue('--rate-fill')),'80%');
   await p.locator('#voiceReset').click();assert.equal(await p.locator('#voiceRateValue').innerText(),'0.95×');
   await p.locator('#voicePlay').click();assert.equal(await p.evaluate(()=>calls.at(-1)[0]),'speak');
   await p.locator('#voiceStop').click();assert.equal(await p.evaluate(()=>calls.at(-1)[0]),'speech-stop');
   await p.locator('#backPreferences').click();assert.equal(await p.locator('#backSettings').count(),1);
   await p.locator('#nav [data-page=Tasks]').click();
   const tabs=p.locator('.tasks-page .art-filter button');
   const fits=await tabs.evaluateAll(es=>es.map(e=>[e.offsetWidth,e.offsetHeight,e.querySelector('span').offsetHeight,e.offsetTop]));
   assert.equal(fits.length,5);
   assert.ok(fits.every(([w,h,chip])=>w>=44&&h>=44&&chip<h));
   if(lang==='en'&&theme==='light'&&process.env.SHOTS){
    assert.ok(fits.every(x=>x[3]===fits[0][3]));
    await p.evaluate(()=>document.fonts.ready);
    await p.locator('.tasks-empty-robot').evaluate(img=>img.decode());
    await p.screenshot({path:process.env.SHOTS+'/PingMee_Task_Filters.png'});
   }
   await p.locator('.tasks-page [data-filter=Today]').click();
   assert.equal(await p.locator('.tasks-page [data-filter=Today]').getAttribute('aria-pressed'),'true');

  }
  assert.deepEqual(errors,[]);console.log('Voice controls operate in flat light/dark layouts; four Home KPIs remain a clean 2×2 across 320–440px and RTL.');
 }finally{await b.close();}
})().catch(e=>{console.error(e);process.exitCode=1;});
