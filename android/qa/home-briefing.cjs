const assert=require('node:assert/strict'),fs=require('node:fs'),{chromium}=require('playwright');
(async()=>{
 const browser=await chromium.launch({executablePath:process.env.CHROME,args:['--no-sandbox','--disable-gpu','--single-process','--no-zygote']});
 try{
  const p=await browser.newPage({viewport:{width:320,height:720},timezoneId:'Asia/Kolkata'}), errors=[];
  p.setDefaultTimeout(4000);p.on('pageerror',e=>errors.push(e.message));
  const html=fs.readFileSync('app/src/main/assets/interface.html','utf8');
  await p.route('**/*',r=>r.request().url().startsWith('https://remindai.invalid/')?r.fulfill({contentType:'text/html',body:html}):r.abort());
  await p.clock.setFixedTime(new Date('2026-12-06T08:00:00Z'));
  await p.addInitScript(()=>{
   const lang=new URL(location.href).searchParams.get('lang')||'en';
   const today='2026-12-06',next='2026-12-07';
   const task=(id,date,priority,done=false)=>({id:String(id),title:'Task '+id,date,time:'20:00',category:'Personal',priority,done,status:done?'done':'pending',repeat:'none'});
   const event=(id,date,type,repeat='none')=>({id:String(id),title:type+' '+id,date,time:'20:00',type,repeat,advanceDays:0});
   window.homeFixture={tasks:[task(1,today,'medium'),task(2,today,'high'),task(3,today,'urgent'),task(4,today,'high',true),task(5,next,'urgent')],events:[event(6,today,'Other'),event(7,today,'Anniversary'),event(8,'2020-12-06','Birthday','yearly'),event(9,'2022-12-06','Birthday','yearly'),event(12,today,'Birthday'),event(10,next,'Birthday'),event(11,'2027-12-06','Birthday','yearly')],checklists:[],notifications:true,exact:true,settings:{uiLocale:lang}};
   window.RemindNative={state:()=>JSON.stringify(homeFixture),screen:()=>{},open:()=>{},accountInfo:()=>JSON.stringify({signedIn:true})};
  });
  const data=()=>p.locator('[data-brief-metric]').evaluateAll(es=>es.map(e=>[e.dataset.briefMetric,e.querySelector('strong').textContent]));
  for(const [width,lang] of [[320,'en'],[360,'hi'],[390,'ar'],[430,'de']]){
   await p.setViewportSize({width,height:720});await p.goto('https://remindai.invalid/?lang='+lang);
   assert.deepEqual((await data()).map(a=>a[0]),['tasks','events','birthdays','important']);
   assert.deepEqual((await data()).map(a=>a[1]),await p.evaluate(()=>[3,2,3,2].map(n=>new Intl.NumberFormat(displayLocale()).format(n))));
   const regions=await p.locator('[data-brief-metric]').evaluateAll(es=>es.map(e=>({width:e.getBoundingClientRect().width,height:e.getBoundingClientRect().height,fit:e.scrollWidth<=e.clientWidth+1})));
   assert.ok(regions.every(r=>r.fit&&Math.abs(r.width-regions[0].width)<=1&&Math.abs(r.height-regions[0].height)<=1));
   const boxes=await p.locator('.home-quick-actions button').evaluateAll(es=>es.map(e=>[e.offsetTop,e.offsetWidth,e.offsetHeight]));
   assert.deepEqual(boxes[0],boxes[1]);
   if(process.env.SHOTS&&width===320)await p.screenshot({path:process.env.SHOTS+'/Preview-Home-KPIs.png'});
   await p.locator('#manualBtn').click();assert.equal(await p.locator('#title').count(),1);await p.locator('[data-close]').click();
   await p.locator('#addEvent').click();assert.equal(await p.locator('#eventTitle').count(),1);await p.locator('[data-close]').click();
   await p.locator('#openBriefing').click();assert.equal(await p.locator('[data-brief-metric]').count(),4);
   await p.evaluate(()=>{homeFixture.tasks[1].done=true;refreshNative();});
   assert.deepEqual((await data()).map(a=>a[1]),await p.evaluate(()=>[2,2,3,1].map(n=>new Intl.NumberFormat(displayLocale()).format(n))));
  }
  assert.deepEqual(errors,[]);console.log('Home: stable metric keys, no birthday double-count, yearly/today filters, shared briefing updates, equal cards and actions at 320–430px in four languages.');
 }finally{await browser.close();}
})().catch(e=>{console.error(e);process.exitCode=1});
