const {chromium}=require('playwright'),assert=require('node:assert/strict'),fs=require('node:fs');
(async()=>{
 const b=await chromium.launch({executablePath:process.env.CHROME,args:['--no-sandbox','--disable-gpu','--single-process','--no-zygote']});
 try{
  const p=await b.newPage({viewport:{width:390,height:820},timezoneId:'Asia/Kolkata'});
  const html=fs.readFileSync('app/src/main/assets/interface.html','utf8'),errors=[];
  p.on('pageerror',e=>errors.push(e.message));await p.clock.setFixedTime(new Date('2026-12-06T08:00:00Z'));
  await p.route('https://remindai.invalid/**',r=>r.fulfill({contentType:'text/html',body:html}));
  await p.addInitScript(()=>{
   const theme=new URL(location.href).searchParams.get('theme')||'light';
   window.opened=[];
   window.RemindNative={state:()=>JSON.stringify({tasks:[],events:[],checklists:[],notifications:true,exact:true,weekStartsOn:0,settings:{uiLocale:'en',theme,input:'en-IN',inputAuto:true}}),screen:()=>{},open:(...a)=>opened.push(a),speak:()=>{},accountInfo:()=>JSON.stringify({signedIn:true})};
  });
  const shot=async f=>{if(process.env.SHOTS){await p.evaluate(()=>document.fonts.ready);await p.screenshot({path:process.env.SHOTS+'/'+f});}};
  for(const [width,height,theme] of [[390,820,'light'],[320,570,'dark']]){
   await p.setViewportSize({width,height});await p.goto('https://remindai.invalid/?theme='+theme);
   await p.locator('#nav [data-page=Plan]').click();assert.equal(await p.locator('.planner-head #weekToday').count(),1);
   await p.locator('[data-week-step="1"]').click();await p.locator('#weekToday').click();
   assert.equal(await p.locator('[data-plan-day][aria-pressed=true]').getAttribute('data-plan-day'),'2026-12-06');
   assert.equal(await p.locator('.weekstrip button').count(),7);
   if(theme==='light')await shot('PingMee_Planner_Refined.png');
   await p.locator('#nav [data-page=Events]').click();
   const m=await p.locator('.event-metrics>div').evaluateAll(es=>es.map(e=>e.offsetTop));
   assert.ok(m.length===4&&m[0]===m[1]&&m[2]===m[3]&&m[2]>m[0]);
   assert.ok(await p.locator('.event-filters button').evaluateAll(es=>es.every(e=>e.offsetHeight>=44&&e.querySelector('span').offsetHeight<e.offsetHeight)));
   await p.locator('[data-event-filter=Birthday]').click();assert.equal(await p.locator('[data-event-filter=Birthday]').getAttribute('aria-pressed'),'true');
   await p.locator('[data-event-filter=All]').click();
   if(theme==='light')await shot('PingMee_Events_Refined.png');
   await p.evaluate(()=>openSheet(()=>assistant(false)));await p.locator('#voiceMic').click();
   await p.evaluate(()=>{plannerVoiceStatus('Listening…','listening');plannerVoiceLanguage('en-IN','fallback');plannerVoicePartial('Remind me to call Rahul tomorrow');});
   assert.equal(await p.locator('#micStatus').textContent(),'Listening…');
   assert.equal(await p.locator('#commandInput').isVisible(),false);
   assert.equal(await p.locator('#chat').isVisible(),false);
   assert.equal(await p.locator('#speakTypingToggle').isVisible(),true);
   assert.equal(await p.locator('#voiceLanguageStatus').isVisible(),false);
   assert.equal(await p.locator('#voiceLanguageStatus').textContent(),'');
   assert.equal(await p.locator('#commandInput').inputValue(),'Remind me to call Rahul tomorrow');
   assert.equal(await p.locator('.listen-examples,.listen-tag').count(),0);
   const bounds=await p.locator('#voiceMic').evaluate(e=>{const m=e.getBoundingClientRect(),i=e.querySelector('svg').getBoundingClientRect();return [Math.abs((i.top+i.bottom-m.top-m.bottom)/2),Math.abs((i.left+i.right-m.left-m.right)/2)];});
   assert.ok(bounds.every(d=>d<=1),bounds);
   assert.ok(await p.locator('#voiceCancel').isVisible()&&await p.locator('#cancelRecording').isVisible());
   if(theme==='light')await shot('PingMee_Speak_Listening.png');
   await p.locator('#voiceCancel').click();assert.ok(await p.evaluate(()=>opened.some(x=>x[0]==='voice-finish')));
   await p.locator('#cancelRecording').click();assert.ok(await p.evaluate(()=>opened.some(x=>x[0]==='voice-stop')));
  }
  assert.deepEqual(errors,[]);
  console.log('Planner navigation, Events 2×2 metrics and filters, hidden Speak transcript, mic centering, finish and cancel verified.');
 }finally{await b.close();}
})().catch(e=>{console.error(e);process.exitCode=1;});
