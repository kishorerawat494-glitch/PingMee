const {chromium}=require('playwright'), assert=require('node:assert/strict'),fs=require('node:fs');
(async()=>{
 const b=await chromium.launch({executablePath:process.env.CHROME,args:['--no-sandbox','--disable-gpu','--single-process','--no-zygote']});
 try {
  const p=await b.newPage({viewport:{width:390,height:850}});
  const html=fs.readFileSync('app/src/main/assets/interface.html','utf8'), errors=[];
  p.on('pageerror',e=>errors.push(e.message));
  await p.route('https://remindai.invalid/**',r=>r.fulfill({contentType:'text/html',body:html}));
  await p.addInitScript(()=>{
   const theme=new URL(location.href).searchParams.get('theme')||'light';
   window.stateFixture={tasks:[],events:[],checklists:[],notifications:true,exact:true,offlineRelease:true,alarmModeSupported:true,alarmVoiceAvailable:true,settings:{theme,uiLocale:'en',welcomeSeen:true}};
   window.writes=[];
   window.RemindNative={state:()=>JSON.stringify(stateFixture),accountInfo:()=>'{}',screen(){},open(){},voices(){},write:(a,s)=>{writes.push(a);if(a==='settings')stateFixture.settings=JSON.parse(s);return '';}};
  });
  for(const theme of ['light','dark']){
   await p.goto('https://remindai.invalid/?theme='+theme);
   await p.locator('#settingsBtn').click();
   const toggle=p.locator('#profileSettingsToggle'), panel=p.locator('#profileSettingsPanel');
   assert.equal(await panel.isVisible(),false);
   await toggle.click();assert.equal(await toggle.getAttribute('aria-expanded'),'true');assert.equal(await panel.isVisible(),true);
   assert.equal(await p.locator('#phone').getAttribute('data-page'),'Profile');
   assert.equal(await p.evaluate(()=>writes.length),0);
   const actionGrid=await p.locator('.settings-alert-actions').evaluate(e=>getComputedStyle(e).display);
   assert.equal(actionGrid,'grid');assert.equal(await panel.locator('.settings-alert-actions button').count(),3);
   assert.equal(await panel.locator('.voice-reply-switch').evaluate(e=>Math.round(e.getBoundingClientRect().width)),38);
   assert.ok(await panel.locator('.voice-reply-switch').evaluate(e=>e.getBoundingClientRect().x>e.closest('label').getBoundingClientRect().x+100));
   await panel.locator('[data-ref-pref=Language]').click();assert.equal(await p.locator('#phone').getAttribute('data-page'),'Language');
   await p.locator('#backPreferences').click();assert.equal(await panel.isVisible(),true);
   await panel.locator('[data-ref-pref=Voice]').click();assert.equal(await p.locator('#phone').getAttribute('data-page'),'Voice');
   await p.locator('#backPreferences').click();assert.equal(await panel.isVisible(),true);
   if(process.env.SHOTS)await p.screenshot({path:process.env.SHOTS+'/PingMee_Profile_Settings_'+theme+'.png'});
   await toggle.click();assert.equal(await toggle.getAttribute('aria-expanded'),'false');assert.equal(await panel.isVisible(),false);
  }
  assert.deepEqual(errors,[]);
  console.log('Inline Settings opens and collapses on Profile in both themes; no preference write; child preferences return to expanded Profile.');
 }finally{await b.close();}
})().catch(e=>{console.error(e);process.exitCode=1;});
