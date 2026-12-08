const {chromium}=require('playwright'),assert=require('node:assert/strict'),fs=require('node:fs');
(async()=>{
 const b=await chromium.launch({executablePath:process.env.CHROME,args:['--no-sandbox','--disable-gpu','--single-process','--no-zygote']});
 try{
  const p=await b.newPage({viewport:{width:390,height:820}}),errors=[];
  const html=fs.readFileSync('app/src/main/assets/interface.html','utf8');
  p.on('pageerror',e=>errors.push(e.message));await p.route('https://remindai.invalid/**',r=>r.fulfill({contentType:'text/html',body:html}));
  await p.addInitScript(()=>{
   window.fixture={tasks:[],events:[],checklists:[],notifications:true,exact:true,settings:{uiLocale:'en',theme:'light'}};
   window.failWrite=false;
   window.RemindNative={state:()=>JSON.stringify(fixture),screen:()=>{},open:()=>{},accountInfo:()=>JSON.stringify({signedIn:true}),write:(act,s)=>{if(failWrite)return 'Invalid';if(act==='settings')fixture.settings=JSON.parse(s);return '';}};
  });
  await p.goto('https://remindai.invalid/');
  await p.locator('#settingsBtn').click();await p.locator('#profileSettingsToggle').click();
  const sw=p.getByRole('switch',{name:'Sound effects'});
  assert.equal(await sw.isChecked(),false);await sw.check();
  assert.equal(await p.evaluate(()=>fixture.settings.soundEffects),true);
  await p.locator('#profileSettingsToggle').click();await p.locator('#profileSettingsToggle').click();
  assert.equal(await sw.isChecked(),true);await sw.uncheck();
  assert.equal(await p.evaluate(()=>fixture.settings.soundEffects),false);
  assert.equal(await p.evaluate(()=>{failWrite=true;send('save',{});return document.querySelector('#phone').dataset.feedback;}),undefined);
  assert.equal(await p.evaluate(()=>{failWrite=false;send('save',{});return document.querySelector('#phone').dataset.feedback;}),'confirmed');
  await p.waitForFunction(()=>!document.querySelector('#phone').dataset.feedback);
  assert.equal(await p.evaluate(()=>{send('done',{});return document.querySelector('#phone').dataset.feedback;}),'confirmed');
  if(process.env.SHOTS){await p.evaluate(()=>document.fonts.ready);await p.screenshot({path:process.env.SHOTS+'/PingMee_Sound_Setting.png'});}
  assert.deepEqual(errors,[]);
  console.log('Sound default off, change persisted, and visual confirmation only on successful save or done.');
 }finally{await b.close();}
})().catch(e=>{console.error(e);process.exitCode=1;});
