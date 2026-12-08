const {chromium}=require('playwright');
const assert=require('node:assert/strict'),fs=require('node:fs');
(async()=>{
 const b=await chromium.launch({executablePath:process.env.CHROME,args:['--no-sandbox','--disable-gpu','--single-process','--no-zygote']});
 try {
  const p=await b.newPage({viewport:{width:390,height:770}});
  const errors=[];p.on('pageerror',e=>errors.push(e.message));
  const html=fs.readFileSync('app/src/main/assets/interface.html','utf8');
  await p.route('https://remindai.invalid/**',r=>r.fulfill({contentType:'text/html',body:html}));
  await p.addInitScript(()=>{
   const theme=new URL(location.href).searchParams.get('theme')||'light';
   window.RemindNative={state:()=>JSON.stringify({tasks:[],events:[],checklists:[],notifications:true,exact:true,settings:{uiLocale:'en',theme,welcomeSeen:true}}),screen:()=>{},open:()=>{},accountInfo:()=>JSON.stringify({signedIn:true})};
  });
  const base='https://remindai.invalid/';
  const look=tab=>p.locator('#nav button[data-page="'+tab+'"]').evaluate(e=>{
   const a=getComputedStyle(e), b=getComputedStyle(e,'::after');
   return {background:a.backgroundColor,shadow:a.boxShadow,flash:a.webkitTapHighlightColor,display:b.display,barHeight:b.height,barWidth:b.width,active:e.getAttribute('aria-current')};
  });
  await p.goto(base);
  for(const tab of ['Tasks','Plan','Events','Home']){
   const node=p.locator('#nav button[data-page="'+tab+'"]');await node.hover();await p.mouse.down();
   const pressed=await look(tab);
   assert.equal(pressed.background,'rgba(0, 0, 0, 0)');assert.equal(pressed.shadow,'none');
   await p.mouse.up();
   const selected=await look(tab);
   assert.equal(selected.active,'page');assert.equal(selected.display,'block');
   assert.equal(selected.barWidth,'16px');assert.equal(selected.barHeight,'2px');
   assert.equal(selected.flash,'rgba(0, 0, 0, 0)');
   assert.equal(await p.locator('#nav button[aria-current=page]').count(),1);
  }
  const mic=await p.locator('#addBtn').evaluate(e=>getComputedStyle(e).backgroundImage);assert.match(mic,/gradient/);
  await p.locator('#nav button[data-page=Tasks]').click();
  if(process.env.SHOT){await p.evaluate(()=>document.fonts.ready);await p.screenshot({path:process.env.SHOT});}
  await p.goto(base+'?theme=dark');
  assert.equal((await look('Home')).barHeight,'2px');
  assert.deepEqual(errors,[]);
  console.log('Four light tabs: no tap flash, tile or shadow; selected underline 16×2; dark and mic preserved.');
 }finally{await b.close();}
})().catch(e=>{console.error(e);process.exitCode=1;});
