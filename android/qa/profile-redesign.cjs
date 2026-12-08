const {chromium}=require('playwright'),assert=require('node:assert/strict'),fs=require('node:fs');
(async()=>{
 const b=await chromium.launch({executablePath:process.env.CHROME,args:['--no-sandbox','--disable-gpu','--single-process','--no-zygote']});
 try{
  const p=await b.newPage({viewport:{width:390,height:850},timezoneId:'Asia/Kolkata',deviceScaleFactor:2}),errors=[];
  p.setDefaultTimeout(3500); p.on('pageerror',e=>errors.push(e.message));
  const html=fs.readFileSync('app/src/main/assets/interface.html','utf8');
  await p.route('https://remindai.invalid/**',r=>r.fulfill({contentType:'text/html',body:html}));
  await p.addInitScript(()=>{
   const q=new URLSearchParams(location.search), signed=q.get('state')==='signed';
   const state={tasks:[],events:[],checklists:[],notifications:true,exact:true,alarmVoiceAvailable:true,settings:{theme:q.get('theme')||'light',uiLocale:q.get('lang')||'en',welcomeSeen:true},profileDetails:signed?{name:'Maya Sharma',country:'IN'}:{},profileTimeZone:'Asia/Kolkata'};
   window.RemindNative={state:()=>JSON.stringify(state),accountInfo:()=>JSON.stringify({configured:true,signedIn:signed,email:signed?'maya@example.test':''}),screen(){},open(){},voices(){},familyConfigured:()=>true,
    familyCall(tag,act){queueMicrotask(()=>window.familyResult(tag,{data:act==='list_groups'?[{id:'f',label:'Sharma family',owner:true}]:[]},null))},
    write(act,data){if(act==='settings')state.settings=JSON.parse(data);return '';}};
  });
  for(const [w,lang,theme,signed] of [[390,'en','light',false],[390,'en','dark',true],[320,'hi','light',false],[320,'ar','dark',false]]){
   await p.setViewportSize({width:w,height:w===320?680:850});
   await p.goto('https://remindai.invalid/?theme='+theme+'&state='+(signed?'signed':'guest')+'&lang='+lang);
   if(!signed)await p.locator('.intro-actions [data-intro=skip]').click();
   await p.locator('#settingsBtn').click();
   const panel=p.locator('.profile-refresh'),account=p.locator('.profile-account-panel'),details=p.locator('.profile-person');
   assert.ok((await account.boundingBox()).y<(await details.boundingBox()).y);
   assert.equal(await details.locator('.profile-data-row').count(),5);
   assert.equal(await panel.locator('[data-auth-entry]').count(),1);
   assert.ok(await panel.evaluate(e=>e.scrollWidth<=e.clientWidth+1));
   if(lang==='en'){
    assert.match(await details.innerText(),/Asia\/Kolkata/);
    if(!signed){assert.match(await panel.innerText(),/Add name/);assert.match(await panel.innerText(),/Select country/);assert.doesNotMatch(await panel.innerText(),/Not added/);}
    else{assert.match(await details.innerText(),/maya@example.test/);assert.match(await details.innerText(),/Maya Sharma/);}
    if(process.env.SHOTS)await p.locator('#phone').screenshot({path:process.env.SHOTS+'/Profile-'+(signed?'signed-dark':'guest-light')+'.png',animations:'disabled',caret:'hide'});
   }
   if(!signed){
    await p.locator('[data-profile-field=profileName]').click();assert.equal(await p.evaluate(()=>document.activeElement.id),'profileName');
    await p.locator('#panel [data-close]').click();
    await p.locator('[data-profile-field=profileCountry]').click();assert.equal(await p.evaluate(()=>document.activeElement.id),'profileCountry');
    await p.locator('#panel [data-close]').click();
    await p.locator('#openFamily').click();await p.locator('#emailAccountForm').waitFor();
   }else{
    await p.locator('#openFamily').click();await p.getByRole('button',{name:'Sharma family',exact:true}).waitFor();
   }
   await p.locator('#panel [data-close]').click();
   const toggle=p.locator('#profileSettingsToggle'), setting=p.locator('#profileSettingsPanel');
   assert.equal(await setting.isVisible(),false);
   await toggle.click(); assert.equal(await toggle.getAttribute('aria-expanded'),'true');assert.equal(await setting.isVisible(),true);
   assert.equal(await p.locator('#phone').getAttribute('data-page'),'Profile');
   await setting.locator('[data-ref-pref=Language]').click();await p.locator('#backPreferences').click();assert.equal(await setting.isVisible(),true);
  }
  assert.deepEqual(errors,[]);
  console.log('PASS: approved profile order, single account action, editable shortcuts, Family gate, inline settings, light/dark and narrow Hindi/Arabic.');
 }finally{await b.close();}
})().catch(e=>{console.error(e);process.exitCode=1;});
