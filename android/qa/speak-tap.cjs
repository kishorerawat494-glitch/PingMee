const {chromium}=require('playwright'),assert=require('node:assert/strict'),fs=require('node:fs');
(async()=>{
  const b=await chromium.launch({executablePath:process.env.CHROME,args:['--no-sandbox','--disable-gpu','--single-process','--no-zygote']});
  try{
    const p=await b.newPage({viewport:{width:390,height:770},hasTouch:true,isMobile:true,deviceScaleFactor:1}),errors=[];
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
        return {center:(r.left+r.right-m.left-m.right)/2,offset:m.top-r.top,size:m.width,mask:c.maskImage,ring:ring.backgroundImage,ringSize:ring.width,slots:[...e.querySelectorAll('button:not(.add)')].map(x=>getComputedStyle(x).gridColumnStart)};
      });
      assert.ok(Math.abs(geo.center)<1);assert.equal(geo.offset,-12);assert.equal(geo.ringSize,'84px');assert.match(geo.ring,/rgba/);assert.equal(geo.size,56);assert.match(geo.mask,/radial-gradient/);assert.deepEqual(geo.slots,['1','2','4','5']);
      const mic=await p.locator('#addBtn').boundingBox();assert.ok(await p.evaluate(({x,y})=>document.elementFromPoint(x,y)?.closest('#addBtn')?.id==='addBtn',{x:mic.x+28,y:mic.y+28}));
      if(width>=390&&process.env.SHOTS){await p.evaluate(()=>document.fonts.ready);await p.screenshot({path:process.env.SHOTS+(theme==='light'?'/PingMee_Mic_Glass_Light.png':'/PingMee_Mic_Glass_Dark.png')});}
      assert.equal(await p.locator('#addBtn').evaluate(el=>getComputedStyle(el).webkitTapHighlightColor),'rgba(0, 0, 0, 0)');
      await p.locator('#addBtn').tap();assert.equal(await p.locator('#sheet').getAttribute('data-screen'),'speak');
      const taps=await p.locator('#sheet[data-screen=speak] button:visible').evaluateAll(els=>els.map(el=>getComputedStyle(el).webkitTapHighlightColor));
      assert.ok(taps.length>=3);assert.ok(taps.every(s=>s==='rgba(0, 0, 0, 0)'));
      const ring=await p.locator('#voiceMic').evaluate(el=>{el.focus();return getComputedStyle(el).borderRadius;});
      assert.equal(ring,'50%');
    }
    assert.deepEqual(errors,[]);console.log('Light/dark touch: circular mic, no rectangular tap overlay, and working Speak entry.');
  }finally{await b.close();}
})().catch(e=>{console.error(e);process.exitCode=1;});
