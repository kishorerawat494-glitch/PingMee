const {chromium}=require('playwright'),assert=require('node:assert/strict'),fs=require('node:fs');
(async()=>{
 const b=await chromium.launch({executablePath:process.env.CHROME,args:['--no-sandbox','--disable-gpu','--single-process','--no-zygote']});
 try{
  const p=await b.newPage({viewport:{width:390,height:790},timezoneId:'UTC'});
  let html=fs.readFileSync('app/src/main/assets/interface.html','utf8');
  await p.route('https://remindai.invalid/**',r=>r.fulfill({contentType:'text/html',body:html}));
  await p.clock.setFixedTime(new Date('2026-12-06T08:00:00Z'));
  await p.addInitScript(()=>{
   const today='2026-12-06';
   window.theme=new URL(location.href).searchParams.get('theme')||'dark';
   window.fi={tasks:['Call Rahul','Gym session','Hospital checkup','Shopping','Drink water','Pay rent'].map((title,i)=>({title,id:String(i+1),category:'Personal',date:today,time:'20:00',priority:'medium',done:false,status:'pending',repeat:'none'})),events:[{id:'e',title:'Mum’s birthday',date:today,time:'19:00',type:'Birthday',repeat:'none'}],checklists:[],notifications:true,exact:true,settings:{uiLocale:'en',theme}};
   window.RemindNative={state:()=>JSON.stringify(fi),screen:()=>{},open:()=>{},accountInfo:()=>JSON.stringify({configured:true,signedIn:true})};
  });
  const show=async page=>{
   await p.evaluate(page=>go(page),page);
   await p.evaluate(async()=>{await document.fonts.ready;await Promise.all([...document.images].map(e=>e.decode().catch(()=>{})));});
  };
  const run=async(theme)=>{
   await p.goto('https://remindai.invalid/?theme='+theme);await show('Tasks');
   return p.locator('img.task-icon').evaluateAll(xs=>xs.map(e=>{const s=getComputedStyle(e);return {src:e.src,filter:s.filter,mask:s.maskImage,bg:s.backgroundColor}}));
  };
  const old=process.env.PINGMEE_BEFORE;if(old){
   const src=html;html=fs.readFileSync(old,'utf8');await run('light');const a=await p.screenshot();
   html=src;await run('light');assert.ok(a.equals(await p.screenshot()),'Light Tasks screen must not change');
  }
  const light=await run('light'),dark=await run('dark');
  assert.equal(light.length,6);assert.deepEqual(light.map(e=>e.src),dark.map(e=>e.src));
  assert.ok(light.every(e=>e.filter==='none'));
  assert.ok(dark.every(e=>e.bg==='rgba(0, 0, 0, 0)'&&e.filter.includes('pingmee-dark-task-icon')));
  const rent=await p.locator('img[data-icon-key=rent]').evaluate(e=>getComputedStyle(e).maskImage);
  assert.match(rent,/radial-gradient/);
  const phoneChrome=await p.locator('#phoneIcon,#notificationsBtn,#settingsBtn,#nav button:not(.add)').evaluateAll(es=>es.map(e=>[getComputedStyle(e).backgroundColor,getComputedStyle(e).boxShadow]));
  assert.ok(phoneChrome.every(([bg,shadow])=>bg==='rgba(0, 0, 0, 0)'&&shadow==='none'));
  if(process.env.SHOTS)await p.screenshot({path:process.env.SHOTS+'/PingMee_Dark_Tasks.png'});
  await show('Plan');assert.ok(await p.locator('.planner-event').count());assert.equal(await p.locator('.planner-event .art-tile-icon').first().evaluate(e=>getComputedStyle(e).backgroundColor),'rgba(0, 0, 0, 0)');
  await show('Home');if(process.env.SHOTS)await p.screenshot({path:process.env.SHOTS+'/PingMee_Dark_Home.png'});
  console.log('Dark icon chrome and tile matte, original light icons, and planner glyph verified.');
 }finally {await b.close();}
})().catch(e=>{console.error(e);process.exitCode=1;});
