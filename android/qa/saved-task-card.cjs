const {chromium}=require('playwright'),assert=require('node:assert/strict'),fs=require('node:fs');
(async()=>{
 const b=await chromium.launch({executablePath:process.env.CHROME,args:['--no-sandbox','--disable-gpu','--single-process','--no-zygote']});
 try{
 const p=await b.newPage({viewport:{width:390,height:800},timezoneId:'Asia/Kolkata'});
 const html=fs.readFileSync('app/src/main/assets/interface.html','utf8');
 await p.route('https://remindai.invalid/**',r=>r.fulfill({contentType:'text/html',body:html}));
 await p.clock.setFixedTime(new Date('2026-12-07T07:00:00Z'));
 await p.addInitScript(()=>{
  const q=new URL(location.href).searchParams;
  window.fixture={tasks:[{id:'1',title:'Market jaana',date:'2026-12-07',time:'18:00',priority:'medium',category:'Personal',done:false},
   {id:'2',title:q.get('lang')==='hi'?'दवाई लेने का रिमाइंडर और फिर डॉक्टर से बात करनी है':'Take medicine',date:'2026-12-07',time:'20:00',priority:'high',category:'Health',done:false}],
   events:[],checklists:[],notifications:true,exact:true,offlineRelease:true,settings:{theme:q.get('theme'),uiLocale:q.get('lang'),welcomeSeen:true}};
  window.RemindNative={state:()=>JSON.stringify(fixture),accountInfo:()=>'{}',screen(){},open(){},write(){return '';}};
 });
 for(const [width,theme,lang] of [[390,'light','en'],[320,'dark','hi']]){
  await p.setViewportSize({width,height:800});await p.goto('https://remindai.invalid/?theme='+theme+'&lang='+lang);
  for(const page of ['Home','Tasks']){
   await p.locator('#nav [data-page='+page+']').click();
   const card=p.locator('.art-task').first();await card.waitFor();
   const measures=await card.evaluate(e=>{const img=e.querySelector('.task-icon'), check=e.querySelector('.home-task-check'), text=e.querySelector('.task-copy strong'), note=e.querySelector('.task-copy span'), b=e.getBoundingClientRect();
   return {h:b.height,w:img.getBoundingClientRect().width,tap:check.getBoundingClientRect().width,title:getComputedStyle(text).fontSize,time:getComputedStyle(note).fontSize,overflow:e.scrollWidth>e.clientWidth+1};});
   assert.ok(measures.h>=66);assert.equal(measures.w,width<350?32:36);assert.equal(measures.tap,44);
   assert.equal(measures.title,'15px');assert.equal(measures.time,'12px');assert.equal(measures.overflow,false);
   if(width===390&&page==='Tasks'&&process.env.SHOT)await p.screenshot({path:process.env.SHOT});
   await card.locator('[data-edit-task]').click();await p.locator('#reviewForm').waitFor();await p.locator('#panel [data-close]').click();
  }
 }
 console.log('Saved task cards are larger on Home and Tasks; tested narrow Hindi/dark and normal English/light, with edit action intact.');
 }finally{await b.close();}
})().catch(e=>{console.error(e);process.exitCode=1;});
