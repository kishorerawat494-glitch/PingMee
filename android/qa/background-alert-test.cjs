const {chromium}=require('playwright'),assert=require('node:assert/strict'),fs=require('node:fs');
(async()=>{
 const b=await chromium.launch({executablePath:process.env.CHROME,args:['--no-sandbox','--disable-gpu','--single-process','--no-zygote']});
 try{
  const p=await b.newPage({viewport:{width:390,height:780}}), errors=[],external=[];
  const html=fs.readFileSync('app/src/main/assets/interface.html','utf8');
  p.on('pageerror',e=>errors.push(e.message));
  await p.route('**/*',r=>r.request().url().startsWith('https://remindai.invalid/')?r.fulfill({contentType:'text/html',body:html}):(external.push(r.request().url()),r.abort()));
  await p.addInitScript(()=>{
   window.calls=[];window.testSchedules=0;
   window.fixture={tasks:[],events:[],checklists:[],backgroundAlertTest:{},notifications:false,exact:false,settings:{welcomeSeen:true,uiLocale:'en'}};
   window.RemindNative={state:()=>JSON.stringify(fixture),open:a=>calls.push(a),screen:()=>{},accountInfo:()=>'{"signedIn":true}',
    write:a=>{if(a==='testBackgroundAlert'){testSchedules++;fixture.backgroundAlertTest={state:'pending',due:Date.now()+120000};return '';}return '';}};
  });
  await p.goto('https://remindai.invalid/');
  await p.evaluate(()=>{go('Settings');calls.length=0;});
  const btn=p.locator('#testBackgroundAlert');
  await btn.click();assert.deepEqual(await p.evaluate(()=>[...calls]),['notifications']);assert.equal(await p.evaluate(()=>testSchedules),0);
  await p.evaluate(()=>{fixture.notifications=true;refreshNative()});
  await btn.click();assert.deepEqual(await p.evaluate(()=>[...calls]),['notifications','alarms']);assert.equal(await p.evaluate(()=>testSchedules),0);
  await p.evaluate(()=>{fixture.exact=true;refreshNative()});
  await btn.click();assert.equal(await p.evaluate(()=>testSchedules),1);assert.ok(await btn.isDisabled());
  assert.match(await p.locator('#backgroundTestStatus').innerText(),/Test scheduled for/);
  await p.evaluate(()=>{fixture.backgroundAlertTest.state='notified';refreshNative()});
  assert.match(await p.locator('#backgroundTestStatus').innerText(),/marked as sent/);assert.ok(await btn.isEnabled());
  await p.evaluate(()=>{fixture.backgroundAlertTest.state='missed';refreshNative()});
  assert.match(await p.locator('#backgroundTestStatus').innerText(),/was missed/);
  assert.deepEqual(errors,[]);assert.deepEqual(external,[]);
 }finally{await b.close()}
})().then(()=>console.log('Background test fixture: notification and timing checks, one schedule, sent/missed status, no network.')).catch(e=>{console.error(e);process.exitCode=1});
