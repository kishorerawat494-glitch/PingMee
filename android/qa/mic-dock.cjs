const {chromium}=require('playwright'),assert=require('node:assert/strict'),fs=require('node:fs');
(async()=>{
  const b=await chromium.launch({executablePath:process.env.CHROME,args:['--no-sandbox','--disable-gpu','--single-process','--no-zygote']});
  try{
    const p=await b.newPage({viewport:{width:390,height:770}}),errors=[];
    p.on('pageerror',e=>errors.push(e.message));
    const html=fs.readFileSync('app/src/main/assets/interface.html','utf8');
    await p.route('https://remindai.invalid/**',r=>r.fulfill({contentType:'text/html',body:html}));
    await p.addInitScript(()=>{
      const theme=new URL(location.href).searchParams.get('theme')||'light';
      window.RemindNative={state:()=>JSON.stringify({tasks:[],events:[],checklists:[],notifications:true,exact:true,settings:{uiLocale:'en',theme}}),screen:()=>{},open:()=>{},accountInfo:()=>JSON.stringify({signedIn:true})};
    });
    for(const [width,theme] of [[390,'light'],[320,'dark'],[440,'dark']]){
      await p.setViewportSize({width,height:770});await p.goto('https://remindai.invalid/?theme='+theme);
      const geo=await p.locator('#nav').evaluate(e=>{
        const r=e.getBoundingClientRect(),m=e.querySelector('#addBtn').getBoundingClientRect(),c=getComputedStyle(e,'::before'),ring=getComputedStyle(e,'::after');
        return {center:(r.left+r.right-m.left-m.right)/2,offset:m.top-r.top,size:m.width,mask:c.maskImage,ringContent:ring.content,slots:[...e.querySelectorAll('button:not(.add)')].map(x=>getComputedStyle(x).gridColumnStart)};
      });
      assert.ok(Math.abs(geo.center)<1);assert.equal(geo.offset,-12);assert.equal(geo.ringContent,'none');assert.equal(geo.size,56);assert.match(geo.mask,/radial-gradient/);assert.deepEqual(geo.slots,['1','2','4','5']);
      const mic=await p.locator('#addBtn').boundingBox();assert.ok(await p.evaluate(({x,y})=>document.elementFromPoint(x,y)?.closest('#addBtn')?.id==='addBtn',{x:mic.x+28,y:mic.y+28}));
      if(width>=390&&process.env.SHOTS){await p.evaluate(()=>document.fonts.ready);await p.screenshot({path:process.env.SHOTS+(theme==='light'?'/PingMee_Transparent_Mic_Light.png':'/PingMee_Transparent_Mic_Dark.png')});}
      await p.locator('#addBtn').click();assert.equal(await p.locator('#sheet').getAttribute('data-screen'),'speak');
    }
    assert.deepEqual(errors,[]);console.log('Circular notch and centered, clickable mic across light, dark and narrow screens.');
  }finally{await b.close();}
})().catch(e=>{console.error(e);process.exitCode=1;});
